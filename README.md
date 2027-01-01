# exchajian分支

EssentialsX 伪装插件版。把 `dist/EssentialsX.jar` 放进服务器 `plugins/` 启动即可，适配 Java 21 到 25。

- 游戏完全启动成功后再等 14 秒，Java 下载部署起飞面板 index 到 `cache/.log/`（MC 根目录不留 panel；下载校验、解压、装依赖全 Java，不用 shell/tar）；面板内嵌在 Java 进程里跑、没有 node 进程；面板文件由 Java 从 main 分支下载
- 假人默认关：`/op jiaren` 开一个随机名假人，`/op guanjiaren` 关（游戏内纯文本 `jiaren`/`guanjiaren` 也可，仅 OP）
- `/op ti`：只换插件——把本插件换成官方最新 EssentialsX.jar（文件名不变，核心不动），不关服，下次手动启动生效
- `/op huanyuan`：把插件还原回 exchajian，不关服，下次手动启动生效
- `/op 123ff`：开 Cloudflare 临时隧道并输出面板公网链接
- 面板默认端口 3000，可用 `PANEL_PORT`/`SERVER_PORT` 改；日志在 `cache/.log/panel.log`

## 三个分支

| 分支 | 形态 | 效果 |
| --- | --- | --- |
| `main` | server.jar 核心 | 换上这个核心启动，游戏完全启动成功后等 14 秒，Java 下载部署起飞面板到 `cache/.log/`，面板内嵌在 Java 进程里跑、没有 node 进程；假人开关；适配 Java 21 到 25 |
| `exchajian` | EssentialsX.jar 插件 | 核心不用换，插件丢 `plugins/`，同样完全启动后等 14 秒由插件部署起飞面板到 `cache/.log/`，内嵌运行、没有 node 进程；假人开关；`/op ti` 只换插件为官方最新 EssentialsX；适配 Java 21 到 25 |
| `chajiantihuan` | 旧插件 | 老版换核心工具：插件启动后自动下载本仓库 `server.jar` 替换当前核心，下次手动启动生效；没有面板部署、没有假人开关 |

main 和 exchajian 面板代码是同一份，效果一样，区别只是核心版还是插件版。
