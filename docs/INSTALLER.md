# Windows 安装包（v0.25.5）

> **2027-01-02 GitHub 上传完成（当前发布状态；覆盖下文历史“仅本地/未上传/暂停上传”状态）**：按用户要求已将发布源码提交 `main`（`9db754dc1c3ed26d138e955a5a32f4ab0634458f`）与 9 个 annotated tags `v0.22.0`、`v0.23.0`、`v0.24.0`、`v0.24.1`、`v0.25.0`、`v0.25.2`、`v0.25.3`、`v0.25.4`、`v0.25.5` 推送至公开仓库 `KiryuEmu/product-warehouse`。9 个正式 GitHub Release 均已发布，各含 3 项原始资产：安装器、同名 `.exe.sha256`、独立后端 JAR，共 27 项；**GitHub Latest = v0.25.5**。v0.25.1 是未交付的中间实测版，不单独发布。上传只归档已验证的本地构建，不改变各版本的功能/测试/未签名边界；v0.25.5 未重做真实微信重抓、全量101项或本版安装烟测。发布记录提交只更新文档，不重建或修改任何发布资产。Release：https://github.com/KiryuEmu/product-warehouse/releases/tag/v0.25.5 。

> **v0.25.5 当前交付（2027-01-02，已发布 GitHub Releases）**：小程序已抓商品重抓改为按抓取日期与商品全称新建不可变 Goods 快照，同日重名自动 ` (2)`、` (3)`…，旧素材不清理；前端小程序抓取超时30s→300s。安装架构、随包 JRE/Node/MySQL/VC++ 与认证助手均沿用 v0.25.4；最终 `dist\installer\ProductWarehouse-Setup-0.25.5.exe` **141,463,459 B / SHA-256 `ede1fd9797698232b535a8c028ed513a8748f4b612f8f016b3593322433f3269`**，manifest版本0.25.5；后端 **68,140,871 B / `e8f301143aa315ee85a12e2400c593a27fc5d39d4f6a3d4517ea2256193ac1ad`**。后端定向9项通过、前端构建通过；安装包仅构建/哈希核对，**未做本版实机安装或升级烟测**，未签名。详见 [VERIFICATION.md](VERIFICATION.md) 顶部。以下 v0.25.4 及更早为历史已验证版本。

> **v0.25.4 上一版（历史，2027-01-01，已发布 GitHub Releases）**：修复 LAN 认证助手未随包发布的实际缺陷。安装器现在同步打包 `app\pw-auth-agent.jar`，随包 JRE jlink 模块含 `jdk.httpserver`；manifest 版本 0.25.4 / `lanDiscovery` 标注随包 agent。`one-click-start.ps1` 在 `APP_NETWORK_ENABLED=false`（默认）时保持单机启动；为 true 时校验私有控制 token 与可被节点访问的 advertise HTTPS URL，启动并等待随包认证助手健康，再启动后端/前端。`stop-installed.ps1` 同时停助手；升级只补缺失配置、保留已有 `.env` 与数据库。最终 `dist\installer\ProductWarehouse-Setup-0.25.4.exe` **141,452,294 B，SHA-256 `6362725c5dc189fb13ff926bc23c5b4c0af7df353109be9a3e9ad72a6cde272c`**；后端 JAR **68,139,398 B / `558b6a1acc7c2f54d18c62483a3ba5cf5001bda3b11f51bdd0d1eff3aca9a98d`**；认证助手 **12,551,202 B / `f363e116d8c4be194a5954238044c7412668e961c069e757af1c5e14b2a3ccf6`**。认证助手专项 2 tests 通过，前端构建通过；后端业务未改。两台独立 Win10 Pro VM 升级后以真实私有 LAN 验证 mTLS、邀请、目录、店铺/商品传输、接收下载与原文件哈希、真实 UI，证据见 [VERIFICATION.md](VERIFICATION.md) 顶部。实际虚拟化 QEMU/WHPX；安装包未签名。以下 v0.25.3 及更早为历史基线。

> **v0.25.3 当前交付（2027-01-01，已发布 GitHub Releases）**：新增 JWT 即时失效（Flyway V11 `sys_user.token_version`）和上传内容安全校验，其余内置 JRE 21、Node、MySQL 8.4.11、VC++ x64 运行库、免 Docker/WSL/Redis/管理员的设计沿用 v0.25.2。最终源码后端 **101 tests / 0 失败 / BUILD SUCCESS**、迁移工具8项单测通过、V11真实MySQL e2e PASS。最终包 `dist\installer\ProductWarehouse-Setup-0.25.3.exe` **132,915,519 B / SHA-256 `9135398bc4637bc32431ca8d6b41c4c2f3cde15285d17f79f1cb8a674e4512f1`**；后端 JAR **68,139,400 B / SHA-256 `a3c7da34f3df692cdd2c9c9c4295513a11d2b90da578e23b0c7a19a0edb2a881`**；迁移工具 jar/SHA 同步在 `migration-tool\dist`。验收是在真实 v0.25.2 测试 VM（Win10 Pro 22H2 x64/QEMU11.2+WHPX/2 vCPU・4 GiB）以普通非管理员交互 Limited 覆盖安装：exit 0 **23.29 s**，约20 s `READY v0.25.3`，V11成功、22表与旧业务数据保留，真实 API/安全用例/Edge截图通过；不是全新首装重复验收，详见 [VERIFICATION.md](VERIFICATION.md) 顶部与 `logs\verification\v0253-vm-*`。**下文 v0.25.2 的干净 VM 首装/首启证据仍有效但版本已历史；v0.25.0、v0.24.x及更早 Docker/WSL 参数/正文仅是历史，不适用于当前默认运行。**

> **v0.25.2 上一版历史交付：补齐随包 VC++ 运行库，纯净 Win10 首次安装验收通过（2026-12-31，已发布 GitHub Releases）**。原生 MySQL 版本仍内置 Java 21、Node.js、官方 MySQL 8.4.11，不需 Docker/WSL/Redis、全局 VC++ 或管理员权限；首次启动自动初始化 `data\mysql`、随机凭据、空闲端口并同步配置。与 v0.25.0 相比：真实干净 Win10 首启曾因随包 `mysqld.exe` 缺 MSVC 运行库报 `0xC0000135`；最终 `prepare-mysql-runtime.ps1` 把 Microsoft VC++ x64 14.50.35719.0 的三个原版 DLL（msvcp140/vcruntime140/vcruntime140_1）放入随包 `runtime\mysql\bin`，由 `build-installer.ps1` 校验并打入安装器；登录页数据库技术栈按配置显示 `MySQL 8.4`，版本统一 0.25.2，补全 README/第三方声明。**最终包 `dist\installer\ProductWarehouse-Setup-0.25.2.exe` 132,899,348 B / SHA-256 `9ecdc144f569fc887ae5f90de8259972c4baea71d03629387669ea3543be814e`；JAR 68,138,070 B / `8a9be90ad66ad8bef22b1f066fb042e56728c7406357fab2b3fabe2d5cc4b76d`**。
>
> **最终包真机验收**：在全新 Win10 Pro22H2 x64、QEMU11.2/WHPX、2 vCPU/4 GiB VM、普通非管理员 `pwtest` 上从零安装，真实 NSIS `/S` exit0 **19.05 s**；全空数据第一次启动自动建库迁移，到 `READY v0.25.2` **约32.9 s**（内置MySQL33306、后端5200、前端7044），health UP、info0.25.2、前端200、Flyway V1–V10/22表/真实API/UI通过。客户机实际安装的 JAR、README、第三方声明与最终源一致，独立VC++产品0。用户指定VMware安装器需UAC未获批，实际虚拟化用QEMU/WHPX，不冒充VMware；安装包未签名、未做多机LAN/真实外网发布。原始失败和最终证据见 [VERIFICATION.md](VERIFICATION.md) 顶部与 `logs\verification\v0252-*`。**以下 v0.25.0、v0.24.x及更早 Docker/WSL 参数/正文仅为历史基线，不再适用于当前默认运行。**

> **v0.25.0 历史交付（已被 v0.25.2 取代）**：原生 MySQL、无需 Docker/WSL/Redis/管理员。历史包 `dist\installer\ProductWarehouse-Setup-0.25.0.exe` 132,767,691 B / `689764bbd534f20d07942fb3b06acdf95a69173cb392bd36dbfd9f594798a546`；JAR 68,138,071 B / `cfa80c98afa0182461efa6fa0a4ca14e2eeb30ac80f7c0e48a166a1003150a7`。当时只在本机 `E:\ProductWarehouse` 覆盖 exit0（20.59s）、READY/health/info/前端200/管理员登录；未干净机实测，随后在新建VM发现缺VC++ DLL并修复。升级仍只备份旧 `.env`，不自动删除旧 PostgreSQL 数据、不自动迁业务行；保留旧资料按 `migration-tool` 迁移。

> **v0.24.1 覆盖升级热修（2026-12-31，当前交付；已发布 GitHub Releases）**：修复管理员权限旧服务仍在运行时，旧逻辑把 taskkill 拒绝访问当成已停止、NSIS 继续覆盖导致新旧两个 JAR 共存且启动退出。新增 `installer/runtime/stop-installed.ps1`，覆盖前真实检查进程与端口、必要时 UAC 提权停止；无法确认即停止升级并保留旧文件；`one-click-start.ps1` 的 Stop 同样确认退出，避免升级中止后丢失旧 PID 状态。最终包 `dist\installer\ProductWarehouse-Setup-0.24.1.exe` **118,820,876 B / SHA-256 `a9c0f7945b3e30ffeaa8c32ce0badee8ffa3f50a66099d8e33972fdcad48a55e`**；后端 JAR **69,293,838 B / SHA-256 `cb7b62b4fe0cd36c6be70401478a3aa74fc1caaa7afe23db0027fcb2505ccf69`**。最终包本机短路径 `/S /D=E:\ProductWarehouse` 覆盖普通运行中的 v0.24.1 exit0（26.55s），随后 `READY v0.24.1`、UP/版本/前端均验证；旧版管理员进程场景真实经历了拒绝访问→UAC→停止。证据见 [VERIFICATION.md](VERIFICATION.md) 顶部。下面 v0.24.0 参数/正文是历史基线，版本号与当前包哈希以本段和 VERIFICATION 为准。

> **v0.24.0 首次安装自动准备修复与 Docker Desktop CLI（2026-12-31，历史记录；已发布 GitHub Releases）**：针对目标 Windows 机器此前提示“程序文件已安装，但运行环境准备未完成（退出码1）”，安装准备脚本在启用功能/WSL 安装后需要重启时保留进度并返回 `3010`，向导明确提示；重启后再次双击桌面「产品仓库」或重跑安装向导可从未完成步骤续接，不再误报失败。取消 UAC 仍返回 `5`，真实失败仍返回 `1` 并写日志。安装或发现 Docker Desktop 后自动定位 `docker.exe` 与 CLI 插件（当前用户/所有用户/自定义目录；尊重已有 `DOCKER_CLI_PATH` / `DOCKER_CLI_PLUGINS_EXTRA_DIRS`），接入当前用户 `PATH` 与当前进程；Desktop 已装但 CLI 缺失时可确认许可后自动修复，已有健康兼容引擎直接复用不覆盖。逻辑位于 `scripts\runtime-config.ps1`、`installer/runtime/setup-runtime.ps1` 与两份 `one-click-start.ps1`，两份一键脚本保持 UTF-8 BOM。新包 `dist\installer\ProductWarehouse-Setup-0.24.0.exe` **118,812,645 B / SHA-256 `ee3bd83cc17a7880cb29397e321b6f83aa28ecd6d02701ec4cd7150d6018c8ec`**。本机已就绪宿主实测标准 NSIS `/S` 覆盖 v0.23.0 exit0（20.5s），安装阶段真实运行新准备脚本并返回就绪；`.env` 哈希和 PG/Redis 专属卷保留；从安装根启动 `READY v0.24.0`，health=UP、info=0.24.0、前端200。**用户目标全新机上的 UAC/DISM/WSL 下载、Docker Desktop 下载安装及真实重启续接未实机复验**，已由 65+27+13 项脚本测试、后端92 tests及包内容核对覆盖；目标机失败请提供安装根 `logs\setup-runtime.log` 并先执行 `scripts\setup-runtime.ps1 -CheckOnly`。详见 [VERIFICATION.md](VERIFICATION.md) 顶部。

> **v0.22.0 首次安装运行环境准备（2026-12-31，历史记录）**：安装程序在安装文件后自动执行随包 `scripts\setup-runtime.ps1 -EnsureReady -AcceptDockerLicense`，准备虚拟机相关 Windows 功能、WSL 2 与 Docker Desktop；已有健康 Docker+Compose 直接复用，不覆盖已有自定义 daemon。NSIS 通过 `HostRuntimeReady`、`HostRuntimePendingRestart`、`HostRuntimePreparedVersion` 传递状态，图形启动器每次前置检查并可在重启后续接；`/SKIPRUNTIME` 仅测试逃生。v0.24.0 已修复该流程的待重启误报与 CLI 环境配置，以最上方段落为准。
> **v0.23.0 数据库自动配置与端口自动选择（2026-12-31，历史记录）**：源码版与安装版启动器共用 `scripts\runtime-config.ps1`；首次缺失 `.env` 时随机生成 PostgreSQL/DB、Redis、JWT、微信凭据密钥，已有配置和密钥不轮换。启动时自动检测端口占用/无效/角色重复/自有容器端口；本项目 PG/Redis 容器可复用，不重建数据卷；同步本机 `DB_URL`、`APP_CORS_ALLOWED_ORIGINS`、`VITE_PROXY_TARGET`，日志写明实际端口。v0.24.0 继续保留。


本文说明产品仓库管理系统的 Windows 安装版如何构建、安装、升级、排障与卸载。当前本地交付包为 **v0.24.0**（首次安装自动准备修复、Docker Desktop CLI 自动配置；保留 v0.23.0 数据库随机配置与端口自动选择、v0.22.0 环境准备与 v0.21.1 启动器修复；业务基线 v0.21.0）。本机 `E:\ProductWarehouse` 已由官方 v0.24.0 安装包标准 NSIS `/S` 从 v0.23.0 覆盖，退出码0；安装阶段运行新准备脚本返回就绪，启动日志 `READY v0.24.0`，自带 JRE/Node，健康 UP、info 0.24.0、前端200，`.env`、数据库卷、日志保留。全新机 UAC/DISM/WSL/Docker 安装与真实重启未在本机实机复验；§6 整轮交互记录仍属于 v0.17.0。口径以 [README](../README.md)、[USER_GUIDE](USER_GUIDE.md)、[PRODUCT_SUMMARY](PRODUCT_SUMMARY.md) 和 [VERIFICATION](VERIFICATION.md) 顶部为准。

## 1. 交付物

| 项目 | 值 |
| --- | --- |
| 安装包 | `dist/installer/ProductWarehouse-Setup-0.24.0.exe` |
| 大小 | **118,812,645 字节（约 113.3 MiB）** |
| SHA-256 | `ee3bd83cc17a7880cb29397e321b6f83aa28ecd6d02701ec4cd7150d6018c8ec` |
| 清单/校验文件 | `dist/installer/ProductWarehouse-Setup-manifest.json`（version 0.24.0）、`dist/installer/ProductWarehouse-Setup-0.24.0.exe.sha256` |
| 平台 | Windows 10/11 x64，当前用户安装，不要求管理员权限 |
| 内置运行时 | 后端 jar、Web 前端 dist、jlink Java 21 JRE、Node.js 运行时、启动/卸载脚本、微信快手小程序窗口 UIA 助手（`app\tools\wechat-kuaishou-reader\`） |
| 旁置交付（同目录，不打进 NSIS） | `产品仓库管理系统使用说明.md`（= docs/USER_GUIDE.md）、`mdview-setup-2.0.45.exe`（官网社区版安装包，2,031,400 B，实际 SHA-256 bc785a…53433，官网公示哈希不一致；见 `mdview-installer-source.json`）、对应 `.sha256`；mdview 未签名且未被本任务运行/安装 |

安装包不是代码签名发行版；从网络下载后可能触发 Windows SmartScreen 提示，请核对上面的 SHA-256。应用本身的第三方凭据与在线平台验收边界不受安装包影响。

### 前置条件

- 首选 Windows 10/11 x64、固件虚拟化已开启，并允许一次管理员 UAC。正常运行需 **Docker Desktop**（或带有 Compose v2 的兼容 Docker daemon）及 WSL 2；缺失时安装向导/续接流程会自动准备（需网络、可重启），也可以手工预装。`docker ps` 应可正常执行。
- 首次启动需 Docker 能拉取 `postgres:16-alpine` 与 `redis:7-alpine`；拉取需要网络，之后可离线使用镜像。
- 目标机**无需**另装 Java、Node.js、Maven 或 pnpm。安装包不包含也不读取开发目录 `.env`，不打包测试库或测试 Goods。

## 2. 安装、启动与停止

1. 运行 `ProductWarehouse-Setup-0.24.0.exe`（旧版安装包仍在同目录作归档），按向导安装。默认目录 `%LOCALAPPDATA%\Programs\ProductWarehouse`，可用安装向导改到其他目录；静默安装示例见 §5。若遇到“无法打开要写入的文件…ProductWarehouse.exe”或 TEMP 写入提示，先核对哈希、退出占用程序并让 TEMP/目标目录可由当前用户写入；本机排障见 §5.4。**首次安装续接与 Docker Desktop CLI 自动配置见文首 v0.24.0 段。**
2. 从桌面快捷方式或开始菜单启动「产品仓库」。启动器会初始化本安装专属 `.env`（随机数据库/Redis 密码、JWT 密钥、凭据加密密钥）、启动私有 PostgreSQL/Redis、后端与前端反向代理网关。
3. 默认访问 <http://127.0.0.1:5173/>；实际端口以安装目录 `.env` 和 `logs\launcher.log` 为准。端口及配置可在首次启动前编辑 `.env`。
4. 开始菜单「停止服务」只停止 Java/Node，保留数据库和 Redis 容器供下次快速启动。
5. 全新库只保留管理员用户名 `admin`、初始密码 `123456`（登录页无快捷登录/预填；管理员为受保护账号，页面不提供管理员自助改密，请仅在可信本机/内网使用）。

详细的中文使用说明随包提供为 `README-INSTALL.txt`（源码在 [installer/README-INSTALL.txt](../installer/README-INSTALL.txt)）。

## 3. 数据位置、升级与覆盖安装

安装目录下：

- `.env`：首次启动生成的本安装配置与随机密钥；
- `data\uploads\`：本地上传或生成的素材；
- `data\Goods\`：从官方商品页/搜索结果下载的独立素材目录；
- `data\run\`：运行 PID 记录；
- `logs\`：`launcher.log`、`backend.out.log`、`backend.err.log`、`frontend.out.log`、`frontend.err.log`、`infra.log`；
- 专属 Docker 卷：由 `APP_COMPOSE_PROJECT_NAME` 决定的 PostgreSQL/Redis 数据卷（默认 `product-warehouse-installed`）。不要与其他安装或用开发用 `ms-*`/`pw-*` 容器替换。

升级时直接运行新版安装包并选择同一目录。安装程序检测到旧脚本后先调用旧安装的 `-Stop`，再替换程序、前端、运行时与脚本；**不覆盖** `.env`、`data`、`logs` 及数据库卷。升级前仍建议备份数据；不要手改 `.env` 随机密钥，否则已有微信凭据无法解密。若标准向导在目标机环境失败，不要反复重试或手工删数据目录；本机 v0.21.1 的实际恢复见 §5.4（只在备份后按同次构建产物更新程序文件，保留用户数据，并核对启动日志）。

安装副本的脚本、运行时与 jar 仅位于安装目录；源码目录的 `backend/target`、`.env` 和 `Goods` 不会被打包或带入。

## 4. 架构与实现位置

| 文件 | 职责 |
| --- | --- |
| `installer/ProductWarehouse.nsi` | NSIS 安装/覆盖/卸载脚本（源码须 UTF-8 BOM）；写入开始菜单/桌面快捷方式与 HKCU 卸载登记；旧服务停止；保留/清除业务数据分支 |
| `installer/runtime/one-click-start.ps1` | 安装版生命周期脚本：环境初始化、Docker Compose、bundled JRE/Node 进程、就绪探测、状态/停止/清理 |
| `installer/runtime/frontend-server.mjs` | 使用内置 Node 提供 dist 静态文件并把 `/api` 转发到本机后端 |
| `installer/runtime/docker-compose.runtime.yml` | 只启动本安装专属 postgres/redis，数据挂载到 Docker 命名卷 |
| `installer/README-INSTALL.txt`、`installer/THIRD-PARTY-NOTICES.txt` | 随包使用说明与第三方声明 |
| `installer/assets/product-warehouse.ico` | 应用图标 |
| `scripts/build-installer.ps1` | 打包脚本：准备 jlink JRE（`zip-6`）、复制 Node/前端/jar/脚本、C# 编译带图标的 `ProductWarehouse.exe`、调用 NSIS 生成安装包与 manifest/校验 |

重新构建（已存在编译好的 jar、前端 dist、runtime 图标等时）：

```powershell
cd 'E:\DSH WorkState\Management Syetem'
powershell.exe -NoLogo -NoProfile -ExecutionPolicy Bypass -File .\scripts\build-installer.ps1 -KeepStage
```

输出到 `dist\installer`。当前构建日志 `logs\verification\installer-v019-build.log`（v0.18.0 / v0.17.1 / v0.17.0 日志为 `installer-v018-build.log` / `installer-v0171-build.log` / `installer-build-v017.log`）。需要重建后端/前端时先按主 README 完成测试与生产构建并停止占用旧 jar 的开发服务；`-RebuildApp` 会调用应用构建，耗时更长。构建脚本同时把 `tools\wechat-kuaishou-reader\read-kuaishou-window.ps1` 放到 `stage\app\tools\wechat-kuaishou-reader\`，并断言存在。**v0.19.0 媒体抓取（只读本机微信 WebView 缓存、下载主图/详情图/视频到 Goods）在后端 jar 中实现，不新增安装阶段动作。**

### 运行时两个实测修复

1. **Compose 文件定位**：运行时先用 `Push-Location server` + 相对 `--env-file ../.env -f docker-compose.runtime.yml`，兼容 Docker Desktop 和本机转发到 WSL 的 `docker.cmd`（后者不能可靠解释 Windows 绝对路径或透传 Windows 环境变量）。卸载清理同样走该 helper。
2. **Windows PowerShell 5.1 就绪探测解码**：`Invoke-WebRequest -UseBasicParsing` 对 `application/vnd.spring-boot.actuator.v3+json` 返回的是 `byte[]`，旧实现直接 `[string]$response.Content` 会得到以空格分隔的字节数字，健康/版本检查永不匹配。现在先判断 `-is [byte[]]` 再以 UTF-8 解码，随后才做 `"status":"UP"`、`VERSION` 对应版本（v0.17.0 时为 `"version":"0.17.0"`，当前为 `0.19.0`）和前端 `<title>` 检查。修复后内置运行时启动约 12 秒即 ready，API/前端均正常。
3. **JVM 内存**：启动参数固定堆上限 `-Xmx768m`（含 `-Xms128m`、UTF-8 文件/输出编码），避免在 Docker/WSL 并存的小内存主机上 JRE 保留过大的虚拟提交导致原生 `mmap` 失败。此为桌面单用户安装版边界，正式多用户高并发部署请用外部服务配置并调优。

## 5. 静默命令与卸载

在 PowerShell 中，静默安装的 `/D=` 必须放最后且是原始路径（工具层若传数组可能被错误分词）：

```powershell
$setup = 'E:\DSH WorkState\Management Syetem\dist\installer\ProductWarehouse-Setup-0.19.0.exe'
$target = "$env:LOCALAPPDATA\Programs\ProductWarehouse"
Start-Process -FilePath $setup -ArgumentList "/S /D=$target" -Wait -PassThru
```

安装目录中的运行时脚本：

```powershell
powershell -NoLogo -NoProfile -ExecutionPolicy Bypass -File .\scripts\one-click-start.ps1 -NoBrowser -NoPause   # 启动（供自动化；默认双击带界面）
powershell -NoLogo -NoProfile -ExecutionPolicy Bypass -File .\scripts\one-click-start.ps1 -Status -NoPause
powershell -NoLogo -NoProfile -ExecutionPolicy Bypass -File .\scripts\one-click-start.ps1 -Stop -NoPause
```

卸载从开始菜单或「设置 → 应用」运行 `uninstall.exe`，可保留数据或彻底删除。静默卸载：

```powershell
# 保留 .env、data、logs 和数据库卷；移除程序文件、快捷方式、注册表项及本安装的容器
Start-Process -FilePath "$target\uninstall.exe" -ArgumentList '/S' -Wait -PassThru
# 彻底删除：额外删除业务文件、专属数据库/Redis 卷（不可恢复）
Start-Process -FilePath "$target\uninstall.exe" -ArgumentList '/S','/PURGEDATA=1' -Wait -PassThru
```

卸载只操作当前安装目录、其 Compose 项目和 `ProductWarehouse` 应用注册项；不删除其他安装、开发用 `ms-*`/`pw-*` 容器或源码目录。保留模式故意留下 `.env`、`data`、`logs` 与数据卷供重装恢复。

### 5.1 v0.19.0 构建与交付核对（2026-12-26，历史）

v0.19.0 在窗口文本读取插件的后端新增真实媒体抓取：只读本机微信 WebView 缓存定位主图/详情图/视频原始地址并经 Goods 管道下载原文件；helper 同步更新为只提取页面数字商品/店铺 ID。`scripts/build-installer.ps1` 仍把更新后的 helper 复制到 `app\tools\wechat-kuaishou-reader\read-kuaishou-window.ps1`（断言存在）；缓存扫描/下载位于后端 jar，无需新增安装动作或 `.env` 变量（可选 `APP_WECHAT_CAPTURE_WEBVIEW_CACHE_ROOT` 默认自动探测）。重新打包 exit 0，日志 `logs\verification\installer-v019-build.log`，NSIS 参数 `VERSION=0.19.0`、`VI_VERSION=0.19.0.0`。首次打包尝试在本机虚拟内存不足时 jlink 报 `Native memory allocation (mmap) failed`，停止服务/释放内存后重试成功；最终产物完整。

| 检查 | 实际结果 |
| --- | --- |
| 最终 NSIS 构建 | 成功；安装包 118,791,041 B（约 113.3 MiB），SHA-256 `6ee71e15209bd42dfcd724984ef6e2159b4c19f5409db3778658ccdb943afda0`；EXE FileVersion/ProductVersion=0.19.0，ProductName=产品仓库管理系统 |
| 清单/校验文件 | `ProductWarehouse-Setup-manifest.json`：version=0.19.0，bytes=118791041，sha256 同上，stagedPayloadBytes=226,395,433，builtAtUtc=2026-12-26T11:09:14.0847238Z；同目录 `.sha256` 一致；`Get-FileHash` 复核一致 |
| 打包输入 | `backend/target/product-warehouse-backend-0.19.0.jar`（69,282,922 B，19:01:39）与最终前端 `frontend/dist/`（v0.19.0 构建，1759 modules / 7.41 s）；launcher/运行时/脚本按脚本重建；更新后的 helper 断言存在后复制到 `app\tools\wechat-kuaishou-reader\` |
| 未重复验收 | **未重新执行**静默安装、同目录覆盖、bundled Java/Node 启动、`-Status/-Stop`、保留数据卸载、重装恢复、`/PURGEDATA=1` 清理；**安装版内实际调用 UIA 助手、扫描微信 WebView 缓存或下载 CDN 媒体也未实机验收**（这些在开发版/默认运行实例实测通过）；这些安装结论仍属于 v0.17.0（§6）。安装版需 Docker 引擎与 Compose v2 的前置条件未变；媒体下载还需可访问快手 CDN |

历史构建记录：[v0.19.0](VERIFICATION_v0.19.0.md) 118,791,041 B / SHA-256 `6ee71e15…3afda0`；[v0.18.0](VERIFICATION_v0.18.0.md) 118,773,042 B / SHA-256 `9445bfb5…ea10ca`；[v0.17.1](VERIFICATION_v0.17.1.md) 118,758,750 B / SHA-256 `4286a246…40246`。

### 5.2 v0.20.0 构建与交付核对（2026-12-26，历史）

v0.20.0 新增下发商品复制本地修改（`POST /api/products/{id}/copy-local`）与商品列表摘要投影/SKU 聚合优化；没有新增数据库迁移或安装动作。`scripts/build-installer.ps1` 在停服务、`JAVA_TOOL_OPTIONS=-Xmx256m -XX:ReservedCodeCacheSize=64m` 下单独运行 exit 0：日志 `logs/verification/installer-v020-build.log`，NSIS 参数 `VERSION=0.20.0`、`VI_VERSION=0.20.0.0`。

| 检查 | 实际结果 |
| --- | --- |
| 最终 NSIS 构建 | 成功；`dist/installer/ProductWarehouse-Setup-0.20.0.exe` **118,792,538 B**（约 113.3 MiB），SHA-256 `f0aca4a7ce2c728a6fc5d5d842e7cac0e1c881304a19263947da1b2c9c751b21`；EXE FileVersion/ProductVersion=0.20.0，ProductName=产品仓库管理系统 |
| 清单/校验文件 | `ProductWarehouse-Setup-manifest.json`：version=0.20.0、bytes=118792538、sha256 同上、stagedPayloadBytes=226,402,996、builtAtUtc=2026-12-26T11:55:19.4150905Z；`.sha256` 与 `Get-FileHash` 一致 |
| 打包输入 | `backend/target/product-warehouse-backend-0.20.0.jar`（69,288,612 B，2026-12-26 19:46:40，SHA-256 `068b90334926b4492075b23607c4001aa2a301a56f3ca22f2be2e7a74dc02fb1`）与最终前端 `frontend/dist/`（v0.20.0 构建，1759 modules / 7.49 s）；launcher/运行时/脚本重建；微信窗口读取助手断言存在后复制到 `app\tools\wechat-kuaishou-reader\` |
| 未重复验收 | **未重新执行**静默安装、同目录覆盖、bundled Java/Node 启动、`-Status/-Stop`、保留数据卸载、重装恢复、`/PURGEDATA=1` 清理；**安装版内复制本地流程/列表优化未实机验收**（已在开发实例、隔离测试库 E2E 通过）。安装验收结论仍属于 v0.17.0（§6）；需 Docker + Compose v2 前置条件未变 |

### 5.3 v0.21.0 构建与交付核对（2026-12-27）

v0.21.0 变更：单管理员 admin/123456、去登录页快捷登录/预填、旧默认库一次性归并旧五演示账号到 admin、用户管理新增修改（姓名/可选密码重置）与删除（下级/商品/店铺/任务依赖 409 保护）、新增使用说明及 mdview 旁置交付。`scripts/build-installer.ps1` 未改主体；在停服务、`JAVA_TOOL_OPTIONS=-Xmx256m -XX:ReservedCodeCacheSize=64m` 下单独运行 exit 0：`logs/verification/installer-v021-build.log`，NSIS `VERSION=0.21.0`、`VI_VERSION=0.21.0.0`。

| 检查 | 实际结果 |
| --- | --- |
| 最终 NSIS 构建 | 成功；`dist/installer/ProductWarehouse-Setup-0.21.0.exe` **118,794,680 B**（约 113.3 MiB），SHA-256 `8277f8df13b73f854230d8c338c314af4a56a353d7956c138c25ff279db2d3c7`；EXE FileVersion/ProductVersion=0.21.0、ProductName=产品仓库管理系统；`.sha256`、Get-FileHash、manifest 一致 |
| 清单/校验文件 | `ProductWarehouse-Setup-manifest.json`：version=0.21.0、bytes=118794680、sha256 同上、stagedPayloadBytes=226,412,884、builtAtUtc=2026-12-27T03:54:45.8861419Z |
| 打包输入 | `backend/target/product-warehouse-backend-0.21.0.jar`（69,293,837 B，2026-12-27 11:41:33，SHA-256 `4f49195092fb39638ca24a304f2d48632e6734cc03e093faf2a1ac4487bc6727`）与最终前端 `frontend/dist/`（v0.21.0 构建，1759 modules / 8.65 s，`frontend-v021-build.log`）；launcher/运行时/脚本重建，窗口读取助手仍断言存在并复制 |
| 同目录旁置文件 | `mdview-setup-2.0.45.exe` 2,031,400 B / SHA-256 `bc785a295c01640c4286a9c11cc11a54629e7d982bbac880459493b1d1533433` / ProductVersion 2.0.45 / NotSigned；官方下载页公示值（d797…0b0c7）与实际字节不一致（页面校验标题还写 v2.0.36），已在 `mdview-installer-source.json` 记录；Defender 扫描无威胁；**未运行/安装**，原有 mdview 1.0.195 未升级。`产品仓库管理系统使用说明.md` 与 `docs/USER_GUIDE.md`、根 `使用说明.md` SHA 相同；不进 NSIS |
| 未重复验收 | **未执行**静默安装、覆盖、bundled Java/Node 启动、`-Status/-Stop`、卸载、重装、`/PURGEDATA=1`；**安装版内账号归并/admin 登录/用户修改删除/使用说明/mdview 均未实机验收**（已在开发版：升级库备份→v0.21 启动归并→smoke 8/8；浏览器 E2E 9/9；全新空库只种 admin；新建用户跨重启保留）。安装验收结论仍属于 v0.17.0 §6 |

### 5.4 v0.21.1 桌面启动热修、实际更新与边界（2026-12-30，当前）

- **根因/修复**：v0.21.0 `/target:winexe` 图形启动器在无控制台入口给 `Console.Title` 赋值抛 `IOException`。v0.21.1 只将标题设置包入 `IOException` / `PlatformNotSupportedException` 保护，不阻断启动；业务 API/数据库/业务测试未改。
- **构建核对**：后端 `mvn -B test` **92 tests/26 类通过**、JAR 69,293,839B（SHA-256 `fdc15daebb36c04801a800b1f0a58b6d7feb1712b228b864488264e410691cee`）；前端 1759 modules 构建通过。`dist/installer/ProductWarehouse-Setup-0.21.1.exe` **118,802,578B**，SHA-256 `185b370693da272acde79ebaf143138b7d18956622c3e10d389c41a94cb621bb`，manifest version0.21.1/bytes一致、PE ProductVersion/FileVersion0.21.1；`logs/verification/installer-v0211-build.log` exit0。旁置 `产品仓库管理系统使用说明.md` 已与当前指南同步；mdview 与旧归档未变。
- **排障与成功路径**：早先从较深原路径运行交互向导曾遇到“Error writing temporary file”或无法写入目标 `ProductWarehouse.exe`，随后同次构建产物手工覆盖原目录先恢复了桌面启动（备份 `E:\DSH WorkState\v0211-overlay-backup`）。2026-12-30 进一步把原始安装包复制到短 ASCII 本地路径 `E:\PWSetup-v0211-test.exe`，在旧 v0.21.0 后端/前端已停止时运行 `Start-Process E:\PWSetup-v0211-test.exe -ArgumentList '/S' -PassThru`，**标准 NSIS 安装器 exit 0**。这真实执行了安装器的停止旧服务/替换程序/写入卸载项/生成快捷方式逻辑；官方安装根启动器为 25,600B、SHA-256 `772cff26294cb5ef3966cdb5dd892b73677d2f2b0e8dfd53c9be8b17be71f187`，JAR 与哈希见上；HKCU Version 与卸载 DisplayVersion 均 0.21.1，桌面「产品仓库」和开始菜单快捷方式指向安装根，停止快捷方式参数 `-Stop`。测试复制件已删除。
- **保留与启动证据**：安装日志 20:46:53/54 先停旧前端/后端，数据库/Redis 容器未停；安装后 `.env`（1,569B，SHA-256 `b070ec35c0642095cf72e10eb2a8f1d04057966ab34fd287050fd7aff461a2d8`）、PostgreSQL 卷 `product-warehouse-installed_pgdata` 与原日志保留；数据库可查询、Flyway 最大成功版本9。20:47:34 从已停止状态运行桌面快捷方式，安装根 `logs/launcher.log`：`2026-12-30 20:47:46 [INFO] READY v0.21.1: http://127.0.0.1:5173/ (backend 16528, frontend 14968)`。Java/Node 实际路径为安装根 `runtime\jre\bin\java.exe`、`runtime\node\node.exe`；前端200标题产品仓库，`/actuator/info` 0.21.1，`/actuator/health` 200 UP；Chrome 显示工作概览/admin/v0.21.1。结构化证据 `logs/verification/v0211-nsis-install-evidence.json`、截图 `logs/verification/v0211-nsis-installed-dashboard.webp`；早期手工阶段证据 `v0211-installed-runtime-evidence.json` 与 `docs/screenshots/v0.21.1-installed-desktop-login.png` 仍保留。
- **未完成/不要夸大**：本次确认的是**短本地路径上标准 `/S` 静默覆盖安装 + 无控制台桌面启动**；之前交互向导写入失败未在本轮重测，且未完成保留数据卸载/重装恢复/`/PURGEDATA=1`、干净新机、安装版内账号编辑删除/采集/说明书/mdview 等整轮业务回归。其他设备先核对哈希、直接运行 v0.21.1；若向导仍失败，可把原包复制到简单本地短路径后重试，并用 `logs\launcher.log` 的 `READY v0.21.1`、健康接口和浏览器页面判断成功。详细报告 [VERIFICATION.md](VERIFICATION.md)。

## 6. v0.17.0 真实验收记录（2026-12-25，历史）

环境：Windows，隔离安装目录 `installer\build\acceptance\installed`，验收配置写入该目录 `.env`（仅测试临时随机凭据，不打包）；隔离端口 `FRONTEND_PORT=15180`、`SERVER_PORT=18180`、PostgreSQL `25442`、Redis `26389`，Compose 项目 `pw-installer-v017-accept`，保留 `dev` profile、demo seed 与 mock 开关。验收截图/日志均在 `logs/verification/installer-v017/`。

| 检查 | 实际结果 |
| --- | --- |
| 最终 NSIS 构建 | 成功；安装包 118,748,975 B；SHA-256 `041f5b…de4f2`（完整值见 §1）；清单/校验文件生成 |
| 静默安装与隔离目录 | 首次安装 exit 0；真实默认用户注册表/快捷方式路径；应用与内置运行时只在该目录 |
| 覆盖更新 | 同目录重装 exit 0；`.env` SHA-256 保持不变；`data\uploads\keep.txt`、`data\Goods\keep.txt`、`logs\acceptance-marker.txt` 保留；脚本更新为带探测修复版本 |
| 内置运行时启动 | exit 0，`READY v0.17.0: http://127.0.0.1:15180/`；后端 PID 13732、前端 PID 31880；实际 `java.exe`/`node.exe` 路径均来自安装目录 `runtime\` |
| 运行健康/业务只读 smoke | `/actuator/health` = `UP`；`/actuator/info.app.version` = `0.17.0`；前端 HTTP 200 标题「产品仓库」；经安装版网关 `/api/auth/login` code 0、`/api/products` 与 `/api/shops` code 0，未触发外部写入 |
| 状态与停止 | `-Status` 返回 `RUNNING v0.17.0` exit 0；`-Stop` 停止 Java/Node，15180/18180 无监听，私有数据库容器保留 |
| 停止后重新启动 | 再次启动约 12 秒 `READY`；health UP/version/front200 正常；数据 marker 与 `.env` 哈希保留 |
| 静默卸载（保留数据） | `uninstall.exe /S` exit 0；`ProductWarehouse.exe`、`app`、`frontend`、`runtime`、`server`、`scripts`、`uninstall.exe` 均移除；桌面/开始菜单快捷方式移除；专属容器移除且 15180/18180/25442/26389 无监听；`.env`、三项数据/日志 marker 文件仍在 |
| 保留数据后重装 | exit 0；数据 marker 与 `.env` 恢复可见，安装程序重新写入 |
| 静默彻底卸载 | `uninstall.exe /S /PURGEDATA=1` exit 0；安装目录、快捷方式、程序均移除；专属容器与 `pw-installer-v017-accept` 卷均不存在；其他开发容器不受此卸载命令影响 |
| 环境清理 | 隔离安装目录已彻底卸载删除；测试临时数据库/容器/卷清理；本地验证程序与真实交付安装包区分，未将测试 `.env` 或素材收入安装包 |

补充说明：本机 Docker daemon 由 WSL `UbuntuDev` 承载。验收时发现该发行版无活跃客户端会闲置挂起，表现为包括既有开发容器在内的全部容器一起短暂重启，健康探测超时（并非应用或卸载脚本发出 down）。已用 `wsl.exe -d UbuntuDev -u root -- sleep infinity` 保持会话；`logs/verification/installer-v017/wsl-keepalive.pid` 记录本次验收保活 PID。普通 Windows + Docker Desktop 桌面常驻环境通常由 Docker Desktop 负责保持引擎运行；若精简环境用 WSL 后端且 daemon 被系统挂起，需保持 Docker Desktop/WSL 引擎活跃再启动应用。这个环境问题与上面的 PS5.1 探测 bug 是两件事：前者导致数据库中途不可达，后者导致后端健康时安装版也永远读不到 JSON 文本。

### 复现/验证日志索引

- `logs/verification/installer-v017/installed-start-success.stdout.log`：修复探测后首次内置运行 `READY`。
- `logs/verification/installer-v017/installed-restart-success.stdout.log`：停止后再次启动成功。
- `logs/verification/installer-v017/installed-stop-restart.log`：停止输出。
- `installer/build/acceptance/installed/logs/launcher.log`：隔离安装副本运行日志；卸载后该目录已删除，保留于验收摘要与 stdout 记录。
- `logs/verification/installer-v017/probe-debug.ps1`：用于确认 Windows PowerShell 5.1 返回字节数组的临时诊断脚本（非交付运行时代码）。
- `logs/verification/installer-build-v017.log`：最终安装包构建输出（最新 hash 对应日志尾部）。

## 7. 未覆盖/边界

- **v0.17.1 / v0.18.0 / v0.19.0 / v0.20.0 的历史交付仅完成相应产物/哈希/manifest 核对**，未重复 v0.17.0 的整轮静默安装/覆盖/卸载；v0.21.0 归档为业务功能验收及安装包构建核对。**v0.21.1 当前**完成构建、产物哈希核对、真实标准 NSIS `/S` 静默覆盖、保留 `.env`/数据库卷并从桌面快捷方式无控制台启动的验证（§5.4）；交互向导、卸载/重装未重测，安装版内整轮业务回归以及 UIA/缓存读取微信窗口并下载媒体尚未实机验收。交付前若要在干净机器部署，建议按 §5/§6 的步骤做一次冒烟，并按 [WECHAT_KUAISHOU_WINDOW_PLUGIN.md](WECHAT_KUAISHOU_WINDOW_PLUGIN.md) 在本机 Windows 微信上点一次「读取已打开的快手商品」，核对主图、详情图、视频保存到 Goods。
- 未在第二台干净 Windows 机器或不同系统语言环境重新做人工 GUI 安装向导逐步验收；v0.17.0 验收真实执行的是当前 Windows 主机的静默安装/覆盖/卸载与运行。安装向导文本/UI 未逐步截图，但 NSIS 构建与静默路径覆盖。
- 未做代码签名、企业集中部署或自动更新；覆盖安装由管理员手动运行新版安装包完成。
- 未在真实 Docker Desktop 而非本机 WSL Docker 转发的另一台主机上复测；使用标准 Compose 相对路径与 Docker Desktop 默认能力，但跨机器前仍应按 §6 做一次启动 smoke。
- 安装包不改变平台接入边界：拼多多仍需合法 H5 Cookie；微信/快手真实写入、快手开放平台搜索等仍按主验证报告，不能把安装成功当成真实第三方平台通道验收。
