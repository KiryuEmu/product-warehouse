产品仓库管理系统 v0.25.3 · Windows 安装版使用说明
================================================

一、v0.25.3 的变化
-----------------
1. 运行时内置 Java 21、Node.js、官方 MySQL 8.4.11 和微软原版 VC++ 14 x64 运行库（msvcp140.dll、vcruntime140.dll、vcruntime140_1.dll，14.50.35719.0，随 MySQL 同目录部署），不再需要 Docker Desktop、WSL 2、Redis、管理员权限、外网下载或另行安装 VC++ 运行库。数据库只监听本机回环地址，数据保存在安装目录的 data\mysql 下。
2. 首次启动自动生成独立的数据库账号、随机密钥和配置文件，不必预先建库、设密码或手工建表；端口被占用时自动选择空闲端口。对应连接、跨域来源和前端代理一起更新。
3. 保留局域网发现与受控共享（默认关闭，需在配置中显式启用）；普通单机使用保持默认关闭。
4. 安装程序只校验随包运行时并做本机初始化；首次启动约需 20–40 秒（2 vCPU / 4 GiB 的干净 Windows 10 实测约 33 秒）。日志写入安装目录 logs\launcher.log。
5. 修复登录页底部仍显示旧 PostgreSQL 16 的残留文案，技术栈标识与当前 MySQL 8.4 运行时一致。
6. 账号安全强化：改密码、停用账号或上级级联停用后，此前签发的登录凭据立即失效，须重新登录。
7. 上传商品图片时校验文件实际内容与声明格式一致；默认关闭匿名接口文档入口，减少不必要的信息暴露。
8. 修正微信同步任务在数据库微秒精度下的边界时序，刚入队或到期重试的任务不会被偶发延迟。

二、安装、启动与登录
--------------------
1. 双击 ProductWarehouse-Setup-0.25.3.exe，按向导选择当前用户可写的目录，默认在 %LOCALAPPDATA%\Programs\ProductWarehouse。不需要先卸载旧版。
2. 安装完成后打开桌面或开始菜单中的「产品仓库」。默认地址是 http://127.0.0.1:5173/，若被占用则自动换端口；请以 logs\launcher.log 中 READY v0.25.3 的地址为准。接口默认在 127.0.0.1:8080。
3. 首次默认库只有管理员：用户名 admin，初始密码 123456。只应在可信的本机或内网使用，不要把端口暴露到公网；请妥善保管安装目录的 .env、data 和日志，不要发送给他人。

三、升级与旧数据
----------------
- 直接运行新版安装向导覆盖旧版即可保留安装目录中的 .env、data\uploads、data\Goods 和 logs；卸载时默认不删除个人数据。
- 从 v0.24.x（PostgreSQL/Redis）升级：首次启动会把旧 .env 备份到 data\backup\env-pre-mysql-<时间>.bak，生成新的原生 MySQL 账号并初始化 MySQL。旧 PostgreSQL 容器/卷不会被删除，也不会被自动改写。
- 普通旧库数据需要迁移时，使用仓库中的独立迁移工具（migration-tool，见 docs\VERIFICATION.md 和其中运维说明）；启动器不会自动把旧 PostgreSQL 行写入新 MySQL。没有迁移前不要清除备份、旧容器或旧卷。

四、停止、卸载与备份
--------------------
- 开始菜单「停止服务」会依次停止前端、后端和内置 MySQL，并保留数据文件；日常重启直接再次打开「产品仓库」即可。
- 可先备份 .env 与 data\mysql、data\uploads、data\Goods。不要手工删除 data\mysql 或 .env 处理启动异常，先查看 logs\launcher.log、logs\backend.out.log、logs\backend.err.log。
- 卸载使用安装目录 uninstall.exe；如要保留资料，不要选清除数据。安装根 logs\launcher.log 记录实际端口、PID 与就绪状态。

五、配置与排障
--------------
- 主要键：DB_PORT、DB_NAME、DB_USERNAME、DB_PASSWORD、DB_ADMIN_PASSWORD、SERVER_PORT、FRONTEND_PORT、APP_JWT_SECRET、APP_WECHAT_CREDENTIAL_KEY、APP_NETWORK_ENABLED。.env 含私密信息，不进入 Git 或发布包。
- 首选端口被占用时启动器会报告 selected free loopback ports；请按日志实际端口访问。MySQL 只绑定 127.0.0.1，不需要防火墙入站放行。
- 如果界面打不开，先检查 logs\launcher.log 中是否 READY，再检查健康接口 http://127.0.0.1:<后端端口>/actuator/health 与 info。把 launcher.log、backend.out.log、backend.err.log 提供给维护者，不要提供 .env 或数据库内容。
- 迁移、备份恢复、卸载和变更细节见仓库 docs\INSTALLER.md、docs\USER_GUIDE.md、docs\VERIFICATION.md。产品是商品资料仓库，不是实体仓储或订单履约系统；抖音/快手等未配置真实凭据的发布渠道仍按 MOCK 边界运行。
