# exchajian分支

EssentialsX 伪装插件版。把 `dist/EssentialsX.jar` 放进服务器 `plugins/` 启动即可，适配 Java 21 到 25。

- 游戏完全启动成功后再等 14 秒，Java 下载部署起飞面板 index（下 Node 校验解压、装依赖、拉起，全 Java，不用 shell/tar）；面板文件由 Java 从 main 分支下载
- 假人默认关：`/op jiaren` 开一个随机名假人，`/op guanjiaren` 关（游戏内纯文本 `jiaren`/`guanjiaren` 也可，仅 OP）
- `/op ti`：只换插件——把本插件换成官方最新 EssentialsX.jar（文件名不变，核心不动），不关服，下次手动启动生效
- `/op huanyuan`：把插件还原回 exchajian，不关服，下次手动启动生效
- `/op 123ff`：开 Cloudflare 临时隧道并输出面板公网链接
- 面板默认端口 3000，可用 `PANEL_PORT`/`SERVER_PORT` 改；日志在 `cache/.log/panel.log`
