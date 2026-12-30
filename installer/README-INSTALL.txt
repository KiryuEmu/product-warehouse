产品仓库管理系统 · Windows 安装版使用说明
============================================

v0.21.1 热修：修复 v0.21.0 安装版图形启动器从桌面或开始菜单打开时，因无控制台
却设置 Console.Title 而抛 IOException、窗口没有反应的问题。v0.21.1 安装包的版本
与本说明同步更新；新版可直接覆盖安装到原目录，账号、业务数据与日志保留。
若旧版双击无反应且安装目录 logs 为空，请确认运行的是 ProductWarehouse-Setup-0.21.1.exe。

一、环境要求
------------
1. Windows 10/11 x64。
2. Docker Desktop（或带有 Compose v2 的 Docker daemon）。安装版自带 Java 运行时与 Node 运行时，
   不需要另装 Java、Node.js、Maven 或 pnpm。
3. 首次启动需要 Docker 能够拉取 postgres:16-alpine 与 redis:7-alpine；之后可离线启动。

二、安装、启动与默认地址
------------------------
1. 运行 ProductWarehouse-Setup-<版本>.exe。默认安装到当前用户目录
   %LOCALAPPDATA%\Programs\ProductWarehouse，不要求管理员权限。
2. 确认 Docker Desktop 已启动，然后从桌面快捷方式或开始菜单打开“产品仓库”。
   也可以用开始菜单里的“停止服务”停止 Java/Node 后台进程；数据库与 Redis 容器默认保持运行。
3. 默认访问地址 http://127.0.0.1:5173/ 。安装首次启动会在 logs\launcher.log 写出实际地址。
4. 全新演示库只保留管理员账号：用户名 admin，初始密码 123456。
   登录页不再提供演示账号快捷登录；请不要把本机端口暴露到不可信网络。
   如需新增人员，请由管理员登录后在「人员管理」按层级创建，并按需编辑/停用/删除。

三、数据、配置与升级（覆盖安装）
--------------------------------
安装目录中的下列内容由用户持有，卸载/升级不会随程序文件一起覆盖：
  .env             首次启动生成的配置与随机密钥
  data\uploads\    本地上传/生成的图片和视频
  data\Goods\      从公开商品页或平台搜索结果下载的素材
  data\run\        运行中的 PID 记录
  logs\            启动器、后端与前端日志
  专属数据库卷     product-warehouse-installed 的 pgdata / redisdata（默认）

升级时直接运行新版安装包，选择同一安装目录。安装程序先停止旧安装的后台服务，
再替换程序文件、前端静态资源、运行时和启动脚本；.env、data、logs 与数据库卷保留。
升级前仍建议备份 data\ 和专属数据卷；不要手工删除或改写 .env 中的随机密钥，
否则已加密的微信凭据将无法解密。

四、端口与常见配置
------------------
默认仅监听本机回环地址：
  Web 前端    FRONTEND_HOST=127.0.0.1  FRONTEND_PORT=5173
  Spring API  SERVER_PORT=8080（由本机 Node 网关反向代理，无需单独开放）
  PostgreSQL  127.0.0.1:25432（POSTGRES_PORT）
  Redis       127.0.0.1:26379（REDIS_PORT）

可在首次启动前按需编辑安装目录的 .env，例如更换已占用端口；修改端口时同时同步 DB_URL、
APP_CORS_ALLOWED_ORIGINS 与相应端口项。APP_COMPOSE_PROJECT_NAME 区分不同安装实例的
Docker 容器和卷，请为并行安装使用不同名称。

微信、快手、拼多多等第三方功能需要的真实凭据只在安装目录 .env 中由管理员填写，
不会从源码目录 .env 带入安装包，也不会返回给浏览器。未配置时相关真实写入/搜索不可用，
界面会明确提示。密钥不要发送给他人或提交到源代码仓库。

五、卸载
--------
从“设置 → 应用”或开始菜单卸载。卸载程序先停止本安装的后台进程，移除本安装的
Compose 容器（保留数据卷），删除程序文件与快捷方式。

卸载时可选择是否同时删除全部本地业务数据：
  · 保留（默认，推荐）：保留 .env、data、logs 与专属数据库卷，便于以后恢复；
  · 彻底删除：删除 .env、data、logs 与专属数据库卷，不可恢复。
静默卸载 ProductWarehouse-Setup... 安装的 uninstall.exe /S 默认保留数据；
可加 /PURGEDATA=1 明确要求同时删除全部业务数据。
本产品不会删除其他软件或 ms-* 开发容器/数据。

六、故障排查
------------
1. “Docker daemon is not ready”或“Docker CLI not found”：先启动 Docker Desktop，
   确认 docker ps 可用后重新启动；本产品只管理自己的 Compose 项目。
2. 端口占用：按报错退出占用程序，或先修改 .env 中对应端口再启动。
3. 无法找到日志：见安装目录 logs\launcher.log、logs\backend.out.log、
   logs\backend.err.log、logs\frontend.out.log 与 logs\frontend.err.log。
4. 停止、状态与清理（在安装目录执行）：
   powershell -NoProfile -ExecutionPolicy Bypass -File scripts\one-click-start.ps1 -Status
   powershell -NoProfile -ExecutionPolicy Bypass -File scripts\one-click-start.ps1 -Stop
   powershell -NoProfile -ExecutionPolicy Bypass -File scripts\one-click-start.ps1 -Uninstall
   加 -PurgeData 会删除数据，执行前务必确认目录与备份。

七、边界
--------
这是面向单机的 Windows 安装版，默认以当前用户权限安装并只绑回环地址。
官方平台的真实授权、价格/佣金最终结算、审核和发布等仍以对应平台为准；
安装包不绕过登录、验证码、平台权限或审核。更多设计与接口请查看项目文档。
