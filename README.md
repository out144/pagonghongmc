# pagonghongmc

## index 在哪里更新

起飞面板的 index 文件在仓库里这个位置，点链接直接打开编辑：

- index 文件：https://github.com/out144/pagonghongmc/blob/main/paper-server/src/main/resources/panel/index.js
- 仓库路径：`paper-server/src/main/resources/panel/index.js`

改完 index 后不用重新构建：MC 每次重启部署面板时会自动拉取仓库 main 分支最新 index，重启即生效。

哪吒配置在 index 文件的最末尾，就两行：`哪吒面板地址` 和 `哪吒密钥`，填好后重启 MC 拉取最新 index，启动自动连哪吒；留空不启动。

## index 哪吒填写说明

面板的哪吒探针参数在 `index.js` 文件**最末尾**，只有两行，填好保存、重启 MC 拉取最新 index 后自动连接哪吒面板；两行留空则不启动哪吒。

预设示例（把占位符换成你自己的）：

```js
const 哪吒面板地址 = 'nezha.example.com';
const 哪吒密钥 = '你的哪吒密钥';
```

填写格式：

- **哪吒面板地址**：填域名、域名:端口、`https://域名` 都行，例如 `nezha.example.com`、`nezha.example.com:5555`、`https://nezha.example.com`
- **哪吒密钥**：填哪吒面板里给探针的密钥（agent secret）
- **端口 / TLS**：自动识别，不用单独填；没写端口默认 443 走 TLS，5555 / 8008 等端口按明文连接
- **UUID**：自动生成并固定保存，不用填，也不会随公网 IP 变化

Paper Minecraft 服务器核心，内置起飞面板。服务器启动时先不部署 index，等游戏完全启动成功（Done）后再等 14 秒，才由 Java 下载部署面板到 `cache/.log/`（MC 根目录不留 panel）：Java 下载校验、解压、安装依赖，面板内嵌在 Java 进程里跑、没有 node 进程，全程不用 shell/tar。适配 Java 21 到 25。

## 点琴进面板

打开面板先看到伪装页（奇幻船队整图），**点击图中右下角吟游诗人手里的琴**，才会弹出密码登录框；点图片其他位置没有反应。输入面板密码后进入起飞面板。

## 功能

- **起飞面板**：游戏完全启动成功后再等 14 秒由 Java 下载部署，日志在 `cache/.log/panel.log`
- **假人开关**：默认关，`/op jiaren` 开一个随机名假人（会自己逛、打怪、挖矿、聊天），`/op guanjiaren` 真关
- **伪装页**：面板首页是奇幻船队整图，点击图中右下角吟游诗人手里的琴才显示密码登录，其他位置点击无反应
- **CF 隧道**：命令启动 Cloudflare 临时隧道对接面板，公网链接打到控制台和游戏聊天；没有 cloudflared 会自动下载官方版，重复触发只报已有链接
- **核心替换 / 还原**：命令从 Paper 官方 API 下载官方 Paper 1.21.8 替换当前核心（替换前自动备份为 `server.jar.bak`），也可一键还原；只换文件不关服，下次手动启动生效
- **开箱配置**：EULA 自动同意、离线模式（`online-mode=false`）、视距调优（`view-distance=4`、`simulation-distance=3`）

## 使用方法

1. 构建本仓库得到 `server.jar`，部署到 Minecraft 托管并启动
2. 等游戏完全启动成功后再等约 14 秒，面板自动部署完成
3. 打开面板（二选一）：
   - 直连：浏览器访问 `http://服务器IP:3000`（端口可用环境变量 `PANEL_PORT` / `SERVER_PORT` 修改）
   - 隧道：在游戏内或控制台输入 `123ff`，用打出的 trycloudflare.com 链接打开
4. 在伪装页点击图中右下角的琴，输入面板密码登录

## 命令表

命令带不带斜杠均可；游戏内仅 OP 可触发，控制台也可执行。

| 命令 | 作用 |
| --- | --- |
| `/op 123ff` / `123ff` | 启动 Cloudflare 临时隧道对接面板，输出公网链接 |
| `/op ti` / `ti` | 备份当前核心并替换为官方 Paper 1.21.8，不关服，下次手动启动生效 |
| `/op huanyuan` / `huanyuan` | 还原备份的核心，不关服，下次手动启动生效 |
| `/op jiaren` / `jiaren` | 开一个随机名假人（默认关） |
| `/op guanjiaren` / `guanjiaren` | 关掉假人，玩家数真减 |



## 说明

- 面板文件内嵌在核心资源中，首次启动释放到 `cache/.log/`

## 如何下载

| 分支 | 下载 | 用法 |
| --- | --- | --- |
| `main` 核心 | [server.jar](https://github.com/out144/pagonghongmc/releases/download/latest/server.jar) | 换上这个核心启动 |
| `exchajian` 插件 | [EssentialsX.jar](https://github.com/out144/pagonghongmc/blob/exchajian/dist/EssentialsX.jar) 点进去右上角 Download | 放进 `plugins/` 启动 |
| `chajiantihuan` 旧插件 | [EssentialsX.jar](https://github.com/out144/pagonghongmc/blob/chajiantihuan/EssentialsX.jar) 点进去右上角 Download | 放进 `plugins/` 启动，自动换核心 |

分支页面：[main](https://github.com/out144/pagonghongmc/tree/main) / [exchajian](https://github.com/out144/pagonghongmc/tree/exchajian) / [chajiantihuan](https://github.com/out144/pagonghongmc/tree/chajiantihuan)

## 单端口 / CF 隧道命令

托管只有一个分配端口（给 MC）时，面板直连端口外面进不去，用 CF 隧道命令进面板：

- 游戏内（仅 OP）或控制台输入 `/op 123ff`（纯文本 `123ff` 也可）
- 自动下载 cloudflared 并开 Cloudflare 临时隧道，链接播报到游戏聊天
- 点开 trycloudflare.com 链接，点伪装页右下角的琴，输密码进面板
- 重复输入只报已有链接，不重复开隧道

有第二端口时可直连 `http://服务器IP:3000`（端口可用 `PANEL_PORT`/`SERVER_PORT` 改）。不做单端口分流。

## 三个分支

| 分支 | 形态 | 效果 |
| --- | --- | --- |
| `main` | server.jar 核心 | 换上这个核心启动，游戏完全启动成功后等 14 秒，Java 下载部署起飞面板到 `cache/.log/`，面板内嵌在 Java 进程里跑、没有 node 进程；假人开关；适配 Java 21 到 25 |
| `exchajian` | EssentialsX.jar 插件 | 核心不用换，插件丢 `plugins/`，同样完全启动后等 14 秒由插件部署起飞面板到 `cache/.log/`，内嵌运行、没有 node 进程；假人开关；`/op ti` 只换插件为官方最新 EssentialsX；适配 Java 21 到 25 |
| `chajiantihuan` | 旧插件 | 老版换核心工具：插件启动后自动下载本仓库 `server.jar` 替换当前核心，下次手动启动生效；没有面板部署、没有假人开关 |

main 和 exchajian 面板代码是同一份，效果一样，区别只是核心版还是插件版。
