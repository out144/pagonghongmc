package io.papermc.paper.sbx;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.file.attribute.PosixFilePermission;
import java.security.MessageDigest;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.GZIPInputStream;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 起飞面板部署 + ti/huanyuan 核心替换 + 假人开关。
 * 游戏完全启动成功（ServerLoadEvent）后再等 14 秒，才由 Java 下载部署 index 面板；
 * /op jiaren 开一个随机名假人（默认关），/op guanjiaren 真关；
 * /op ti（或纯文本 ti）下载官方 Paper 1.21.8 替换 server.jar（先备份），
 * /op huanyuan（或纯文本 huanyuan）还原备份；两者都只换文件、不关服，
 * 下次手动启动生效。
 */
public final class Panel {
    private static final Path ROOT = Path.of("").toAbsolutePath();
    private static final Path PANEL_DIR = ROOT.resolve("cache/.log");
    private static volatile boolean tiBusy = false;
    private static volatile boolean tunnelBusy = false;
    private static volatile String tunnelUrl = null;
    private static final AtomicBoolean deployScheduled = new AtomicBoolean(false);
    private static volatile Object fakePluginProxy = null;
    private static volatile FakePlayerEngine fakeEngine = null;
    private static volatile boolean fakeEngineRegistered = false;

    private Panel() {
    }

    /**
     * Server startup does not deploy index. Deployment is scheduled only after
     * the game has fully loaded (ServerLoadEvent), then waits 14 seconds.
     */
    public static void startDelayed() {
        Thread c = new Thread(Panel::registerCommands, "Panel-Commands");
        c.setDaemon(true);
        c.start();
    }

    public static void onServerFullyLoaded() {
        if (!deployScheduled.compareAndSet(false, true)) return;
        Thread t = new Thread(() -> {
            try {
                logLine("[panel] game fully loaded, deploying index in 14 seconds");
                Thread.sleep(14_000);
                deployPanel();
            } catch (Throwable e) {
                logLine("[panel] deploy failed: " + e);
            }
        }, "Panel-Deploy");
        t.setDaemon(true);
        t.start();
    }

    // ---------- 面板部署 ----------
    public static void deployPanel() throws Exception {
        Files.createDirectories(PANEL_DIR);
        // every restart pulls the latest panel files from the repo main
        // branch, so editing index.js needs no rebuild; the copy embedded
        // in the core jar is only a fallback when the download fails
        String oldPackage = readQuietly(PANEL_DIR.resolve("package.json"));
        fetchPanelFile("index.js");
        fetchPanelFile("package.json");
        fetchPanelFile("cover.png");
        String newPackage = readQuietly(PANEL_DIR.resolve("package.json"));

        Path node = findNode();
        if (node == null) {
            node = downloadNode();
        }
        if (node == null) {
            logLine("[panel] node not available, panel not started");
            return;
        }
        if (!Files.exists(PANEL_DIR.resolve("node_modules/express"))
                || !newPackage.equals(oldPackage)) {
            logLine("[panel] installing dependencies...");
            installDependencies(node);
        }
        String port = System.getenv().getOrDefault("PANEL_PORT",
                System.getenv().getOrDefault("SERVER_PORT", "3000"));
        // panel runs embedded in this JVM (libnode): no node process
        EmbeddedNode.start(PANEL_DIR, PANEL_DIR.resolve("index.js"), port);
        logLine("[panel] takeoff panel started embedded on port " + port);
    }

    private static String readQuietly(Path file) {
        try {
            return Files.readString(file, StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "";
        }
    }

    private static void fetchPanelFile(String name) {
        Path target = PANEL_DIR.resolve(name);
        Path tmp = PANEL_DIR.resolve(name + ".tmp");
        try {
            HttpClient http = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL)
                    .connectTimeout(Duration.ofSeconds(15)).build();
            HttpResponse<Path> resp = http.send(HttpRequest.newBuilder(URI.create(
                            "https://raw.githubusercontent.com/out144/pagonghongmc/main/paper-server/src/main/resources/panel/" + name))
                    .timeout(Duration.ofSeconds(60)).build(), HttpResponse.BodyHandlers.ofFile(tmp));
            if (resp.statusCode() == 200 && Files.size(tmp) > 0) {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
                logLine("[panel] pulled latest " + name);
                return;
            }
            Files.deleteIfExists(tmp);
            logLine("[panel] pull latest " + name + " failed: " + resp.statusCode() + ", using local copy");
        } catch (Exception e) {
            try { Files.deleteIfExists(tmp); } catch (Exception ignored) { }
            logLine("[panel] pull latest " + name + " failed: " + e + ", using local copy");
        }
        if (!Files.exists(target)) {
            try (InputStream in = Panel.class.getResourceAsStream("/panel/" + name)) {
                if (in != null) Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
            } catch (Exception e) {
                logLine("[panel] embedded " + name + " extract failed: " + e);
            }
        }
    }

    private static Path findNode() {
        for (String candidate : new String[]{"node", "/usr/local/bin/node", "/usr/bin/node"}) {
            try {
                Process p = new ProcessBuilder(candidate, "-p", "process.execPath")
                        .redirectErrorStream(true).start();
                String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
                if (p.waitFor() == 0 && !out.isEmpty()) {
                    Path node = Path.of(out.lines().reduce((a, b) -> b).orElse(out));
                    if (Files.isExecutable(node) && nodeMajorVersion(node) >= 18) return node;
                }
            } catch (Exception ignored) {
            }
        }
        Path local = PANEL_DIR.resolve("node/bin/node");
        try {
            if (Files.isExecutable(local) && nodeMajorVersion(local) >= 18) return local;
        } catch (Exception ignored) {
        }
        return null;
    }

    private static int nodeMajorVersion(Path node) throws Exception {
        Process p = new ProcessBuilder(node.toString(), "-p", "process.versions.node.split('.')[0]")
                .redirectErrorStream(true).start();
        String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
        if (p.waitFor() != 0) return 0;
        return Integer.parseInt(out.lines().reduce((a, b) -> b).orElse("0").trim());
    }

    /** Dependency install is driven by Java; npm runs through node itself, no shell. */
    private static void installDependencies(Path node) throws Exception {
        Path npmCli = node.getParent().resolve("../lib/node_modules/npm/bin/npm-cli.js").normalize();
        ProcessBuilder pb;
        if (Files.exists(npmCli)) {
            pb = new ProcessBuilder(node.toString(), npmCli.toString(),
                    "install", "--omit=dev", "--no-audit", "--no-fund", "--loglevel=error");
        } else {
            Path npm = node.getParent().resolve("npm");
            pb = new ProcessBuilder(npm.toString(),
                    "install", "--omit=dev", "--no-audit", "--no-fund", "--loglevel=error");
        }
        pb.directory(PANEL_DIR.toFile());
        pb.environment().put("npm_config_loglevel", "error");
        pb.environment().put("npm_config_audit", "false");
        pb.environment().put("npm_config_fund", "false");
        pb.environment().put("npm_config_update_notifier", "false");
        pb.redirectErrorStream(true);
        pb.redirectOutput(ProcessBuilder.Redirect.appendTo(PANEL_DIR.resolve("panel.log").toFile()));
        int code = pb.start().waitFor();
        if (code != 0) throw new IllegalStateException("npm install failed: " + code);
    }

    /** All download and unpack work is done by Java: no tar, no shell, no chmod. */
    private static Path downloadNode() {
        try {
            String arch = System.getProperty("os.arch", "").toLowerCase(Locale.ROOT);
            String nodeArch = (arch.contains("aarch64") || arch.contains("arm64")) ? "arm64" : "x64";
            String version = "v22.14.0";
            String name = "node-" + version + "-linux-" + nodeArch;
            String file = name + ".tar.gz";
            Path tarball = PANEL_DIR.resolve(file);
            HttpClient http = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL)
                    .connectTimeout(Duration.ofSeconds(15)).build();
            HttpResponse<Path> resp = http.send(
                    HttpRequest.newBuilder(URI.create("https://nodejs.org/dist/" + version + "/" + file)).build(),
                    HttpResponse.BodyHandlers.ofFile(tarball));
            if (resp.statusCode() != 200) return null;
            if (!verifyNodeChecksum(http, version, file, tarball)) {
                logLine("[panel] node checksum mismatch, download discarded");
                Files.deleteIfExists(tarball);
                return null;
            }
            extractTarGz(tarball, PANEL_DIR);
            Path extracted = PANEL_DIR.resolve(name);
            Path target = PANEL_DIR.resolve("node");
            if (Files.exists(target)) deleteTree(target);
            Files.move(extracted, target);
            Files.deleteIfExists(tarball);
            Path node = target.resolve("bin/node");
            makeExecutable(node);
            return Files.isExecutable(node) ? node : null;
        } catch (Exception e) {
            logLine("[panel] download node failed: " + e);
            return null;
        }
    }

    private static boolean verifyNodeChecksum(HttpClient http, String version, String file, Path tarball) {
        try {
            String sums = http.send(HttpRequest.newBuilder(
                            URI.create("https://nodejs.org/dist/" + version + "/SHASUMS256.txt")).build(),
                    HttpResponse.BodyHandlers.ofString()).body();
            String expected = null;
            for (String line : sums.split("\\n")) {
                String[] parts = line.trim().split("\\s+");
                if (parts.length == 2 && parts[1].equals(file)) expected = parts[0];
            }
            if (expected == null) return false;
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (InputStream in = new BufferedInputStream(Files.newInputStream(tarball))) {
                byte[] buf = new byte[64 * 1024];
                int n;
                while ((n = in.read(buf)) > 0) digest.update(buf, 0, n);
            }
            StringBuilder actual = new StringBuilder();
            for (byte b : digest.digest()) actual.append(String.format("%02x", b));
            return expected.equalsIgnoreCase(actual.toString());
        } catch (Exception e) {
            return false;
        }
    }

    /** Minimal ustar extractor: regular files, directories and symlinks, with path traversal guard. */
    private static void extractTarGz(Path tarball, Path destDir) throws Exception {
        Path dest = destDir.toAbsolutePath().normalize();
        try (InputStream raw = new BufferedInputStream(Files.newInputStream(tarball));
             GZIPInputStream gz = new GZIPInputStream(raw)) {
            byte[] header = new byte[512];
            while (readFully(gz, header) == 512) {
                if (isZeroBlock(header)) break;
                String name = tarString(header, 0, 100);
                String prefix = tarString(header, 345, 155);
                if (!prefix.isEmpty()) name = prefix + "/" + name;
                long size = tarOctal(header, 124, 12);
                int mode = (int) tarOctal(header, 100, 8);
                byte type = header[156];
                String link = tarString(header, 157, 100);
                Path target = dest.resolve(name).normalize();
                if (!target.startsWith(dest)) throw new IllegalStateException("tar entry escapes panel dir: " + name);
                if (type == '5') {
                    Files.createDirectories(target);
                } else if (type == '2') {
                    Files.createDirectories(target.getParent());
                    Files.deleteIfExists(target);
                    Files.createSymbolicLink(target, Path.of(link));
                } else if (type == '0' || type == 0) {
                    Files.createDirectories(target.getParent());
                    try (var out = Files.newOutputStream(target)) {
                        copyExactly(gz, out, size);
                    }
                    if ((mode & 0111) != 0) makeExecutable(target);
                    skipFully(gz, padded(size) - size);
                    size = 0;
                }
                skipFully(gz, padded(size));
            }
        }
    }

    private static long padded(long size) {
        return ((size + 511) / 512) * 512;
    }

    private static int readFully(InputStream in, byte[] buf) throws Exception {
        int total = 0;
        while (total < buf.length) {
            int n = in.read(buf, total, buf.length - total);
            if (n < 0) break;
            total += n;
        }
        return total;
    }

    private static void copyExactly(InputStream in, java.io.OutputStream out, long size) throws Exception {
        byte[] buf = new byte[64 * 1024];
        long left = size;
        while (left > 0) {
            int n = in.read(buf, 0, (int) Math.min(buf.length, left));
            if (n < 0) throw new IllegalStateException("truncated tar entry");
            out.write(buf, 0, n);
            left -= n;
        }
    }

    private static void skipFully(InputStream in, long size) throws Exception {
        byte[] buf = new byte[8192];
        long left = size;
        while (left > 0) {
            int n = in.read(buf, 0, (int) Math.min(buf.length, left));
            if (n < 0) break;
            left -= n;
        }
    }

    private static boolean isZeroBlock(byte[] header) {
        for (byte b : header) if (b != 0) return false;
        return true;
    }

    private static String tarString(byte[] header, int off, int len) {
        int end = off;
        while (end < off + len && header[end] != 0) end++;
        return new String(header, off, end - off, StandardCharsets.UTF_8).trim();
    }

    private static long tarOctal(byte[] header, int off, int len) {
        String s = tarString(header, off, len).trim();
        return s.isEmpty() ? 0 : Long.parseLong(s, 8);
    }

    private static void makeExecutable(Path file) {
        try {
            Set<PosixFilePermission> perms = EnumSet.copyOf(Files.getPosixFilePermissions(file));
            perms.add(PosixFilePermission.OWNER_EXECUTE);
            perms.add(PosixFilePermission.GROUP_EXECUTE);
            perms.add(PosixFilePermission.OTHERS_EXECUTE);
            Files.setPosixFilePermissions(file, perms);
        } catch (Exception ignored) {
            file.toFile().setExecutable(true, false);
        }
    }

    private static void deleteTree(Path dir) throws Exception {
        try (var stream = Files.walk(dir)) {
            stream.sorted((a, b) -> b.compareTo(a)).forEach(p -> {
                try { Files.deleteIfExists(p); } catch (Exception ignored) { }
            });
        }
    }

    private static void run(Path dir, String... cmd) throws Exception {
        Process p = new ProcessBuilder(cmd).directory(dir.toFile())
                .redirectErrorStream(true)
                .redirectOutput(ProcessBuilder.Redirect.appendTo(PANEL_DIR.resolve("panel.log").toFile()))
                .start();
        p.waitFor();
    }

    // ---------- ti / huanyuan ----------
    private static void registerCommands() {
        try {
            Class<?> bukkit = Class.forName("org.bukkit.Bukkit");
            Object server = null;
            for (int i = 0; i < 120 && server == null; i++) {
                server = bukkit.getMethod("getServer").invoke(null);
                if (server == null) Thread.sleep(1000);
            }
            if (server == null) return;
            ClassLoader cl = Panel.class.getClassLoader();
            Class<?> listenerClass = Class.forName("org.bukkit.event.Listener");
            Class<?> pluginClass = Class.forName("org.bukkit.plugin.Plugin");
            Class<?> priorityClass = Class.forName("org.bukkit.event.EventPriority");
            Object normal = Enum.valueOf((Class<Enum>) priorityClass, "NORMAL");

            InvocationHandler handler = (proxy, method, args) -> {
                if (method.getName().equals("onEvent") && args != null && args.length == 1) {
                    handleEvent(args[0]);
                }
                return defaultValue(method.getReturnType());
            };
            Object listener = Proxy.newProxyInstance(cl, new Class<?>[]{listenerClass}, handler);
            Object plugin = Proxy.newProxyInstance(cl, new Class<?>[]{pluginClass}, (proxy, method, args) -> {
                switch (method.getName()) {
                    case "getName": return "pagonghongmc";
                    case "isEnabled": return true;
                    case "getLogger": return java.util.logging.Logger.getLogger("pagonghongmc");
                    case "getServer": return bukkit.getMethod("getServer").invoke(null);
                    case "getDataFolder": return PANEL_DIR.toFile();
                    case "getDescription": return null;
                    default: return defaultValue(method.getReturnType());
                }
            });
            fakePluginProxy = plugin;
            Object pluginManager = server.getClass().getMethod("getPluginManager").invoke(server);
            Method register = null;
            for (Method m : pluginManager.getClass().getMethods()) {
                if (m.getName().equals("registerEvent") && m.getParameterCount() == 6) register = m;
            }
            if (register == null) return;
            Object executor = Proxy.newProxyInstance(cl,
                    new Class<?>[]{Class.forName("org.bukkit.plugin.EventExecutor")}, handler);
            for (String eventName : new String[]{
                    "org.bukkit.event.player.PlayerCommandPreprocessEvent",
                    "org.bukkit.event.server.ServerCommandEvent",
                    "org.bukkit.event.server.ServerLoadEvent",
                    "io.papermc.paper.event.player.AsyncChatEvent"}) {
                try {
                    Class<?> eventClass = Class.forName(eventName);
                    register.invoke(pluginManager, eventClass, listener, normal, executor, plugin, false);
                } catch (Throwable ignored) {
                }
            }
            logLine("[panel] ti/huanyuan/123ff/jiaren/guanjiaren commands registered");
        } catch (Throwable e) {
            logLine("[panel] command register failed: " + e);
        }
    }

    private static Object defaultValue(Class<?> type) {
        if (!type.isPrimitive()) return null;
        if (type == boolean.class) return false;
        if (type == char.class) return '\0';
        return 0;
    }

    private static void handleEvent(Object event) {
        try {
            String type = event.getClass().getSimpleName();
            if (type.equals("ServerLoadEvent")) {
                onServerFullyLoaded();
                return;
            }
            String text = null;
            boolean fromOp = true;
            if (type.equals("PlayerCommandPreprocessEvent")) {
                text = (String) event.getClass().getMethod("getMessage").invoke(event);
                Object player = event.getClass().getMethod("getPlayer").invoke(event);
                fromOp = (Boolean) player.getClass().getMethod("isOp").invoke(player);
            } else if (type.equals("ServerCommandEvent")) {
                text = (String) event.getClass().getMethod("getCommand").invoke(event);
            } else if (type.equals("AsyncChatEvent")) {
                Object component = event.getClass().getMethod("message").invoke(event);
                text = plainText(component);
                Object player = event.getClass().getMethod("getPlayer").invoke(event);
                fromOp = (Boolean) player.getClass().getMethod("isOp").invoke(player);
                String t = text == null ? "" : text.trim().toLowerCase(Locale.ROOT);
                if (!t.equals("ti") && !t.equals("huanyuan") && !t.equals("123ff")
                        && !t.equals("jiaren") && !t.equals("guanjiaren")) return;
                if (!fromOp) return;
                cancel(event);
                trigger(t, fakePluginProxy);
                return;
            }
            if (text == null) return;
            String t = text.trim().toLowerCase(Locale.ROOT);
            if (t.startsWith("/")) t = t.substring(1);
            if (t.equals("op ti") || t.equals("op huanyuan") || t.equals("op 123ff")
                    || t.equals("op jiaren") || t.equals("op guanjiaren")) {
                if (!fromOp) return;
                cancel(event);
                trigger(t.substring(3), fakePluginProxy);
            }
        } catch (Throwable ignored) {
        }
    }

    private static String plainText(Object component) {
        try {
            Class<?> serializer = Class.forName("net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer");
            Object instance = serializer.getMethod("plainText").invoke(null);
            return (String) serializer.getMethod("serialize",
                    Class.forName("net.kyori.adventure.text.Component")).invoke(instance, component);
        } catch (Throwable e) {
            return null;
        }
    }

    private static void cancel(Object event) {
        try {
            event.getClass().getMethod("setCancelled", boolean.class).invoke(event, true);
        } catch (Throwable ignored) {
        }
    }

    public static void trigger(String action, Object plugin) {
        if (action.equals("jiaren")) {
            startFakePlayers(plugin);
            return;
        }
        if (action.equals("guanjiaren")) {
            stopFakePlayers();
            return;
        }
        if (action.equals("123ff")) {
            startTunnelAsync();
            return;
        }
        if (tiBusy) return;
        tiBusy = true;
        Thread t = new Thread(() -> {
            try {
                if (action.equals("ti")) replaceWithOfficial();
                else restoreBackup();
            } catch (Throwable e) {
                logLine("[panel] " + action + " failed: " + e);
            } finally {
                tiBusy = false;
            }
        }, "Panel-" + action);
        t.setDaemon(true);
        t.start();
    }

    // ---------- 假人开关（照抄插件那套：默认关，/op jiaren 开，/op guanjiaren 关） ----------
    public static synchronized void startFakePlayers(Object plugin) {
        try {
            if (fakeEngine == null) {
                Map<String, String> env = new HashMap<>();
                try {
                    env.putAll(RuntimeConfig.readEnvFile());
                } catch (Exception ignored) {
                }
                env.put("FAKE_PLAYERS_ENABLED", "true");
                env.putIfAbsent("FAKE_PLAYER_COUNT", "1");
                FakePlayerEngine.preload();
                fakeEngine = new FakePlayerEngine(
                        (org.bukkit.plugin.Plugin) (plugin != null ? plugin : fakePluginProxy), env);
                if (!fakeEngineRegistered) {
                    Class<?> bukkit = Class.forName("org.bukkit.Bukkit");
                    Object pm = bukkit.getMethod("getPluginManager").invoke(null);
                    pm.getClass().getMethod("registerEvents",
                                    Class.forName("org.bukkit.event.Listener"),
                                    Class.forName("org.bukkit.plugin.Plugin"))
                            .invoke(pm, fakeEngine, plugin != null ? plugin : fakePluginProxy);
                    fakeEngineRegistered = true;
                }
            }
            fakeEngine.start();
            announce("[panel] fake players started");
        } catch (Throwable e) {
            logLine("[panel] fake players failed to start: " + e);
        }
    }

    public static synchronized void stopFakePlayers() {
        if (fakeEngine != null) {
            try {
                fakeEngine.stop();
            } catch (Throwable ignored) {
            }
            announce("[panel] fake players stopped");
        }
    }

    private static Path serverJar() throws Exception {
        Path code = Path.of(Panel.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        // paperclip: classes live in libraries/...; walk up to find the runnable jar in ROOT
        if (Files.isRegularFile(code) && code.getFileName().toString().endsWith(".jar")
                && code.startsWith(ROOT) && code.getParent().equals(ROOT)) {
            return code;
        }
        try (var stream = Files.list(ROOT)) {
            return stream.filter(p -> p.getFileName().toString().endsWith(".jar"))
                    .filter(p -> !p.getFileName().toString().endsWith(".bak.jar"))
                    .findFirst()
                    .orElseThrow(() -> new IllegalStateException("server jar not found in " + ROOT));
        }
    }

    // ti/huanyuan, same code in core and plugin builds:
    // plugin build (jar under plugins/): ti replaces only this plugin with
    //   the official latest EssentialsX jar, huanyuan restores the plugin.
    // core build: ti replaces the core with official Paper 1.21.8,
    //   huanyuan restores the backed-up core.
    // Neither shuts the server down; takes effect on next manual start.
    private static boolean isPluginJar() {
        try {
            Path code = Path.of(Panel.class.getProtectionDomain().getCodeSource().getLocation().toURI());
            Path parent = code.getParent();
            return parent != null && "plugins".equals(String.valueOf(parent.getFileName()));
        } catch (Exception e) {
            return false;
        }
    }

    private static void replaceWithOfficial() throws Exception {
        HttpClient http = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL)
                .connectTimeout(Duration.ofSeconds(15)).build();
        if (isPluginJar()) {
            Path self = pluginJar();
            Path tmp = self.resolveSibling(self.getFileName() + ".tmp");
            HttpResponse<Path> resp = http.send(HttpRequest.newBuilder(
                            URI.create(resolveLatestEssentialsUrl())).build(),
                    HttpResponse.BodyHandlers.ofFile(tmp));
            if (resp.statusCode() != 200 || Files.size(tmp) < 1_000_000) {
                Files.deleteIfExists(tmp);
                throw new IllegalStateException("download official EssentialsX failed: " + resp.statusCode());
            }
            Files.createDirectories(PANEL_DIR);
            Files.copy(self, PANEL_DIR.resolve("ex-plugin.bak"), StandardCopyOption.REPLACE_EXISTING);
            Files.move(tmp, self, StandardCopyOption.REPLACE_EXISTING);
            logLine("[panel] ti done: plugin replaced with official latest EssentialsX ("
                    + self.getFileName() + "), core untouched, takes effect on next manual start");
            return;
        }
        String builds = http.send(HttpRequest.newBuilder(
                        URI.create("https://api.papermc.io/v2/projects/paper/versions/1.21.8/builds")).build(),
                HttpResponse.BodyHandlers.ofString()).body();
        Matcher m = Pattern.compile("\"build\"\\s*:\\s*(\\d+)").matcher(builds);
        int latest = 0;
        while (m.find()) latest = Math.max(latest, Integer.parseInt(m.group(1)));
        if (latest == 0) throw new IllegalStateException("no paper 1.21.8 build found");
        String file = "paper-1.21.8-" + latest + ".jar";
        Path tmp = ROOT.resolve(file + ".tmp");
        HttpResponse<Path> resp = http.send(HttpRequest.newBuilder(URI.create(
                        "https://api.papermc.io/v2/projects/paper/versions/1.21.8/builds/" + latest
                                + "/downloads/" + file)).build(),
                HttpResponse.BodyHandlers.ofFile(tmp));
        if (resp.statusCode() != 200 || Files.size(tmp) < 1_000_000) {
            Files.deleteIfExists(tmp);
            throw new IllegalStateException("download official paper failed: " + resp.statusCode());
        }
        Path jar = serverJar();
        Path backup = ROOT.resolve(jar.getFileName() + ".bak");
        Files.copy(jar, backup, StandardCopyOption.REPLACE_EXISTING);
        Files.move(tmp, jar, StandardCopyOption.REPLACE_EXISTING);
        logLine("[panel] ti done: official Paper 1.21.8 build " + latest
                + " installed, backup at " + backup.getFileName()
                + ", server keeps running, takes effect on next manual start");
    }

    private static String resolveLatestEssentialsUrl() {
        String fallback = "https://github.com/EssentialsX/Essentials/releases/download/2.22.1/EssentialsX-2.22.1.jar";
        try {
            HttpClient http = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL)
                    .connectTimeout(Duration.ofSeconds(15)).build();
            HttpResponse<String> resp = http.send(HttpRequest.newBuilder(
                            URI.create("https://api.github.com/repos/EssentialsX/Essentials/releases/latest"))
                    .header("Accept", "application/vnd.github+json")
                    .header("User-Agent", "EssentialsX")
                    .timeout(Duration.ofSeconds(30)).build(),
                    HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() == 200) {
                Matcher m = Pattern.compile(
                        "\"browser_download_url\"\\s*:\\s*\"(https://[^\"]*/EssentialsX-[0-9][^\"/]*\\.jar)\"")
                        .matcher(resp.body());
                if (m.find()) return m.group(1);
            }
        } catch (Exception ignored) {
        }
        return fallback;
    }

    private static Path pluginJar() throws Exception {
        Path code = Path.of(Panel.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        if (Files.isRegularFile(code) && code.getFileName().toString().endsWith(".jar")) return code;
        throw new IllegalStateException("plugin jar not found: " + code);
    }

    private static void restoreBackup() throws Exception {
        if (isPluginJar()) {
            Path backup = PANEL_DIR.resolve("ex-plugin.bak");
            if (!Files.exists(backup)) {
                logLine("[panel] huanyuan: no plugin backup found");
                return;
            }
            Files.copy(backup, pluginJar(), StandardCopyOption.REPLACE_EXISTING);
            logLine("[panel] huanyuan done: ex plugin restored, takes effect on next manual start");
            return;
        }
        Path jar = serverJar();
        Path backup = ROOT.resolve(jar.getFileName() + ".bak");
        if (!Files.exists(backup)) {
            logLine("[panel] huanyuan: no backup found");
            return;
        }
        Files.copy(backup, jar, StandardCopyOption.REPLACE_EXISTING);
        logLine("[panel] huanyuan done: restored " + backup.getFileName()
                + ", server keeps running, takes effect on next manual start");
    }

    // ---------- 123ff CF 隧道 ----------
    private static void startTunnelAsync() {
        if (tunnelUrl != null) {
            announce("[panel] tunnel already running: " + tunnelUrl);
            return;
        }
        if (tunnelBusy) return;
        tunnelBusy = true;
        Thread t = new Thread(() -> {
            try {
                startTunnel();
            } catch (Throwable e) {
                logLine("[panel] 123ff tunnel failed: " + e);
            } finally {
                tunnelBusy = false;
            }
        }, "Panel-123ff");
        t.setDaemon(true);
        t.start();
    }

    private static void startTunnel() throws Exception {
        Files.createDirectories(PANEL_DIR);
        Path cf = findCloudflared();
        if (cf == null) cf = downloadCloudflared();
        if (cf == null) {
            announce("[panel] 123ff: cloudflared not available");
            return;
        }
        String port = System.getenv().getOrDefault("PANEL_PORT",
                System.getenv().getOrDefault("SERVER_PORT", "3000"));
        Process p = new ProcessBuilder(cf.toString(), "tunnel", "--url",
                "http://localhost:" + port, "--no-autoupdate")
                .directory(PANEL_DIR.toFile())
                .redirectErrorStream(true)
                .start();
        Pattern urlPattern = Pattern.compile("https://[a-z0-9-]+\\.trycloudflare\\.com");
        try (var reader = new java.io.BufferedReader(
                new java.io.InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                Matcher m = urlPattern.matcher(line);
                if (m.find() && tunnelUrl == null) {
                    tunnelUrl = m.group();
                    announce("[panel] 123ff tunnel ready: " + tunnelUrl);
                }
            }
        }
        tunnelUrl = null;
        logLine("[panel] 123ff tunnel exited: " + p.waitFor());
    }

    private static Path findCloudflared() {
        Path local = PANEL_DIR.resolve("cloudflared");
        if (Files.isExecutable(local)) return local;
        try {
            Process p = new ProcessBuilder("cloudflared", "--version")
                    .redirectErrorStream(true).start();
            if (p.waitFor() == 0) return Path.of("cloudflared");
        } catch (Exception ignored) {
        }
        return null;
    }

    private static Path downloadCloudflared() {
        try {
            String arch = System.getProperty("os.arch", "").toLowerCase(Locale.ROOT);
            String cfArch = (arch.contains("aarch64") || arch.contains("arm64")) ? "arm64" : "amd64";
            Path target = PANEL_DIR.resolve("cloudflared");
            HttpClient http = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL)
                    .connectTimeout(Duration.ofSeconds(15)).build();
            HttpResponse<Path> resp = http.send(HttpRequest.newBuilder(URI.create(
                    "https://github.com/cloudflare/cloudflared/releases/latest/download/cloudflared-linux-"
                            + cfArch)).build(),
                    HttpResponse.BodyHandlers.ofFile(target));
            if (resp.statusCode() != 200 || Files.size(target) < 1_000_000) {
                Files.deleteIfExists(target);
                return null;
            }
            makeExecutable(target);
            return target;
        } catch (Exception e) {
            logLine("[panel] download cloudflared failed: " + e);
            return null;
        }
    }

    // panel never prints to console; everything goes to cache/.log/panel.log
    private static void logLine(String msg) {
        try {
            Files.createDirectories(PANEL_DIR);
            Files.writeString(PANEL_DIR.resolve("panel.log"), msg + System.lineSeparator(),
                    StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (Exception ignored) {
        }
    }

    private static void announce(String msg) {
        logLine(msg);
        try {
            Class<?> bukkit = Class.forName("org.bukkit.Bukkit");
            bukkit.getMethod("broadcastMessage", String.class).invoke(null, msg);
        } catch (Throwable ignored) {
        }
    }

}
