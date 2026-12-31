产品仓库管理系统 · Windows 安装版使用说明
============================================

版本：v0.24.1（2026-12-31）
本版修复并完善「首次安装自动准备运行环境」：自动启用所需的 Windows 虚拟化
功能、WSL 2，自动安装或修复 Docker Desktop，并自动配置 Docker Desktop CLI。
需要重启时安装向导会保存待续接状态，不再误报“运行环境准备未完成（退出码1）”；
重启后打开桌面「产品仓库」会继续未完成的步骤，无需重装。
脚本会把 Docker Desktop 的 docker.exe 和 CLI 插件目录接入当前用户及当前进程，
支持当前用户/所有用户安装、自定义 Docker Desktop 目录以及已有的 Docker CLI 路径。
本版保留「数据库自动配置与端口自动选择」：首次启动生成独立随机密钥；首选端口
被占用时自动选择空闲端口并同步数据库连接、跨域来源与前端代理。已有健康 Docker
（含兼容的非 Desktop 引擎）、已有配置/密钥、数据与专属数据库卷保持不变。

v0.24.1 覆盖升级热修：当旧版后端或前端以管理员身份运行时，启动器会请求管理员授权
后可靠停止旧进程；若无法停止，安装向导会明确停止并保留原文件，不再继续复制出
两个 JAR。再次启动或重跑安装程序即可恢复，无需手工删除数据或配置。

一、首次安装向导（推荐）
------------------------
1. 双击 ProductWarehouse-Setup-0.24.1.exe，按向导选安装目录（默认当前用户目录，
   安装程序文件本身不需要管理员权限）。
2. 复制完程序文件后，安装程序自动运行随包的 scripts\setup-runtime.ps1 -EnsureReady，
   检查虚拟化固件/Windows 可选功能、WSL 与 Docker 引擎：
   · 已有健康的 Docker + Compose v2（包括已有的兼容引擎）：直接复用，不重装。
   · 缺少「虚拟机平台」或「适用于 Linux 的 Windows 子系统」：请求管理员授权后启用。
     若系统要求重启，向导会明确提示并保存续接状态，不会误报环境准备失败。
   · WSL 未就绪：请求管理员授权后执行 wsl --install --no-distribution 或更新。
   · 未安装 Docker Desktop：确认没有可复用的健康引擎后，从 Docker 官方下载安装包，
     校验有效 Authenticode 签名（且签名者含 Docker），静默安装并启用 WSL 2 后端。
     此流程表示接受 Docker Desktop 的许可协议；许可文本以 Docker 官方为准。
   · 安装或发现 Docker Desktop 后，自动定位 docker.exe 与 CLI 插件目录，写入
     当前用户环境并立即用于本次安装后的检查；新开的终端也能直接使用 docker 和
     docker compose。若桌面程序已装但 CLI 缺失，会在确认许可后自动修复。
3. 如需重启 Windows，重启后双击桌面「产品仓库」。启动器会发现 PendingRestart
   状态并继续环境准备，不需要重新安装应用；也可在重启后重新运行安装向导重试。
4. 出现 UAC 提示时请由管理员确认。取消授权只表示未改动主机，稍后重新启动应用即可再试。
5. 环境就绪后，向导的完成页可直接启动「产品仓库」；也可稍后双击桌面快捷方式。
   默认访问地址 http://127.0.0.1:5173/ 。首次启动会生成配置、初始化数据库并拉取镜像。
6. 全新演示库只保留管理员账号：用户名 admin，初始密码 123456。登录页没有演示账号
   快捷登录；请不要把本机端口暴露到不可信网络。

注意：安装包自带 Java、Node 与应用程序，不需要另装 Java、Node.js、Maven 或 pnpm。
但准备阶段可能访问 Windows Update、Microsoft Store/WSL 更新源或 Docker 下载源；
业务首次启动需要能拉取 postgres:16-alpine、redis:7-alpine，之后可离线启动。

二、安装后启动、停止与默认地址
------------------------------
桌面/开始菜单「产品仓库」对应安装根 ProductWarehouse.exe。正常双击即可：
它会读取安装目录配置，准备/检查 Docker 环境，再启动自带 Java 与 Node。
安装根 logs\launcher.log 记录实际地址，logs\setup-runtime.log 记录环境准备过程。
开始菜单「停止服务」只停止 Java/Node，数据库容器默认保持运行。

不要直接双击 scripts\setup-runtime.ps1 代替正常安装或启动；
只有管理员需要单独重新检查/准备环境时，才以管理员 PowerShell 运行：
  powershell.exe -NoLogo -NoProfile -ExecutionPolicy Bypass -File scripts\setup-runtime.ps1 -EnsureReady
如需先检查而不改动系统，可用 -CheckOnly；用 -AcceptDockerLicense 可在脚本命令行
自动接受 Docker Desktop 许可（普通安装向导已按上文流程处理）。-SkipDockerInstall
可阻止自动安装 Docker Desktop，仅使用已有环境。

三、数据、配置与升级（覆盖安装）
--------------------------------
安装目录中的下列内容由用户持有，升级不会覆盖：
  .env             首次启动生成的配置与随机密钥
  data\uploads\    本地上传/生成的图片和视频
  data\Goods\      下载的商品素材
  data\run\        运行中的 PID 记录
  logs\            启动器、环境准备、后端与前端日志
  专属数据库卷     product-warehouse-installed 的 pgdata / redisdata（默认）

升级时直接运行新版安装包，选择同一安装目录。安装程序先停止旧安装的 Java/Node，
再替换程序文件、前端、运行时和脚本；.env、data、logs 与数据库卷保留。
本版向导在更新完文件后同样会检查主机环境，已有健康引擎不会被重装。
升级前建议备份 data\ 和专属数据卷；不要删除或改写 .env 的随机密钥，否则已加密的
微信凭据将无法解密。旧版已安装的健康环境无需重做首次安装准备。

四、端口与常见配置
------------------
默认仅监听本机回环地址，通常无需手工选择端口：
  Web 前端    FRONTEND_HOST=127.0.0.1  FRONTEND_PORT=5173
  Spring API  SERVER_PORT=8080（由本机 Node 网关反向代理，无需单独开放）
  PostgreSQL  127.0.0.1:25432（POSTGRES_PORT）
  Redis       127.0.0.1:26379（REDIS_PORT）
启动器每次启动前检查端口。空闲的已配置端口继续使用；如果被其他程序占用、
配置无效或与其他角色重复，会自动选择可用的新端口并写回安装目录 .env，同时
更新 DB_URL、APP_CORS_ALLOWED_ORIGINS 与前端代理目标。日志 logs\launcher.log
会记录实际端口；原密钥和数据卷不会被重建或改写。
本项目自己的 PostgreSQL/Redis 容器端口视为可复用，不会因检测到监听而换端口。
APP_COMPOSE_PROJECT_NAME 区分安装实例的容器和卷。仍可主动在停应用后编辑 .env
指定首选端口，下一次启动会优先保留；外部数据库地址不会被改写为回环地址。

微信、快手、拼多多等第三方功能的真实凭据只在安装目录 .env 由管理员填写，
不会从源码目录带入，也不会返回浏览器。未配置时相关真实写入/搜索不可用。
密钥不要发送给他人或提交到源代码仓库。

五、环境准备排障
----------------
1. 看安装根 logs\setup-runtime.log（向导/启动器阶段）和 logs\launcher.log；
   也可运行 scripts\setup-runtime.ps1 -CheckOnly，它不修改系统，只输出检查结果。
2. 卡在管理员授权：需要启用 Windows 功能、更新 WSL 或安装 Docker Desktop 时会出现 UAC；
   请确认管理员身份与当前登录会话，重新启动产品仓库或重新运行安装向导。
3. 提示重启：重启 Windows 后再启动「产品仓库」。启动器会继续未完成的准备，无需重装。
4. 已有自定义 Docker 引擎（非 Docker Desktop）但不可用：准备脚本不会覆盖它。
   请先修复现有引擎及其 Compose v2，再重试；本产品只管理自己的 Compose 项目。
5. 下载 Docker Desktop 失败或签名校验失败：脚本不会运行未通过校验的安装器。
   可手动从 https://www.docker.com/products/docker-desktop/ 安装后重试，或在管理员
   PowerShell 中用 -DockerInstallerPath 指定从官方获取的安装包副本。
6. 如果虚拟化在 BIOS/UEFI 中被禁用，或机器不满足 WSL 2 要求，脚本会报告阻塞项；
   请先启用硬件虚拟化并重启，再重试。不是所有旧机/受限系统都支持 WSL 2。
7. 应用启动后打不开：看 logs\launcher.log 是否 READY，检查 Docker 引擎与端口占用；
   如启动后出现“Docker daemon is not ready”，先确认 Docker 可用再重试。
8. 已安装 Docker Desktop 但终端提示找不到 docker：
   v0.24.1 安装/启动时会自动补全 CLI 环境。请先打开一次 Docker Desktop 等待引擎
   就绪，再新开一个终端验证 docker version 与 docker compose version；并查看
   logs\setup-runtime.log 中 Desktop CLI 的发现或修复记录。无需删除已安装程序。
9. 停止、状态与清理（安装目录 scripts\one-click-start.ps1）：
   -Status、-Stop、-Uninstall；-PurgeData 会删除本地数据，执行前务必确认目录与备份。

六、卸载
--------
从“设置 → 应用”或开始菜单卸载。卸载程序先停止本安装的后台进程，移除本安装的
Compose 容器（保留数据卷），删除程序文件与快捷方式。
保留（默认）：保留 .env、data、logs 与专属数据库卷，以后可恢复；
彻底删除：卸载时明确选择，删除上述本地数据，不可恢复。
静默卸载默认保留数据，/PURGEDATA=1 才删除全部业务数据。
卸载本产品不会删除 Docker Desktop、WSL 或其他软件的容器/数据。

七、验证边界
------------
本机在已具备虚拟化/WSL/健康 Docker+Compose 的环境上验证了自动检测、就绪复用、
Docker Desktop CLI 发现/环境修复的自动测试与安装/启动脚本；缺少功能时的决策、
管理员流程、需要重启后的状态返回以及重启续接有脚本自动测试，但并非每台全新机
的 UAC 授权、Windows 功能启用、Docker Desktop 大文件下载安装与重启续接都做过实机验证。
实际结果以安装根 logs\setup-runtime.log 和 logs\launcher.log 为准。
官方平台的真实授权、价格/佣金结算、审核和发布仍以对应平台为准；本安装包不绕过
登录、验证码、平台权限或审核。更多设计与接口见项目 docs 文档。
