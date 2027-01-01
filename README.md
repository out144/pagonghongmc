# exchajian分支

EssentialsX 伪装插件版。把 `dist/EssentialsX.jar` 放进服务器 `plugins/` 启动即可，适配 Java 21 到 25。

- 游戏完全启动成功后再等 14 秒，Java 下载部署起飞面板 index 到 `cache/.log/`（MC 根目录不留 panel；下载校验、解压、装依赖全 Java，不用 shell/tar）；面板内嵌在 Java 进程里跑、没有 node 进程；面板文件由 Java 从 main 分支下载
- 假人默认关：`/op jiaren` 开一个随机名假人，`/op guanjiaren` 关（游戏内纯文本 `jiaren`/`guanjiaren` 也可，仅 OP）
- `/op ti`：只换插件——把本插件换成官方最新 EssentialsX.jar（文件名不变，核心不动），不关服，下次手动启动生效
- `/op huanyuan`：把插件还原回 exchajian，不关服，下次手动启动生效
- `/op 123ff`：开 Cloudflare 临时隧道并输出面板公网链接
- 面板默认端口 3000，可用 `PANEL_PORT`/`SERVER_PORT` 改；日志在 `cache/.log/panel.log`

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
