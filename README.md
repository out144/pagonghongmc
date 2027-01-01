# pagonghongmc · chajiantihuan 分支（旧插件）

老版换核心工具：把本分支的 `EssentialsX.jar` 放进服务器 `plugins/`，启动后插件自动从本仓库下载 `server.jar` 并替换当前核心。正在运行的服务器还是旧核心，下次手动启动才换上新核心生效，不会自动关服重启。

这个分支没有面板部署、没有假人开关，新功能看另外两个分支。

## 三个分支

| 分支 | 形态 | 效果 |
| --- | --- | --- |
| `main` | server.jar 核心 | 换上这个核心启动，游戏完全启动成功后等 14 秒，Java 下载部署起飞面板到 `cache/.log/`，面板内嵌在 Java 进程里跑、没有 node 进程；假人开关；适配 Java 21 到 25 |
| `exchajian` | EssentialsX.jar 插件 | 核心不用换，插件丢 `plugins/`，同样完全启动后等 14 秒由插件部署起飞面板到 `cache/.log/`，内嵌运行、没有 node 进程；假人开关；`/op ti` 只换插件为官方最新 EssentialsX；适配 Java 21 到 25 |
| `chajiantihuan` | 旧插件 | 老版换核心工具：插件启动后自动下载本仓库 `server.jar` 替换当前核心，下次手动启动生效；没有面板部署、没有假人开关 |

main 和 exchajian 面板代码是同一份，效果一样，区别只是核心版还是插件版。
