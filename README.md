# 产品仓库管理系统 · 基础模板

多平台（抖店 / 微信小店 / 快手小店）产品仓库底座：**Spring Boot 3.5 + Java 21 + MySQL 8.4 + Vue 3 + Element Plus**。安装版内置 JRE、Node.js 与官方 MySQL 运行时，不依赖 Docker Desktop、WSL 2、Redis 或管理员权限。

**当前版本 v0.25.5（小程序素材重复抓取独立快照；2027-01-02，已发布 GitHub Releases）**。旧的小程序按角色下载复用普通链接的固定 `Goods/<短标题_来源哈希>/`，重抓会清理并覆盖上次同名素材；现改为每次新建 `Goods/<抓取日期 YYYY-MM-DD>/<商品全称>/`，同日同名自动 ` (2)`、` (3)`…，旧快照保持原样。目录名清理 Windows 非法字符、保留设备名加 `_`，超长标题在 NTFS 255 个 UTF-16 单元上限内安全截断并保留同日后缀；新层级的本地预览 URL 逐段编码并继续只读解析在 Goods 根内，旧单层目录与普通公开链接下载不变。小程序抓取前端超时由 **30s 提至 300s**，成功提示明确本次为新快照，避免窗口扫描20s加多文件下载被误判失败。本次实际运行 `GoodsMediaSnapshotTest` **5 / 5** 与 `GoodsMediaDownloadConcurrencyTest` **4 / 4**，合计 **9 tests / 0 失败**；后端打包、前端类型检查+生产构建成功。最终包 `dist\installer\ProductWarehouse-Setup-0.25.5.exe` **141,463,459 B，SHA-256 `ede1fd9797698232b535a8c028ed513a8748f4b612f8f016b3593322433f3269`**；后端 JAR **68,140,871 B，SHA-256 `e8f301143aa315ee85a12e2400c593a27fc5d39d4f6a3d4517ea2256193ac1ad`**。本版未重跑真实微信窗口重抓、后端全量101例或实机安装烟测，不把历史验证写成新结果。操作说明见 [docs/USER_GUIDE.md](docs/USER_GUIDE.md)，实现/证据与边界见 [docs/VERIFICATION.md](docs/VERIFICATION.md) 顶部。

**上一版本 v0.25.4（局域网协同安装包开箱可用；2027-01-01，已发布 GitHub Releases）**。修复旧安装包漏打 `pw-auth-agent.jar`、随包 JRE 缺 `jdk.httpserver` 导致启用 LAN 时认证助手无法启动的问题：安装器现在同步打包独立认证助手，`one-click-start.ps1` 在 `APP_NETWORK_ENABLED=true` 时生成/校验私有控制令牌，启动并等待认证助手健康，再启动应用；`stop-installed.ps1` 同时停止助手，升级保留已有 `.env`，只补缺失的默认配置。默认仍 `APP_NETWORK_ENABLED=false`，单机免 Docker/WSL/Redis/管理员与 MySQL 8.4.11 架构不变。**真实两套独立 Win10 Pro VM、各自独立数据库**升级到 v0.25.4 后，经私有虚拟 LAN（非本机回环）完成 mTLS 组网、邀请成员、管理员目录同步、店铺/商品下发、接收方确认导入与媒体下载。接收 VM 实际 Edge 页面为 v0.25.4，新增接收商品 `P20270101-E3ADC029`、2 SKU；源/接收 3 个媒体文件逐字节 SHA-256 相同。最终包 `dist\installer\ProductWarehouse-Setup-0.25.4.exe` **141,452,294 B，SHA-256 `6362725c5dc189fb13ff926bc23c5b4c0af7df353109be9a3e9ad72a6cde272c`**；后端 JAR **68,139,398 B / `558b6a1acc7c2f54d18c62483a3ba5cf5001bda3b11f51bdd0d1eff3aca9a98d`**；认证助手 **12,551,202 B / `f363e116d8c4be194a5954238044c7412668e961c069e757af1c5e14b2a3ccf6`**。认证助手专项 **2 tests / 0 失败**、前端生产构建通过；后端业务码沿用 v0.25.3 的 101 tests 通过结果，本版未重跑全部后端测试。完整步骤、证据与边界见 [docs/VERIFICATION.md](docs/VERIFICATION.md) 顶部，接手开发先读 [docs/HANDOFF.md](docs/HANDOFF.md)。

**上一版本 v0.25.3（JWT 即时失效与媒体内容安全校验；2027-01-01，已发布 GitHub Releases）**。本版新增 Flyway V11：`sys_user.token_version` 默认 0，JWT 携带令牌代次；密码修改/重置、管理员停用账号等安全变更递增代次，旧令牌即时返回 401，重新启用不复活已失效令牌。媒体上传不只信扩展名或客户端 Content-Type：伪装成 PNG 的文本文件实测返回 400，真实图片正常上传。MySQL 8.4.11、随包 VC++ 运行库、无需 Docker/WSL/Redis/全局依赖的架构不变。最终源码后端全量 **101 tests / 0 失败**、迁移工具 **8 tests / 0 失败**、V11 真实 MySQL e2e PASS。最终安装包 `dist\installer\ProductWarehouse-Setup-0.25.3.exe` **132,915,519 B，SHA-256 `9135398bc4637bc32431ca8d6b41c4c2f3cde15285d17f79f1cb8a674e4512f1`**；JAR **68,139,400 B，SHA-256 `a3c7da34f3df692cdd2c9c9c4295513a11d2b90da578e23b0c7a19a0edb2a881`**。在已有 20 个商品、15 个用户、3 个店铺、2 个任务的真实 v0.25.2 测试 VM 上，普通非管理员覆盖安装 exit 0 **23.29 s**；V11 成功、旧数据行数不变，约 **20 s** 到 `READY v0.25.3`，管理员登录、旧会话失效、错误密码/权限/禁用账号、伪装图片拒绝均以实际 guest 后端和 Edge 截图验收。详细证据与边界见 [docs/VERIFICATION.md](docs/VERIFICATION.md) 顶部，接手开发先读 [docs/HANDOFF.md](docs/HANDOFF.md)。

上一交付版本 **v0.25.2（原生 MySQL 运行版，纯净 Windows 10 首次安装验收通过；已发布 GitHub Releases）**。保留 v0.25.0 的原生 MySQL 8.4、无需 Docker/WSL/Redis/管理员、首次启动自动生成随机凭据、初始化私有 MySQL 目录、选择空闲端口并同步连接/CORS/前端代理等全部能力；业务仍为商品仓库、平台适配 SPI、逐级开户与数据范围、分发发布、AI 工坊、微信小店同步、微信快手窗口插件、复制本地，以及默认关闭的 V10 受控局域网共享。旧版 Docker/WSL 仅为本文件下方历史；升级不会自动删除旧 PostgreSQL 容器/卷，也不会自动迁走旧业务数据，使用 `migration-tool` 按文档停机迁移。

**v0.25.2 修复与实测（2026-12-31；相关版本已归档至 GitHub Releases）**：全新、无全局 VC++/MySQL 数据的 Windows 10 Pro 22H2 x64（2 vCPU / 4 GiB）首次启动 v0.25.0 时，随包 `mysqld.exe` 因缺 `MSVCP140.dll`、`VCRUNTIME140.dll`、`VCRUNTIME140_1.dll` 报 `0xC0000135`。本版把未修改的 Microsoft VC++ x64 14.50.35719.0 运行库随 MySQL `runtime\mysql\bin` 一并安装，不要求用户另装全局 Redistributable；登录页技术栈标识改为跟随数据库配置（MySQL 时显示 `MySQL 8.4`），并补全安装说明与第三方声明。最终包 `dist\installer\ProductWarehouse-Setup-0.25.2.exe` **132,899,348 B，SHA-256 `9ecdc144f569fc887ae5f90de8259972c4baea71d03629387669ea3543be814e`**；JAR **68,138,070 B，SHA-256 `8a9be90ad66ad8bef22b1f066fb042e56728c7406357fab2b3fabe2d5cc4b76d`**。在新建的干净 Win10 虚拟机里，普通非管理员用户用真实 NSIS 静默安装 **19.05 s / exit0**，首次启动全空数据自动建库迁移并 `READY v0.25.2` **约 32.9 s**；MySQL 8.4.11 的 V1–V10、22 表、真实 API 登录和页面均实测通过。实际虚拟化层为 **QEMU 11.2/WHPX**（VMware 安装器需 UAC，本会话无管理员权限），不冒充 VMware 结果；安装包未签名，详见 [docs/VERIFICATION.md](docs/VERIFICATION.md) 顶部。

**v0.25.0 历史实测**：后端 **101 tests / 0 失败**（真实 MySQL 8.4.11，含 Flyway V1–V10）；前端生产构建成功。历史安装包 `dist/installer/ProductWarehouse-Setup-0.25.0.exe` **132,767,691 B，SHA-256 `689764bbd534f20d07942fb3b06acdf95a69173cb392bd36dbfd9f594798a546`**；JAR **68,138,071 B，SHA-256 `cfa80c98afa0182461efa6fa0a4ca14e2eeb30ac80f7c0e48a166a1003150a7`**。其本机覆盖安装及开发机测试事实见 [docs/VERIFICATION.md](docs/VERIFICATION.md)；当时尚未在干净机验证，后续在全新 VM 发现缺 VC++ DLL，故已被 v0.25.2 替代。详见 [docs/HANDOFF.md](docs/HANDOFF.md) 与 [docs/USER_GUIDE.md](docs/USER_GUIDE.md) 顶部；下方 v0.24.1 等均为历史。

> **真实接口的验收边界（v0.21.0）**：凭据只在服务端环境变量读取，渠道状态可诊断，真实网关调用接口保持实现。微信同步已从请求事务解耦到持久化 outbox worker，失败重试/状态可查询；默认库有已配置的微信店铺，但真实商户写入仍按原有边界。快手关键词仍走开放平台接口，需 `APP_KUAISHOU_*` 三项配置，本轮未提供真实快手凭据。v0.19.0 的窗口读取插件只在后端所在的同一台 Windows 电脑上工作：读取已打开快手小程序的可见文本（UI Automation）与页面地址中的数字商品/店铺 ID（不保留/不回传 shareToken），从本机微信 WebView 缓存定位当前商品媒体地址，并经快手 CDN 下载主图/详情图/视频原文件到 Goods；**不调用快手商品接口、不读取聊天记录或剪贴板、不发送键盘/鼠标输入**。本次用微信「文件传输助手」中的真实快手商品卡片、真实 WMPF 窗口与本地缓存完成实测（主图9/详情11/视频1；字段与媒体均未经快手官方复核，页面价格/销量为动态文案）。缺具体 SKU/条码/库存、品牌/类目/平台规格或公开分享链接，不补造；仅人工保存不自动发布。拼多多关键词和复制链接读取均采用移动网页版 SSR：关键词读 `search_result.html` 的 `window.rawData`，链接读取最终 `goods.html?goods_id=...` 的公开/登录态详情页，均需服务端私密 `APP_PINDUODUO_H5_COOKIE`。快手纯文字分享只在服务端本地解析用户粘贴的文案，不发外网请求。未使用真实拼多多登录会话完成线上链接或搜索采集验收，缺会话/过期/验证页会明确提示，不调用私有 API、不生成风控令牌、不绕过验证码。平台字段、权限与审核以实际账户为准。抖音、未配置或限定平台的发布仍按 MOCK/真实渠道边界工作；拼多多不新增商家发布适配器。
>
> **v0.20.0 复制与性能边界**：`POST /api/products/{id}/copy-local` 要求 `product:write` 且源商品可见、未归档；副本归当前用户、状态 DRAFT、可编辑（MEMBER 仍无 `product:delete`）；不复制下发/发布/上架/同步状态，`wechatInfo` 的 `_` 内部上传缓存不带入、媒体按 URL 引用共用。**复制本身不调微信同步**，但之后显式保存副本仍按现有商品保存流程（可能对默认库已配置的微信店铺入队同步）；真实 UI E2E 在无微信凭据的隔离测试库执行，未向默认库写入测试商品。列表性能对照为单机隔离库 60 个重商品夹具 3 回合（实体加载 1068→18、集合 52→2、中位耗时 70.0→40.5 ms），不是生产并发/吞吐承诺。
>
> **v0.21.0 账号与 API 边界**：初始/升级默认库唯一账号 `admin`，密码 `123456`；旧 5 个演示账号的商品/店铺/任务归属转给 admin 并删除旧账号与下发关系（默认库升级前已备份）；此归并只针对恰好是旧五个演示用户名的集合，之后管理员新建账号不会在重启被误删。登录页默认单机无快捷登录/预填；PW-LAN 网络模式原有的账号目录“只填用户名”列表仍在（不自动登录、不填密码）。人员管理新增编辑/删除（仅单机模式，`user:manage`）：用户名/角色/上级不可改，密码重置可选，删除受下级/商品/店铺/任务依赖保护，管理员/自己受保护。微信小店 AppSecret 由用户从微信小店后台「服务市场→经营工具→自研」获取；系统不签发密钥，真实商户凭据联网未在本轮验收。mdview 从 mdview.cn 官网下载的 2.0.45 安装包已放在 `dist/installer`；其实际 SHA-256 与官网下载页公示值不一致（页面校验标题仍为旧 v2.0.36），见 `mdview-installer-source.json`，未运行/未安装。

> **GitHub 仓库与历史归档**：本仓库首次纳入 Git 时的源码基线是 v0.21.0；原开发目录此前没有 Git 历史，因此更早版本没有源码快照。保留的历史验证资料与 v0.16.0–v0.21.1 构建包见 [docs/GITHUB_RELEASES.md](docs/GITHUB_RELEASES.md)。下文 `dist/…`、`backend/target/…` 等是本地构建/打包路径，不随 Git 跟踪；在 GitHub 下载可执行版本请使用 Releases 中的归档资产（旧版 Release 标签仅归档二进制，不代表旧版源码）。

> **工作区迁移（2026-12-30，最终位置）**：本地工作副本已整体迁至 `E:\DSH WorkState\Management Syetem`，开发、构建与 Docker Compose 现从此目录运行。本文活动路径与命令已更新为该副本；历史发布归档与旧版验证原文保留当时记录。

## v0.24.1 更新：覆盖升级时可靠停止旧服务（2026-12-31）

- **复现与根因**：旧进程以管理员权限运行时，普通权限 `taskkill` 返回拒绝访问；旧停止逻辑却仍把 PID 删除并当作成功，安装向导继续覆盖，留下新旧两个后端 JAR，随后启动因“Expected exactly one backend jar found (2)”退出。另一个体验问题是等待 Docker 阶段缺少明显日志进展，容易被误认为卡死。
- **修复**：新增 `installer/runtime/stop-installed.ps1`，通过真实进程、端口和退出码确认停止，必要时请求 UAC 提权；无法确认停止返回 2，NSIS 在覆盖前中止并保留旧文件，不再制造半升级。两份启动器的 Stop 也确认进程确实结束并支持提权重试；中止升级不丢旧 PID 记录；启动日志在控制台同步显示并输出 Docker 等待心跳。**不会删除 `.env`、数据库、上传素材或卷；无需用户手工清目录**。
- **测试**：后端 92 tests / 0 失败，前端生产构建成功；运行时配置 65、运行时停止 5、启动准备 30、Docker CLI 13 全部通过。最终安装包 `dist/installer/ProductWarehouse-Setup-0.24.1.exe` **118,820,876 B，SHA-256 `a9c0f7945b3e30ffeaa8c32ce0badee8ffa3f50a66099d8e33972fdcad48a55e`**；JAR **69,293,838 B，SHA-256 `cb7b62b4fe0cd36c6be70401478a3aa74fc1caaa7afe23db0027fcb2505ccf69`**。本机真实复现了管理员旧进程的拒绝访问→UAC→停止；最终包覆盖运行中的 v0.24.1 exit0（26.55s），`17:35:28 READY v0.24.1`、health UP、info 0.24.1、前端200、唯一 JAR 与脚本哈希一致。用户目标机未直接复测；若仍异常请保留安装根 `logs\launcher.log`、`logs\setup-runtime.log`、`logs\backend.*.log`。**现已随对应版本归档至 GitHub Releases。**

## v0.24.0 更新：首次安装自动准备与 Docker Desktop CLI 修复（2026-12-31，历史）

- **退出码1问题**：针对 Windows 安装 v0.23.0 后出现“程序文件已安装，但运行环境准备未完成（退出码1）”。修正 WSL 安装/更新后必须重启时的等待、状态传递与续接：脚本保留进度并返回 `3010`（待重启），安装向导明确提示需要重启，不再把它当作失败；重启后打开桌面「产品仓库」或重新运行安装向导即可从当前步骤继续，无需重装。取消管理员授权仍有独立退出码 `5`，真实失败仍为 `1`，日志保留具体阻塞原因。
- **自动完成环境并配置 Docker Desktop CLI**：安装/发现 Docker Desktop 后，从当前用户或所有用户安装、自定义目录、已有 `DOCKER_CLI_PATH`/CLI 插件目录自动定位 `docker.exe` 与插件；写入当前用户 `PATH` 并立即用于当前进程，新开终端可直接执行 `docker` 和 `docker compose`。桌面程序已安装但 CLI 缺失时，在确认许可后自动修复/重装；已有健康 Docker（含兼容的非 Desktop 引擎）直接复用，不覆盖。相关逻辑集中在 `scripts/runtime-config.ps1`、`installer/runtime/setup-runtime.ps1` 与两份 `one-click-start.ps1`。
- **本轮验证**：运行环境准备脚本 27 项通过（新增重启续接、all-users Desktop CLI 发现/修复、CLI 环境写入与失败不改宿主），运行时配置 65 项断言通过，Docker CLI 专项 13 项通过；后端 **92 tests / 0 失败/错误/跳过**，前端生产构建 1759 modules 成功。新安装包在本机已就绪宿主上标准 NSIS `/S` 覆盖 v0.23.0 退出 0，实际运行新 `setup-runtime.ps1` 并返回就绪；保留 `.env` 与专属数据库/Redis；从安装目录启动 `READY v0.24.0`、健康 UP、info 与前端版本正确。**未在用户的全新 Windows 机器上实际执行 UAC/DISM/WSL 安装、Docker Desktop 下载或真实重启续接**，这些分支由脚本测试验证；如目标机仍失败，请提供安装根 `logs\setup-runtime.log` 并先运行 `scripts\setup-runtime.ps1 -CheckOnly`。
- **交付（已归档至 GitHub Releases）**：`dist/installer/ProductWarehouse-Setup-0.24.0.exe` **118,812,645 字节**，SHA-256 `ee3bd83cc17a7880cb29397e321b6f83aa28ecd6d02701ec4cd7150d6018c8ec`；后端 JAR `product-warehouse-backend-0.24.0.jar` **69,293,839 字节**，SHA-256 `e03463d7a74aeb9e2d4dff7325e134fd7b8fd5a8308a61d22f6c65030a787610`。使用说明已同步 [docs/USER_GUIDE.md](docs/USER_GUIDE.md)、根 `使用说明.md` 与 `dist/installer/产品仓库管理系统使用说明.md`；证据见 [docs/VERIFICATION.md](docs/VERIFICATION.md) 顶部。

## v0.23.0 更新：数据库自动配置与端口自动选择（2026-12-31）

- **启动时自动选端口**：源码版（`scripts/one-click-start.ps1`）和安装版（`installer/runtime/one-click-start.ps1`）共用新增的 `scripts/runtime-config.ps1`。每次启动依次检查 PostgreSQL、Redis、后端、前端首选端口；空闲或属于本项目的 Docker 发布端口可继续使用，遇到其他程序占用、配置无效或角色间重复时向后寻找空闲端口，并避免抢占其他角色仍要使用的端口。已有密钥、注释、无关设置和非本机数据库地址保持不变； `.env` 使用 UTF-8 无 BOM 原子改写。停止脚本读取实际保存的端口。
- **数据库连接联动**：选出的 PostgreSQL 端口同步写入本机回环 `DB_URL`；前端端口同步更新 `APP_CORS_ALLOWED_ORIGINS` 的两个回环来源（外部来源保留）；后端端口同步更新 `VITE_PROXY_TARGET`。本项目自己的 PostgreSQL/Redis 容器映射被识别为可复用资源，不重建容器或数据卷。
- **首次数据库配置**：全新源码工作副本缺少 `.env` 时，不再直接沿用公开的开发占位密码，而是基于 `.env.example` 创建并生成独立的 PostgreSQL 密码、Redis 密码、JWT 密钥与微信凭据密钥；`DB_PASSWORD` 与 PostgreSQL 密码保持一致。安装版保留已有的首次随机密钥配置。已有 `.env` 绝不重新生成/轮换密钥。
- **本轮验证**：后端 92 项测试通过，前端生产构建通过，脚本配置测试 65 项断言通过；在本机安装版 v0.22.0 占用 8080/5173 时，源码版 v0.23.0 真机启动自动改用后端 8081、前端 5174，访问版本为 v0.23.0，原安装版 v0.22.0 仍正常；原数据库连接和 Redis 映射不变，四个密钥哈希均未变化。证据与安装包信息见 [docs/VERIFICATION.md](docs/VERIFICATION.md)。

## v0.22.0 更新：首次安装自动准备运行环境（2026-12-31）

- **触发方式**：图形/静默安装完成文件复制后，NSIS 自动运行内置 `scripts\setup-runtime.ps1 -EnsureReady -AcceptDockerLicense`；产品图形启动器每次也先做本地快速检查，如无待处理的环境准备则无操作通过，如上次向导取消/未完成则重新尝试，若需重启则写入待续接状态并在下次启动继续。`/SKIPRUNTIME` 仅作已自行准备环境的测试/管理逃生开关。
- **自动准备内容**：检查固件虚拟化/虚拟化已启用、Windows 可选功能 `Microsoft-Windows-Subsystem-Linux` 与 `VirtualMachinePlatform`、WSL 版本与 Docker/Compose。需要启用的 Windows 功能由管理员授权的子进程用 DISM 启用（`/NoRestart`）；WSL 用 `wsl --install --no-distribution` 或更新；无健康引擎且没有已有自定义 daemon 时，从 Docker 官方下载 Desktop 安装程序，验证有效 Authenticode 签名且签名者含 Docker 后，使用 `install --quiet --accept-license --backend=wsl-2` 静默安装。已有健康的 Docker + Compose v2（包括本机已有自定义引擎）直接复用，不覆盖。启用功能/UAC 取消/重启/失败均向向导与启动器回报并在安装根 `logs\setup-runtime.log` 留痕。
- **新安装包**：`dist/installer/ProductWarehouse-Setup-0.22.0.exe`，**118,816,978 字节**，SHA-256 `dd461d5399c476ff3ee090ce0f2ba905091d0386e594ef37ca62e6425300720b`；manifest 的 version/bytes/sha256 与 `.sha256` 一致，`firstInstallBootstrap=scripts/setup-runtime.ps1`。后端 `product-warehouse-backend-0.22.0.jar` 69,293,838 字节，SHA-256 `fb6fcb84f2be8983b09b5bf3da49ac5f98d3c2ad16845cc3fe21c22a58bf9ab0`；源码版本、Dockerfile、三处前端显示版本统一为 0.22.0，API/数据库结构及业务代码未变。
- **本轮实测**：后端 **92 tests / 26 类，0 失败/错误/跳过，BUILD SUCCESS**；前端生产构建 exit 0；新增 `scripts/test-runtime-setup.ps1` **23/23 PASS**；真实 `-CheckOnly` 与 `-EnsureReady` 在本机（已有 WSL 2、健康 Docker 29.1.3、Compose v2.40.3）exit 0、actions none、约 6–7 秒。原包标准 NSIS `/S` 从短本地路径覆盖 `E:\ProductWarehouse` exit 0，`.env` 哈希不变、数据库服务保留；安装器实际运行新环境准备并把 HKCU `HostRuntimeReady=1 / PendingRestart=0 / PreparedVersion=0.22.0`。从桌面快捷方式启动后日志 `READY v0.22.0`，前端 HTTP 200、健康 UP、`app.version=0.22.0`。证据 `logs/verification/v022-runtime-bootstrap-evidence.json`、`backend-v022-test.log`、`frontend-v022-build.log`、`installer-v022-build.log`、安装根 `logs\setup-runtime.log`。
- **验证边界**：上述真实执行覆盖的是“本机已有健康引擎 → 自动检查 → 直接复用 → 安装后启动”。全新机器上的真实 UAC 提权、DISM 启用可选功能、WSL 下载更新、Docker Desktop 下载/签名校验安装、重启后继续等分支由单元/编排 mock 测试验证（23 项）并编译入安装包，但**未在本次全新 Windows 机器实机走通**；未重跑完整业务 E2E、卸载/重装。Docker Desktop 下载安装需联网并接受其许可协议，硬件虚拟化须固件开启；日志写安装根 `logs\setup-runtime.log`。
- **GitHub 状态（2027-01-02）**：已推送 `main` 及 v0.22.0–v0.25.5 的 9 个版本标签，并发布 9 个 Release；每版归档 Windows 安装器、同名 `.exe.sha256` 与独立后端 JAR。GitHub Latest 为 v0.25.5，历史版本标注保留，详见 [docs/GITHUB_RELEASES.md](docs/GITHUB_RELEASES.md)。

### Windows 自包含安装包（v0.21.1 历史基线）

仓库现提供可双击安装的 Windows x64 安装包。v0.21.1 交付文件是 [`dist/installer/ProductWarehouse-Setup-0.21.1.exe`](dist/installer/ProductWarehouse-Setup-0.21.1.exe)，**118,802,578 字节（约 113.3 MiB）**，SHA-256 `185b370693da272acde79ebaf143138b7d18956622c3e10d389c41a94cb621bb`，同目录附 `.sha256` 与 manifest（2026-12-30 19:54 +08:00 构建并核对一致；manifest `stagedPayloadBytes=226,413,324`）。安装包内置**修复后的图形启动器**、后端 0.21.1 jar、前端 dist、jlink JRE、Node 运行时、图标、启动/卸载脚本，以及微信小程序窗口读取助手（`app\tools\wechat-kuaishou-reader\read-kuaishou-window.ps1`，读取文本/数字 ID；媒体缓存扫描与下载在后端 jar 内）；安装版首次生成的 `.env` 含 `APP_WECHAT_CAPTURE_ENABLED=true`。**v0.21.1 修复 Windows 安装版桌面启动器无控制台时设置 `Console.Title` 抛异常、双击快捷方式无反应**；业务后端、数据库和接口不变。运行时无需目标机另装 Java/Node/Maven/pnpm，仍需本机 Docker Desktop 或兼容 Compose v2 引擎来启动专属 PostgreSQL/Redis；媒体下载还需目标机可访问快手 CDN。**同目录还放置** `mdview-setup-2.0.45.exe`（mdview 社区版安装包，实际哈希与官网公示不一致，见 `mdview-installer-source.json`）与 `产品仓库管理系统使用说明.md`。v0.21.0 及更早安装包仍保留在同目录，作为历史归档。

- 安装：默认当前用户目录，不要求管理员权限；桌面/开始菜单快捷方式，停止服务只停 Java/Node，数据库容器保留。正常情况下直接运行安装包；若从较深路径或向导遇到 TEMP/写入 `ProductWarehouse.exe` 错误，先核对原包哈希，再复制到简单的本地短路径（如 `E:\PWSetup-0.21.1.exe`）从已停止状态重试，详见 USER_GUIDE §6.3 与 INSTALLER §5.4。本机原包副本在短路径上的**标准 NSIS `/S` 静默覆盖已成功**并保留配置与数据库卷。
- 运行时默认访问 <http://127.0.0.1:5173/>，首次生成随机 `.env`，不把源码目录 `.env`、默认库或测试素材打包。
- 升级：同一安装目录运行新版安装包，替换程序与运行时，保留 `.env`、`data\uploads`、`data\Goods`、`logs` 和专属数据卷；v0.21.1 的本地安装目录实测保留了这些数据且仅替换启动器 / 后端 / 前端 / 版本资料。
- 卸载：可保留数据（默认）或 `/PURGEDATA=1` 彻底移除业务文件与专属卷；不删除 `ms-*`/`pw-*` 开发容器。
- **完整交付压缩包**：[`dist/ProductWarehouse-v0.21.1-Bundle.zip`](dist/ProductWarehouse-v0.21.1-Bundle.zip) — **120,848,356 字节**，SHA-256 `d0eee3115e5d1496b47d02de51cba0cacb6b48b4d17b4dc059d0f7cbf13e8ee6`（同目录 `.sha256`）；解压后顶层目录 `ProductWarehouse-v0.21.1-Bundle\`，内含主安装包、使用说明.md、mdview-setup-2.0.45.exe，以及 `SHA256SUMS.txt`、打包说明.txt、`mdview-installer-source.json`、`ProductWarehouse-Setup-manifest.json`。已解压逐文件 SHA-256 校验通过。
- 实现与完整使用/构建说明见 [docs/INSTALLER.md](docs/INSTALLER.md)；用户使用说明见 [docs/USER_GUIDE.md](docs/USER_GUIDE.md)；随包说明在 [installer/README-INSTALL.txt](installer/README-INSTALL.txt)。**验收边界**：v0.17.0 曾完成静默安装、覆盖保留数据、bundled Java/Node 冷启动/重启、API smoke、保留数据卸载、重装恢复和彻底清理；v0.17.1 至 v0.21.0 只重跑安装包构建并核对产物。**v0.21.1 已由官方原包副本完成标准 NSIS `/S` 静默覆盖（exit 0）、保留 `.env` 与数据库卷，并从桌面快捷方式实际拉起自带 Java/Node，健康 UP、版本 0.21.1、Chrome 可见工作概览**。之前交互向导在本机上下文的 TEMP/目标写入失败未重测；卸载/重装恢复、干净新机及安装版内整轮业务 E2E 尚未完成。未在第二台干净机器做 GUI 向导逐步验收，也不是代码签名发行版；mdview 安装包未签名且未运行/未纳入 NSIS。

## v0.21.1 更新：Windows 安装版桌面启动器热修

- **问题与根因**：已安装 0.21.0 通过桌面快捷方式启动时无反应、没有窗口或后端进程。启动器源码为 C# `WinExe`（Windows 图形子系统，无控制台）；其初始化无条件执行 `Console.Title = "产品仓库管理系统 启动器"`。Win32 `GetConsoleWindow()` 返回空句柄时，.NET 的 `Console.Title` getter 抛 `IOException: 句柄无效`，异常发生在启动后端/前端与 WinForms 兜底提示之前。用 `dotnet` 运行同一源码时有控制台，因此不能复现安装版症状。
- **修复**：在图形启动器的 C# 源中把装饰性的 `Console.Title` 设置包在 `try/catch (IOException)` 与 `catch (PlatformNotSupportedException)` 中，无控制台时不再中断启动；标题设置失败不影响后续拉起一键启动脚本。`csc /target:winexe` 生成的官方 25,600 字节启动器运行稳定。源码改动在 `launcher/OneClickLauncher.cs`；只改启动器 / 版本 / 文档 / 安装包，不改业务后端或数据库。
- **版本与接口**：poms、application.yml、Dockerfile、package.json 与三处前端版本，以及安装资料统一 **0.21.1**；API 总数仍 **64（60 业务 + 4 系统；13 公开 / 51 需鉴权）**，数据库迁移 V1–V9 不变。
- **本轮验证**：后端 **92 tests / 26 类，0 失败 / 0 错误 / 0 跳过，BUILD SUCCESS**（总 48.685 s；日志 `logs/verification/backend-v0211-test.log`）；前端 **1759 modules，构建成功，6.87 s**（`frontend-v0211-build.log`）；安装包构建 exit 0（`installer-v0211-build.log`）。JAR `product-warehouse-backend-0.21.1.jar` 69,293,839 字节，SHA-256 `fdc15daebb36c04801a800b1f0a58b6d7feb1712b228b864488264e410691cee`。v0.21.0 的账号治理 E2E 9/9、默认实例 smoke 8/8 是**既有功能基线，本轮未重跑**。
- **实际安装副本验证**：最初在 DSH 上下文用较深原路径的图形向导时曾报 TEMP/无法写入目标 exe；用同次构建产物手工等价更新先恢复了桌面启动，此阶段证据保留于 [docs/VERIFICATION.md](docs/VERIFICATION.md) §4。随后把原安装包复制到短本地路径，在旧后端/前端已停止状态执行标准 NSIS `/S`，安装器退出 0，真实停止旧服务、替换官方启动器/JAR/前端/运行时并更新卸载项与快捷方式。`.env` 保持 1,569 字节原哈希，`product-warehouse-installed` 的 PostgreSQL/Redis 保持健康、数据库卷保留。20:47:34 从桌面快捷方式「产品仓库」无控制台启动，安装根 `logs\launcher.log` 报 `20:47:46 READY v0.21.1`（后端 PID16528、前端PID14968），实跑进程来自安装根 `runtime\jre`/`runtime\node`；`/actuator/health` UP，`/actuator/info` 0.21.1，Chrome 实际为工作概览/admin/侧栏 v0.21.1。证据 `logs/verification/v0211-nsis-install-evidence.json` 与 `v0211-nsis-installed-dashboard.webp`。
- **安装验证边界（必须如实说明）**：本次通过的是**短 ASCII 本地路径上的原包 `/S` 静默覆盖**；之前交互向导写入失败未重测，不能把静默通过扩展为所有向导/卸载/干净新机均通过，也未在安装版内重跑整轮业务 E2E。若别的设备遇到 TEMP/写 exe 失败，先核对安装包哈希并复制到简单本地短路径后重试，成功以安装根 `logs\launcher.log` 的 `READY v0.21.1`、健康接口与浏览器页面为准。v0.21.1 不是代码签名发行版；原始 exe、JAR 与已发布 Release 资产哈希未因本次验证改变。
- **交付物**：主安装包与完整总包见上；同内容指南三份一致。详细复现命令、测试、实装差异和后续项见 [docs/VERIFICATION.md](docs/VERIFICATION.md)、[docs/HANDOFF.md](docs/HANDOFF.md) 与 [docs/INSTALLER.md](docs/INSTALLER.md) §5.4。

## v0.21.0 更新：单管理员 admin、去快捷登录、用户增改删、使用说明与 mdview

- **快捷登录删除**：`LoginView.vue` 删除 `DemoAccount`/`demoAccounts`/`quickLogin`/`DEMO_PASSWORD` 和本地演示账号卡片；用户名与密码输入框默认空，不再预填 admin/旧密码。默认单机登录页无演示账号、无一键登录、无旧演示账号名泄露。PW-LAN 网络账号目录「仅填用户名」只在网络模式保留。
- **唯一管理员**：新库只播 `admin / 123456`（1 个总部、4 个角色、权限；无演示商品/店铺）。旧库若恰好是旧版 5 个演示账号，首次启动 v0.21.0 会把商品/店铺/发布任务归属转给 admin，删除旧账号与商品/店铺下发关系，重置 admin 密码为 `123456`；默认库原有 5 商品/4 店铺保留，旧密码登录 401。只归并精确旧五账号集合，之后新建账号不受重启影响。升级前 DB 备份在 `logs/backup/management_system-before-v0.21.0.dump`（本地）。
- **用户增改删补齐**：新增 `PUT /api/users/{id}`（分显示姓名可选新密码；`user:manage`；单机）与 `DELETE /api/users/{id}`（有下级/商品/店铺/发布任务时 409 拒绝，不静默转资产）；前端人员管理新增编辑成员弹窗（姓名/可选新密码+确认）和删除二次确认。管理员/自己不可改/删；用户名/角色/直属上级/归属不可改；密码 8–64 位字母数字，留空不改。新增 `UpdateUserRequest` 与仓储 count/delete 方法、前端 `UpdateUserPayload`/`userApi.update/remove`/apiList 两条说明；成员列表保留启停。
- **接口/版本**：新增 2 个业务端点 → 总 **64（60 业务+4 系统；13 公开/51 需鉴权）**，无迁移（V1–V9）。版本 poms/application/Dockerfile/package/三处 Vue 统一 0.21.0；`installer/README-INSTALL.txt` 初始凭据更新。无新依赖。
- **使用说明**：新增 [docs/USER_GUIDE.md](docs/USER_GUIDE.md)：登录、店铺/商品/用户添加/修改/删除、发布任务与同步、微信小店 API（官方 AppID/AppSecret 获取→店铺凭据检测→保存→API 已接入）、mdview、故障排查；同内容副本在 `使用说明.md` 和 `dist/installer/产品仓库管理系统使用说明.md`，三份哈希一致。指南明确系统不签发微信密钥，需从微信小店后台「服务市场→经营工具→自研」获取。
- **mdview 与目录**：`dist/installer/mdview-setup-2.0.45.exe` = mdview.cn 社区版 2.0.45，2,031,400 B，SHA-256 `bc785a29…53433`；官网下载页公示值（d797…0b0c7）与实际字节不一致且页面标题仍写旧 v2.0.36，已写 `mdview-installer-source.json`，未运行/未安装它，本机旧 1.0.195 未升级；Defender 扫描无威胁。主安装程序旁同目录放了安装包、说明、mdview 及其校验文件。
- **验证**：后端 **92 tests / 26 类**全通过（新增用户管理 2 例；`UserManagementIntegrationTest`；总时长约 01:02）；最终前端 **1759 modules / 8.65 s**；浏览器 E2E **9 / 9，browserErrors=0**（登录页无快捷登录/空值→admin/123456→唯一 admin 行→UI 新增主管→编辑姓名+重置密码旧/新密码 401/200→UI 删除→恢复仅 admin）；默认库升级/旧密码401/新密码200/smoke **8/8**；空库只种 admin 实测通过；管理员新建账号跨重启保留并清理通过。安装包 `ProductWarehouse-Setup-0.21.0.exe` **118,794,680 B**，SHA-256 `8277f8df13b73f854230d8c338c314af4a56a353d7956c138c25ff279db2d3c7`，已构建/哈希/manifest 核对，未重复安装/卸载实机验收。详见 [docs/VERIFICATION.md](docs/VERIFICATION.md)。

## v0.20.0 更新：下发商品可复制本地修改 + 商品列表内存/速度优化

- **下发只读关系不变，新增“复制本地”**：上级下发给接收人的商品仍是授权可见关系，接收人仍不能编辑/删除原商品。列表中该行新增「复制本地」按钮，确认后调用 `POST /api/products/{id}/copy-local`（`product:write`，无请求体）。
- **副本语义**：生成当前用户名下的新商品：新商品编号、归属本人/本人组织、状态 DRAFT、`manageable=true`、`distributed=false`。带入标题/上架名称/上架数量/描述/分类/品牌/库存代码/主图/视频/图库/属性/平台规格/SKU（含属性）/可见微信字段；`wechatInfo` 的 `_` 内部上传缓存不带入，媒体地址按引用共用、不复制文件。**不复制**下发关系、发布任务、上架记录、微信同步任务，也不在复制时触发微信同步；之后显式保存副本仍走现有商品保存流程。原商品版本/标题/价格与下发关系不变。
- **复制后直接进入编辑**：成功 toast `已复制为本地草稿 <productNo>，现在可修改并保存`，列表刷新并自动打开该新副本的「编辑商品」弹窗；取消确认不创建副本，请求期间按钮 loading 互斥。`MEMBER` 仍受既有 RBAC 限制没有 `product:delete`，可编辑副本但不能删除；测试清理使用管理员。
- **商品列表读取优化**：`ProductSummaryView` 接口投影只取 16 个摘要列（不再加载 description / images / attributes / platformSpecs / wechatInfo 等未展示大字段）；新增 `ProductSkuRepository.summarizeByProductIds` 以一条聚合查询算 SKU 数/最低最高价/库存，不加载 SKU 实体集合；下发可见性改子查询，下发标记只查当前页商品 ID；用户/组织名按当前页涉及的 ID 批量查询（详情响应也按需）。
- **实证对照（单机隔离库 60 个重商品、每件 20 SKU，`GET /api/products?size=50` 三回合）**：实体加载 **1068 → 18**，集合加载 **52 → 2**，中位耗时 **70.0 → 40.5 ms（约 −42%）**，响应字节与摘要字段值不变；Hibernate total statements 9→9、queryExecutions 6→7（聚合查询替代内存装载 SKU），不是生产压测承诺。
- **接口/版本**：新增 1 个业务端点，总 **62（58 业务 + 4 系统；13 公开 / 49 需鉴权）**，无新迁移（V1–V9）；前端 `apiList.ts` 同步条目。版本文件统一 0.20.0；`openEdit` 入参收窄 `Pick<ProductSummary,'id'>` 以复用详情结果，未新增依赖。
- **验证**：后端 **90 tests / 25 类**全通过（新增复制集成 2 例、列表效率 1 例；59.238 s）；前端 **1759 modules / 7.49 s**；隔离测试库 + Edge headless 复制本地 UI E2E **7 / 7，browserErrors=0**（下发徽标→确认框→自动编辑表单→改标题保存→原商品版本/标题/价格不变→清理残留0）；纯文字 UI 回归 **4 / 4**；默认 v0.20.0 一键启动 14s、只读 smoke **8 / 8**；安装包重建哈希核对一致。详见 [docs/VERIFICATION.md](docs/VERIFICATION.md)。

## v0.19.0 更新：微信快手小程序窗口抓取主图、详情图、视频

- **媒体真实抓取**：在 v0.18.0 窗口文本读取与商品/店铺 ID 基础上，从本机微信 WebView 缓存 `Cache_Data/data_*` 中按当前 `paramSellerId` 与页面轮播位数校验，定位当前快手商品的媒体地址；去 WebP 转换 query 取原始图片对象，视频取无签名基础地址，经既有 `GoodsMediaService` 下载并做 SSRF/重定向/大小/魔数校验。
- **实测产物**：真实「文件传输助手」快手商品卡片打开后的页面抓取 **主图 9 张（MAIN）、详情图 11 张（DETAIL）、视频 1 个（video-01.mp4，9,530,263 字节）**，保存到 `Goods/冬季时尚老人加绒奶奶加厚保暖女士针织毛线帽妈妈中老年帽子_e3b0c44298/`，共 21 个文件、13,798,738 字节；21/21 与独立直接下载原对象 SHA-256 一致，未转码（个别 URL 为 .jpg 实际 PNG 字节按魔数存 .png）。下载失败/无媒体/疑似同店铺混缓存均以 warning 说明，不伪造素材。
- **前端与表单**：结果卡显示本地主图预览、“20 张图片 · 1 个视频”、商品 ID `27285310105456`、“素材已保存到 Goods/…”“已真实下载主图 9 张、详情图 11 张、视频 1 个”；应用到新建表单后主图为 `main-01`、图库 19 行（其余主图+详情图）、宣传视频为 `video-01.mp4`，`attributes` 含 `平台店铺ID`、`媒体来源` 与商品参数。有真实素材的窗口结果可编辑商品素材；纯文字/无素材窗口结果仍不可编辑，不自动保存/发布。
- **接口/配置**：仍 1 个窗口端点 `POST /api/share-import/window/kuaishou`，总数仍 **61**，无数据库迁移。新增可选 `APP_WECHAT_CAPTURE_WEBVIEW_CACHE_ROOT`（默认自动探测 `%APPDATA%\Tencent\xwechat\radium\web\profiles\webview_*\Cache\Cache_Data`）；仍需 `APP_WECHAT_CAPTURE_ENABLED=true` 且后端与微信同机同 Windows 用户。下载媒体会从快手 CDN 发起 HTTPS GET；不调用快手商品接口。
- **实现**：新增 `WechatWebViewCacheMediaLocator`、`WechatKuaishouWindowMediaService`、`GoodsMediaService.downloadWithRoles(...)`（支持多张 MAIN 角色并保持原下载器行为不变）；helper 从 H5 Document URL 只取数字 `pageProductId`/`pageSellerId`，不返回/记录 shareToken；解析器填入 `externalId` 和 `平台店铺ID`；前端更新媒体展示/映射说明。
- **验证**：后端 **87 tests / 23 类**全通过（新增 locator 4 例）；前端 **1759 modules / 7.41 s**；真实窗口 UI E2E **4 / 4，browserErrors=0**（本地预览/下载计数/表单主图+19 图库+视频均校验）；v0.17.1 纯文字 UI E2E 回归 **4 / 4**；默认运行 smoke 11 项全通过。详情见 [docs/VERIFICATION.md](docs/VERIFICATION.md) 与 [docs/WECHAT_KUAISHOU_WINDOW_PLUGIN.md](docs/WECHAT_KUAISHOU_WINDOW_PLUGIN.md)。

## v0.18.0 更新：微信快手小程序窗口读取插件（Windows 桌面）

- **真实可行性已验证**：在 Windows 桌面微信「文件传输助手」点击真实快手商品卡片后，微信打开独立 WMPF 窗口「快手短视频」，页面标题「商品详情」。本机 UI Automation 能读到 77 条 Text 节点（标题、券后 ¥7.58 起、店铺「锤子龘犇」、已售332件、近30天好评率100%、4款可选、10 张轮播、卖点、服务保障、发货地、商品参数等）；单次读取约 0.8 秒。详见 [docs/WECHAT_KUAISHOU_WINDOW_PLUGIN.md](docs/WECHAT_KUAISHOU_WINDOW_PLUGIN.md)。
- **插件入口**：「微信分享导入」弹窗新增「方式二 · 读取微信里已打开的快手商品小程序」和「读取已打开的快手商品」按钮，调用 `POST /api/share-import/window/kuaishou`（`product:write`）。需先在微信中打开快手商品详情并保持「快手短视频」窗口打开；读取完成展示统一结果卡，人工核对后才可应用到新建商品表单。
- **实现**：新增 `WechatKuaishouWindowCaptureService`（同机启动 PowerShell UIA 助手、超时/异常/状态映射）、`KuaishouWindowCaptureParser`（纯文本归一化，不访问网络）、`tools/wechat-kuaishou-reader/read-kuaishou-window.ps1`（只读 UIA Text 节点，不发送输入、不读数据库/剪贴板/不联网）。`app.wechat-capture` 默认关闭，本地 `.env` 与安装版首次生成 `.env` 设为 `APP_WECHAT_CAPTURE_ENABLED=true`；仅同机 Windows 桌面可用，服务器/其他节点不能读你电脑上的微信。
- **只取可见文本、不补造**：仅提取标题、参考价（券后价）、店铺、销量/好评、款式数量、卖点、发货/服务与商品参数；不包含图片/视频文件、Goods 素材、具体 SKU 规格/条码/库存、外部商品 ID、公开链接、品牌/类目/平台规格。编辑已有商品时不允许应用无素材草稿，避免覆盖宣传素材。
- **接口与验证**：新增 1 个端点，总数 **61（57 业务 + 4 系统；13 公开 / 48 鉴权）**，无数据库迁移。新增状态 `CAPTURE_DISABLED / CAPTURE_WINDOW_NOT_FOUND / CAPTURE_PAGE_NOT_RECOGNIZED / CAPTURE_FAILED`。后端 **83 tests / 22 类**全通过；前端 **1759 modules / 7.47 s**；真实文件传输助手卡片+已打开小程序窗口的默认实例 UI E2E **4 / 4，browserErrors=0**；原 v0.17.1 纯文字 E2E **4 / 4** 回归通过。新增截图 `docs/screenshots/v0.18.0-wechat-file-transfer-assistant.png`、`v0.18.0-wechat-ks-miniprogram.png`、`v0.18.0-ks-window-result.png`、`v0.18.0-ks-window-form.png`。

## v0.17.1 更新：快手纯文字分享导入

- **针对真实纯文字样例**：快手 App 的「复制链接」可能复制出没有 `http(s)` 网址的纯文字，例如标题 + `￥7.58` + “好物推荐，已售300+，100%好评，手慢无。” + “长按复制此条消息，打开【快手】查看商品详情” + 尾部口令。`ShareImportService` 在 URL 提取前先调用 `KuaishouPlainTextShareParser`，命中后直接返回 `RESOLVED`，不进入任何 URL resolver、不发外网请求。
- **只提取文案里真实存在的字段**：`platform=KUAISHOU`、`platformLabel=快手小店`、`provider=快手纯文字分享`；标题从上架标题到货币价格前的文本提取（无价格时按卖家文案起点切分），`price` 取 `￥/¥` 后的参考价（元），`description` 保存卖家营销文案；`attributes` 只放 `分享来源`、文案明确存在时的 `销量提示`（如 `已售300+`）与 `好评率`（如 `100%`）。`externalId/sourceUrl` 为空，主图、详情图、视频、Goods 目录与素材均为空，不补造 SKU、库存、类目或平台规格。
- **隐私与安全**：尾部口令（例如样例的纯文字口令）只用于快手 App 内识别，解析器不返回、不保存、不记录到日志；纯文字结果在响应和 DOM 中都不出现口令。输入仍限制 1–4000 字符；`#小程序://`、`wxaurl.cn` 等私有卡片仍在出网前拒绝为 `NEEDS_PUBLIC_LINK`。`KuaishouPlainTextShareParser` 要求文案包含“打开【快手】查看商品详情”等复制引导语才识别，普通提到快手的文本不会误报。
- **前端体验**：分享导入弹窗显示“快手纯文字本地解析”标识与“纯文字分享”结果卡，不显示图片预览；明确提示结果为本地解析、未经平台页面复核，需在新建表单补充主图、详情图、SKU 与库存。带入新建表单的字段为标题/上架名称、参考价与文案属性，图片/视频留空。编辑已有商品时纯文字结果仅禁止「应用」（避免覆盖已有素材）；不自动保存或发布。
- **接口与验证**：HTTP 契约不变（无新增端点、字段或迁移，仍 60 端点、V1–V9）。后端 **77 tests / 20 类**全通过（新增 `KuaishouPlainTextShareParserTest` 5 例，其中 1 例覆盖服务层纯文字路由、不走 URI resolver 且不回传口令；原有 `ShareImportServiceTest` 9 例继续通过）；前端 **1759 modules / 7.15 s**；隔离 Edge E2E 针对纯文字 **4 / 4，browserErrors=0**；默认运行后端 `app.version=0.17.1` 的在线接口返回真实样例识别成功且 `rawLeaked=false`。新增截图 `docs/screenshots/v0.17.1-ks-plaintext-result.png`、`v0.17.1-ks-plaintext-form.png`。验证使用用户提供的真实纯文字分享文案与本地解析，不经平台页面，销量/好评提示未经平台复核；详见 [docs/VERIFICATION.md](docs/VERIFICATION.md)。

## v0.17.0 更新：独立微信分享导入模块

- **独立入口与模块**：商品仓库新增「微信分享导入」按钮和独立弹窗，与既有官方商城采集入口、状态和职责隔离。后端新增模块化 `com.productwarehouse.shareimport`：`ShareImportController` → `ShareImportService` → `ShareLinkResolver` SPI → 各平台独立 Reader/resolver；已有 Goods 下载和商品表单映射复用，不复制下载逻辑或新增数据库表。
- **当前可用平台**：快手小店分享链接复用官方公开网页 Reader；拼多多分享文案/商品链接复用移动网页 SSR Reader，成功后可真实下载页面返回的图片/视频到 Goods 独立目录。抖音分享卡片不在本模块能力内；微信小店目前只展示预留入口和无误导提示，未称其已接入。
- **文字与链接边界**：只接受用户手动粘贴的 1–4000 字符文本，自动提取其中首个官方 http(s) 商品链接并交给对应平台 resolver。不读取剪贴板、聊天记录或微信用户数据；不登录微信客户端。
- **私有卡片明确拒绝**：微信小程序私有卡片没有普通网页可读的公开地址，返回 `NEEDS_PUBLIC_LINK` 与「复制公开网页链接」操作指引；与公开链接混排时同样拒绝，且在上述场景**不发起外网请求**。不绕过平台登录、访问限制或验证码。
- **安全与结果契约**：只允许官方平台域名和常规端口，拒绝 userinfo；异常不记录/返回原文或凭据。统一状态涵盖 `RESOLVED / INVALID_LINK / NEEDS_PUBLIC_LINK / NEEDS_AUTH / UNSUPPORTED_PLATFORM / CONTENT_UNAVAILABLE / UPSTREAM_CHANGED / RATE_LIMITED / BLOCKED_UNSAFE_TARGET`。服务端 Cookie 仅用于拼多多官方移动页面读取，前端不接收。
- **人工确认后进入表单**：读取成功先展示标题、参考价、来源、素材数量与 Goods 路径；点击「应用到新建商品表单」后复用现有新建表单，不自动保存或发布。未返回的 SKU、库存、规格不生成；上架平台仍由用户选择，不从采集来源推断。
- **接口与验证**：新增 `POST /api/share-import/resolve`（`product:write`），接口总数 **60**（56 业务 + 4 系统）。最终后端 **72 tests / 19 类**、前端 **1759 modules / 5.78 s**、隔离 Edge E2E **7 / 7，browserErrors=0**。验证使用本地契约桩与本地实际图片/视频，**未使用真实拼多多登录会话完成线上链接导入验收**；详见 [docs/VERIFICATION.md](docs/VERIFICATION.md)。
## v0.16.0 更新：拼多多复制链接读取、上架时选择对应店铺并补资料

- **拼多多复制链接读取**：`POST /api/hot-products/resolve-link` 现在也接受 `mobile.yangkeduo.com` / `pinduoduo.com` 官方商品页地址及包含链接的分享文案。后端带服务端 Cookie 读取移动商品页（限制大小、超时、重定向并校验每次跳转），从页面真实返回的详情数据中映射商品标题、参考价、店铺、品牌、分类、描述及实际存在的图集/视频；不会把公开页未返回的 SKU、库存、销量或规格编造为确定值。支持商品详情跳转并拒绝把任意外部 URL 当代理目标。
- **Goods 素材与表单带入**：链接读取后沿用 v0.10–v0.11 的 Goods 下载与安全边界，把该商品真实返回的主图、详情图和视频保存到 `Goods/<标题安全片段>_<来源哈希>/`，结果卡展示目录与下载数量；可应用到新建表单，或在编辑商品时仅更新宣传素材。拼多多的 `sourcePlatform` 不冒充可发布平台，保存新商品时仍为 `null`。
- **库存与上架资料分离**：新建或编辑仓库商品仍可只填写通用基础信息与通用 SKU，`listingPlatform` 可留空；上架平台和平台规格/具体 SKU 不要求在入库时全部填完，也不要求先编辑商品再发布。
- **发布弹窗内完成上架准备**：点击「发布」后，在弹窗内选择上架平台（抖音小店 / 微信小店 / 快手小店），界面按该平台调用 `GET /api/shops?platform=...&status=ACTIVE&page=0&size=100` 拉取当前用户数据范围内的启用店铺，不混入其他平台或停用店铺。切换平台会清除未保存的上架草稿并重新拉取对应店铺。
- **本次上架专属规格与 SKU**：弹窗按所选平台回显已有平台专属规格，可编辑最多 5 个维度（每维最多 20 个值）；具体 SKU 可编辑编码、规格名称、价格（元）、非负整数库存及 JSON 对象规格属性，最多 100 条。确认创建时先校验并把平台、该平台专属规格与本次 SKU 通过既有 `PUT /api/products/{id}` 保存到商品档案，再由既有 `POST /api/tasks/publish` 创建异步发布任务。创建前上架草稿仅保存在弹窗内，取消不污染库存商品或通用 SKU；切换所选平台不会把另一平台的未保存规格混入。没有新增数据库迁移（仍到 V9）或 HTTP 路径（仍 59 个端点）。
- **实测验收**：后端 **62 tests / 18 类，0 failures / 0 errors / 0 skipped**；前端最终生产构建通过；隔离 Edge 浏览器验收 **16 / 16、browserErrors=0**。本次在真实浏览器表单中发现并修复了新上架弹窗的价格/库存输入为字符串导致无法提交的问题（统一数值归一化后再校验与保存）。所有拼多多详情/搜索材料来自本地官方形状 HTTP 契约桩，未声称真实线上联调；微信/快手真实发布仍按既有凭据与适配器边界。

## v0.15.0 更新：库存商品不强制选择上架平台，上架必须选择对应平台

- **独立的上架平台**：商品新增可选字段 `listingPlatform`（数据库 `product.listing_platform`，PostgreSQL / MySQL 均通过 `V9__product_listing_platform.sql` 增加可空 `VARCHAR(32)`）。它表示「准备销往哪个平台」，仅允许 `DOUYIN` / `WECHAT` / `KUAISHOU`；与记录采集出处的 `sourcePlatform` 解耦。仓库库存新建/编辑时可以不选择上架平台，也可以先保存库存后再补充；旧的 API 请求省略该字段仍然兼容。
- **上架时校验**：`POST /api/tasks/publish` 在创建任务前检查商品 `listingPlatform`，未选择时返回 HTTP 400，提示先编辑商品选择上架平台；已有平台时只给 `listingPlatform` 对应的店铺创建任务，不匹配的店铺记入 `skipped` 并说明双方平台，MOCK/真实适配器均不再错发。`/delist` 仍按下架记录/店铺处理，不要求商品先选上架平台。
- **表单与发布界面**：通用商品表单新增「上架平台」下拉（库存/待选时可留空，仅作为上架目标而非来源）；商品列表展示已选平台；发布弹窗提示当前上架平台并禁用/跳过不匹配的店铺，未选平台时引导先设置。库存商品本身仍可保存为 `READY` 或 `DRAFT`，上架动作是单独校验。
- **迁移与验证**：Flyway 迁移到 **V9**，无新 HTTP 路径；接口总数仍 **59**。后端自动化 **61 tests / 18 类**、前端构建、隔离浏览器验收详见 [docs/VERIFICATION.md](docs/VERIFICATION.md)。开源网店热门选品项目的调研结论另见 [docs/OPEN_SOURCE_SOURCING_RESEARCH.md](docs/OPEN_SOURCE_SOURCING_RESEARCH.md)。

## v0.14.0 更新：拼多多关键词来源替换为移动网页版

- **完整替换搜索客户端**：`PinduoduoProductSearchClient` 不再请求 `gw-api.pinduoduo.com`，不再构造 MD5 签名、分割页游标或调用 `pdd.ddk.goods.search`。它向 `APP_PINDUODUO_BASE_URL`（默认 `https://mobile.yangkeduo.com`）请求 `/search_result.html?search_key=关键词`，解析真实页面中的 `window.rawData.stores.store.data.ssrListData.list`。用户指定的门户 URL 继续作为候选的展示来源 `sourceUrl`；搜索请求地址是移动商城搜索页，不伪装成门户页面返回搜索结果。
- **真实字段映射**：实站返回 `goodsID / goodsName / imgUrl / price(分) / priceInfo(页面展示价) / salesTip / mallEntrance.mall_id / needAdLogo`；按 `priceInfo`（如 `18.81` 元）为展示价、较高 `price` 分为参考价，商品 ID 以字符串返回。过滤显式广告标记 `needAdLogo=true`；仅提供页面实际返回的首屏商品与主图，不伪造店铺名、品牌、类目、图集、视频、库存、销量或佣金率，佣金字段为 `null`、销量为页面 `salesTip` 文本。
- **会话配置与安全**：服务端 `.env` 配置 `APP_PINDUODUO_H5_COOKIE`（登录会话，私密，不入前端/响应/日志）、可选 `APP_PINDUODUO_H5_USER_AGENT`，base URL 为 `APP_PINDUODUO_BASE_URL`；缺会话时 `providers` 诊断与搜索端均给出配置指引。保留接口和配置项，但**移除/停用旧的拼多多开放平台搜索客户端及 client_id/client_secret/access_token 参与搜索**；快手开放平台未改。
- **网页边界与限制**：只读取服务端 HTML 首屏 SSR，不生成 `anti_content`、不调用私有分页 API、不绕过验证码或登录。`hasMore=false`、`nextPageToken=null`，当前不提供网页版“加载更多”分页；其余关键词、筛选态展示与批量采集/逐件预填流程沿用。返回登录页 → 提示更新会话；安全验证/重定向 → 明确提示先在正常浏览器完成验证，不自动破解；若 Cookie 无效或站点要求额外浏览器会话，不能保证服务端请求获得登录商品页。
- **验证**：后端 **59 tests / 17 类，0 failures / 0 errors / 0 skipped**；拼多多改为移动网页版 rawData 合约测试（正常映射、显式广告过滤、实际 DOM 字段、缺会话/验证/过期不泄密）。真实登录 Chrome 中人工搜索“保温杯”确认目标网页确实返回商品；原始匿名/仅脚本可见 Cookie 的服务端请求仅返回登录壳，**未声称默认后端已完成真实拼多多线上联调**。前端生产构建与最终启动结果见 `docs/VERIFICATION.md`。

## v0.13.1 更新：拼多多搜索来源入口

- **来源统一**：拼多多关键词候选 `sourceUrl`、供应商诊断 `storefrontUrl` 与前端「打开拼多多商城入口」统一为 <https://mobile.yangkeduo.com/portal.html?page_id=10002_1798110694639_mhv3fwa564&is_back=1&bsch_is_search_mall=&bsch_show_active_page=>。快手来源保持 <https://www.kwaixiaodian.com/>。原公开链接采集三平台入口不变。
- **职责边界**：关键词条目仍由官方开放平台 `pdd.ddk.goods.search` 返回并映射，未实现/未声称用门户匿名页面抓取商品搜索、绕过登录或绕过平台风控。Goods 的目录哈希源身份仍使用内部旧标识，不因门户 URL 相同导致不同标题/同标题碰撞，已落盘目录保持兼容；该内部身份不下发浏览器。
- **界面与版本**：关键词查找面板新增「打开拼多多商城入口」链接（新窗口、`noopener noreferrer`），即使尚未配置凭据也可打开该入口；缺失凭据仍明确提示。版本号同步到 **0.13.1**（后端构件、前端、Dockerfile、登录/初始化/布局）。
- **验证**：后端 **58 tests / 17 类，0 failures / 0 errors / 0 skipped**，`HotSearchIntegrationTest` 覆盖两平台签名、分页、批量采集以及新入口 URL 和供应商状态字段；前端生产构建 **1756 modules / 8.69 s**（同步接口一览的 `storefrontUrl` 后重编）。默认入口一键启动 v0.13.1 成功，只读 smoke **10/10**（UP、版本、登录、旧公开采集三平台、拼多多/快手入口精确 URL、渠道状态无凭据字段、商品分页）。Edge 实际界面确认「打开拼多多商城入口」的 href 精确命中目标 URL；缺凭据时点击搜索仍明确提示。未取得真实拼多多关键词结果，未做真实线上联调。证据见 [docs/VERIFICATION.md](docs/VERIFICATION.md)，配置与 API 字段见 [docs/HOT_RANKING.md](docs/HOT_RANKING.md) 与 [docs/API_LIST.md](docs/API_LIST.md) §15。

## v0.13.0 基线：异步同步与重试、保存问题定位、真实凭据接入边界（保留）

- **微信同步 outbox**：新增 Flyway `V8__wechat_sync_outbox.sql` 与持久化同步任务；`app.wechat.sync-mode=ASYNC`（默认）时商品保存只落本地，随后登记/合并同步任务，由后台 worker 调用真实微信商品接口。失败自动重试，达到最大次数进入 `FAILED`；`SYNC` 保留同步调用模式。原始商品数据不会因异步失败而丢失。
- **同步状态面板与重试**：新增 `GET /api/products/{id}/wechat-sync`、`POST /api/products/{id}/wechat-sync/retry` 及前端内联状态卡。保存后自动显示排队 / 执行 / 成功 / 失败、尝试次数与可读原因；失败可对**同一任务**重试。列表操作列「查看状态」可重新打开面板。状态只返回脱敏任务与店铺字段，不返回 access_token、AppSecret 或签名材料。
- **新建商品问题自动定位**：校验失败时不仅提示 toast，还在表单底部汇总全部待修正问题；自动滚动到当前第一个错误并聚焦对应输入框（通用字段、SKU 价格 / 库存 / 编码，以及微信动态类目规则），修正后实时高亮移动到下一个错误。保存进行中防止重复提交。
- **真实凭据 / 接口透明化**：保留快手与拼多多真实开放接口适配，未配置时展示缺少哪些服务端变量；新增 `GET /api/hot-products/search/providers` 渠道诊断。真实凭据不经前端、不写日志；是否真实调用由后端配置决定，不靠界面开关伪造。默认库有已配置的微信店铺，但本轮只读状态、未用其执行真实同步联调；快手和拼多多凭据缺失。真实线上联调尚未完成，未实现的能力仍保留接口。
- **并发与模块化**：Goods 下载增加同素材在途去重、全局与单主机并发上限并保持原子写入；微信同步从请求事务解耦到 outbox，前端新增焦点管理工具和同步状态组件，降低视图脚本复杂度。
- **验证**：后端 **58 tests / 17 类，0 failures / 0 errors / 0 skipped**；前端生产构建 1756 modules；隔离 Edge 基础回归 **26 / 26** 与 v0.13 专项 **12 / 12** 全部通过、`browserErrors=0`。完整证据和未在线验收边界见 [docs/VERIFICATION.md](docs/VERIFICATION.md)。

## v0.12.0 新增：搜索来源改为商城主页、响应与模块化优化

- **来源链接与目录身份解耦**：快手 / 拼多多关键词候选的「打开商城首页」分别指向 <https://www.kwaixiaodian.com/> 与 <https://mobile.yangkeduo.com/>（新窗口、`noopener noreferrer`），不再指向推测的商品详情路径。`Goods/<标题片段_哈希>/` 的哈希只作为后端内部来源身份保留旧商品详情标识，避免同标题候选因共用首页而落入同一目录，并兼容 v0.11 已保存的目录；该内部身份不返回浏览器。
- **后端响应与查询**：Spring 配置 `server.compression.enabled`（`SERVER_COMPRESSION_ENABLED`，默认 `true`），实测 4 商品列表 JSON 从 **2,680 字节降到 993 字节，传输减少 62.9%**。`Product.skus` 加 Hibernate `@BatchSize(size=50)`，商品分页展开 SKU 不再逐商品 N+1。`DirectoryService` 的用户 / 组织显示名改用封闭投影 `UserNameView` / `OrgNameView`，避免为名称加载完整账号（含密码散列、角色）与组织实体。
- **网络被动刷新节流**：`AppProperties.Network.refreshThrottleMs` 默认 `5000`（`APP_NETWORK_REFRESH_THROTTLE_MS`，`0` 可关闭）；`NetworkService.refreshQuietly()` 对被动目录刷新加同步与短窗口合并，失败不记成功时间，显式登录账号同步与主动操作保持原语义。
- **后端 HTTP 边界复用**：新 `SearchApiHttp` 统一快手 / 拼多多客户端的 JDK HttpClient 配置、超时、非 2xx、最大响应读取、UTF-8 JSON 解析与安全错误文案，平台各自的签名、参数、分页和字段映射仍隔离在独立客户端，便于阅读与独立测试。
- **前端轮询与刷新去重**：收件箱角标 `refreshInboxCount()` 共享在途 Promise；`MainLayout` 在 `/inbox`、`/network` 交给子页自行刷新时不重复拉角标；路由轮询和两页定时器在 `document.hidden` 时跳过。批量创建中间件不再逐件请求列表，退出 / 完成关闭表单后统一刷新一次，单件与编辑保存行为不变。
- **验证与边界**：后端 **53 tests / 15 类，0 failures / 0 errors / 0 skipped**，新增浏览器验收 **26 / 26 checks、browserErrors=0**（包含两平台来源主页断言及真实批量逐件保存）；拼多多只用于选品采集。真实快手 / 拼多多线上仍未验收。本轮只做低风险可回归优化，按需引入 Element Plus、超大同步服务拆分、异步 outbox 等高风险改造列入 [性能与模块化审计](docs/PERFORMANCE_AUDIT.md) 的分阶段路线，未声称已完成。

### v0.11.0 基线：快手小店 / 拼多多关键词查找与批量带入（保留）

- **采集弹窗双模式**：保留 v0.7–v0.10 的「官方商城链接采集」三平台入口、公开链接解析、Goods 下载和单件应用；新增「关键词查找」模式，默认快手小店，可切换拼多多。关键词输入非空才可查找，支持回车提交；面板显示缩略图、标题、参考价/原价、估算佣金率、店铺、类目、销量/标识与平台商品 ID，平台只提供部分字段时明确保留不完整提示，不编造库存、SKU、品牌或详情图。
- **快手小店**：后端 `KuaishouProductSearchClient` 调用开放平台 CPS 快手币精选商品列表（`open.distribution.cps.kwaimoney.selection.item.list`，GET），按实际发送的 `param` JSON 计算 MD5（或 HMAC-SHA256）签名，使用 `goodsId / goodsTitle / goodsImageUrl / goodsPrice / zkGoodsPrice / promotionRate / promotionAmount` 等平台字段映射价格（分→元）、佣金率（千分比→百分数）与销量。需服务端配置 `APP_KUAISHOU_APP_KEY`、`APP_KUAISHOU_SIGN_SECRET`、`APP_KUAISHOU_ACCESS_TOKEN`（签名密钥独立于 appSecret；OAuth 授权由应用方在开放平台完成，本系统不代办）。列表通常只返回一张主图，不假定含详情图集或视频。
- **拼多多（v0.14.0 已替换）**：后端 `PinduoduoProductSearchClient` 从拼多多移动网页版 `search_result.html` 的 SSR `window.rawData.stores.store.data.ssrListData.list` 读取关键词首屏结果；实际字段为 `goodsID / goodsName / imgUrl / price / priceInfo / salesTip / mallEntrance.mall_id / needAdLogo`。服务端配置 `APP_PINDUODUO_H5_COOKIE`（登录会话）和可选 `APP_PINDUODUO_H5_USER_AGENT`，缺会话时明确提示；不请求、不签名、不调用多多进宝接口，旧 DDK 环境变量不再参与搜索。只提供首屏（`hasMore=false`），不绕过登录/安全验证；Cookie 私密不返回浏览器、不写日志。该适配以本地 rawData 合约桩和真实页面字段核验验收，真实线上联调仍以有效会话与平台响应为准。
- **直接分页查找与安全批量采集**：`POST /api/hot-products/search` 返回不透明 `searchId` + `nextPageToken`，翻页沿用同一短时会话（内存 TTL 默认 30 分钟，最多 50 会话 / 每会话 200 条），过期返回 410 并提示重新搜索。`POST /api/hot-products/search/collect` 仅接受该会话已返回的 `externalIds`（1–30 个、去重），复用 Goods 下载器把真实返回的图片/视频保存到 `Goods/<标题安全片段_来源短哈希>/`，不信任客户端上传任意 URL；部分素材失败只给该项 warning。采集只写 Goods，不自动创建或发布商品。两个端点均需 `product:write`；内存会话不落库、不跨重启、不跨实例共享。
- **跨页多选与逐件带入表单**：前端保留跨页已勾选并按候选 ID 去重，支持全选已加载 / 清空 / 取消单项，超过 30 件提示；「批量采集选中 (N)」先获取 Goods 本地素材，再关闭采集窗，在**新建商品表单**内按所选顺序逐件预填。表单顶部显示「批量采集 当前 / 总数」，保存当前件成功后自动载入下一件；可跳过当前件或退出批次，已保存商品保留，省略项显示未保存提示、不计为已创建。带入的本地主图/详情图/视频同时填充通用与微信素材字段，标题、描述、属性、参考价等由现有映射填入；微信必填规则、SKU 规格与库存仍须人工补齐并走原有校验，不猜测缺失数据。快手候选 `sourcePlatform=KUAISHOU`，拼多多 `sourcePlatform=null` 并标注仅选品采集，避免误标为可发布来源。
- **编辑态不误覆盖**：关键词批量仅用于新建；编辑既有商品时仍锁定已绑定微信账号、可打开公开链接「导入素材到当前商品」（只更新宣传素材，不覆盖标题/SKU/类目属性）。关键词模式在编辑对话框内只显示说明，不调用批量覆盖。抖音/快手发布适配器仍按原样为 MOCK，新增的是官方开放平台选品查找，不是发布接入。
- **验证与边界**：后端 **53 tests / 0 failures / 0 errors / 0 skipped（15 个测试类）**，其中新增 `HotSearchIntegrationTest` 3 例覆盖两平台签名与翻页、字段映射、会话校验、未知 ID 零下载、批量 Goods 素材静态读取和权限；前端生产构建通过。隔离 Edge E2E **24 / 24 checks 通过、browserErrors=0**：覆盖双模式、快手跨页多选、批量带入三图、保存后自动第二件、跳过/退出、拼多多两件（含真实本地 MP4 经后端同步至微信契约桩）、退出/跳过与编辑阻止误覆盖。**未做真实快手/拼多多线上联调，也未验证真实商家媒体 URL 的长期可用性。** 配置见 §7 与 [docs/API_LIST.md](docs/API_LIST.md) §12.3.3，验证记录见 [docs/VERIFICATION.md](docs/VERIFICATION.md)。

### v0.10.x 基线：微信小店实时规则、账号模板与 Goods 素材（保留）

- **实时类目与动态属性**：微信商品资料区先列出当前用户数据范围内、已保存稳定版凭据且启用的微信小店；选定账号后读取官方类目树（优先 `cats_v2`），用级联选择器选择最末级类目。按店铺和类目调用 `getcategoryproductrule`，动态渲染 `product_attr_list`、`sale_attr_list` 与 `extra_service_list`：界面即时区分必填 / 选填 / 条件必填、选项单选或多选、整数 / 最多 4 位小数及带单位输入，并保留规则提示、允许自定义与规则读取警告。条件必填依据当前商品参数 key / value、标题和类目条件（OR-of-AND）即时计算；保存前校验必填、选项、数值 / 单位与额外服务。商品保存时用 `sourceShopId` 绑定所选账号，后端把动态商品参数写入 `attrs`、销售属性默认值合入各 SKU 的 `sku_attrs`（SKU 同名值优先）、额外服务合入 `extra_service`。
- **账号已有物流 / 售后资料**：从所选微信账号实时读取运费模板、地址及已有商品中的售后内容。运费模板和售后 / 退货地址改为账号选项下拉（仍支持无账号资料时的手工兜底）；售后说明可从账号已有商品 `aftersale_desc` 去重汇总中选择，再编辑并随当前商品保存，不是声称存在独立的官方售后话术模板接口。官方地址只区分商家地址簿与默认寄 / 退标记，本版用地址簿承载售后地址选项。七天无理由可选值跟随类目规则，其他额外服务按规则选项 / 整数约束填写。模板、地址 ID 和售后说明随 `wechatInfo` 保存，属于账号私有资料；已绑定真实商品不可直接换绑其他账号，后端会取消修改以避免旧账号遗留真实商品。旧版没有 `sourceShopId` 的商品保留原有兼容语义。
- **Goods 独立素材目录与自动带入**：解析官方公开商品页时，从公开 `window.data` 和常见 `<img>` / `<video>` 中提取主图、详情图、视频（只读公开信息，不登录、不绕验证码）。后端经 SSRF 防护（仅 http(s)、拒私网 / 本机 / 非标准端口、逐跳校验重定向）与大小 / 类型 / 文件头校验下载，保存至项目根 `Goods/<商品标题安全片段>_<来源链接短哈希>/`（每个商品链接独立目录，含主图 `main-*`、详情图 `detail-*`、视频 `video-*`，最多 50 图 / 5 视频；单图 30MB、单视频 300MB、超时 45s 可调）。采集结果卡片展示已保存目录、图片 / 视频数量及跳过原因；新建时自动带入通用商品与微信主图 / 详情图，**编辑商品**也可打开采集入口只替换当前素材，保留既有标题、规格和属性。本机素材经只读静态路径 `/api/goods/files/{folder}/{fileName}` 提供；GIF 原件保留在 Goods，上传微信时转为首帧 PNG（静态图）。
- **微信商品头图视频**：通用「宣传视频」若为本机上传或 `Goods/` 的 MP4，保存同步时按官方流程分片上传（init → uploadpart 每请求 1MiB 文件数据 → finish → 轮询 getplayinfo），最多 500MB、官方文档限时长 180 秒；只把稳定上传 key 缓存到后端内部字段，临时播放地址仅随当次 `add` / `update` 作为 `head_videos` 提交，不写回前端素材地址。编辑且未改视频时复用 key；清空后更新显式清空远端 `head_videos`。不是本机上传 / Goods 的远程视频地址不会冒充已上传官方素材，需先上传 MP4。**v0.10.1 热修复**：原先每请求 2MiB 文件数据再加 multipart 头/边界后超过微信 2MB 请求大小上限，第一块即返回 `45002 content size out of limit`；改为每请求 1MiB 文件数据，末尾不足一块按实际长度发送。
- **验证与边界**：后端 **50 tests / 0 failures / 0 errors / 0 skipped（14 个测试类）**；覆盖账号类目 / 规则 / 运费模板 / 地址 / 售后说明读取、Goods 下载 / 静态访问 / SSRF 拒绝 / 解析器多图视频提取、视频分片上传复用与清空、账号换绑保护与 GIF 首帧转 PNG 等。Edge headless 对隔离数据库 + 本地微信契约桩 + 本机 Goods 夹具完成动态必填 / 条件必填 / 单位 / 模板选项 / 售后带入 / 新建保存 / 编辑锁定账号 / 编辑时重新采集素材的 E2E。v0.10.1 的分片大小修复来自真实账号上传报错并已通过全量回归；**修复后的真实账号完整上传、微信审核及真实商品页完整详情素材仍未确认。** 官方类目的新灰度 `new_attr_list` 当前仍按旧 `attrs` 提交并显示警告；真实商品分享页可能仅公开封面 / 标题。详见 [docs/VERIFICATION.md](docs/VERIFICATION.md) 与 [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) §17。

### v0.9.0 基线：微信小店商品要素对齐与官方同步（保留）

- **微信小店商品资料区**：新建 / 编辑商品时，在原有通用资料下方提供「微信小店商品资料」面板。按官方「添加 / 更新商品」要素补齐商品标题、短标题、品牌 ID、三级类目 ID、主图（3–9 张）、详情图、详情文本、商品属性、发货方式、发货账号类型、运费模板、重量、七天无理由、运费险、其他服务、售后说明、限购、售后地址和首页隐藏；SKU 行新增微信商品条码、微信规格图。商品价格仍按元填写，提交微信前换算为分；微信标题与通用仓库标题分开保存，不覆盖抖音 / 快手资料。
- **保存即同步草稿**：对已保存稳定版凭据且处于启用状态的 WECHAT 店铺，新建商品会先通过官方图片上传接口转存主图 / 详情图 / 规格图，再调用 `add` 创建微信草稿（`listing=0`）；编辑商品调用 `update` 覆盖草稿并保留官方 `sku_id` 关联。首次返回的远端 `product_id`、SKU 映射、同步动作 / 时间 / 错误保存在 `product_listing`；图片上传结果按店铺缓存在后端，不通过接口回显内部缓存。
- **发布、下架、删除联动**：对已有官方远端 ID 的微信商品，发布任务在提交时调用 `update` 并传 `listing=1` 提交审核；下架调用 `delisting`；删除商品先调用官方 `delete` 再清理本地发布任务 / 上下架记录和商品。若商品正在审核中，相关更新 / 下架 / 删除会先调用官方取消审核接口再重试一次。本地任务状态成功只表示官方接口已受理，**不表示微信审核通过或消费者端已可见**。
- **官方图片约束**：微信商品图须为 jpg / jpeg / png / bmp / webp、单张 ≤10MB，并从本系统 `/api/media/files/...` 上传素材读取二进制后经 `/shop/ec/basics/img/upload`（`resp_type=1`）转为官方 `mmecimage.cn` 地址；SVG / GIF / 仅远程 URL 不能直接用于真实微信同步。界面保留本地素材地址供再次编辑，后端使用隐藏的官方 URL 缓存，避免重复上传。
- **兼容旧模式**：仅「有凭据 + 已启用 + WECHAT」的店铺走上述真实官方商品接口；其余店铺继续 MOCK。抖音 / 快手字段、编辑与适配器未为本次需求改动。`wechatInfo` 使用独立 JSON 列（V7 迁移），老接口仍兼容既有请求。
- **验证与边界**：本地微信契约桩完整验证 `img_upload → add → get → update → get → delete`，另覆盖发布提交、下架、审核中撤回重试、失败回滚、过期 token 刷新与缺凭据删除保护等 5 个集成测试及浏览器 E2E；全量 **42 tests** 通过。**没有真实商家凭据 / 真实微信接口的成功验收**；微信要求的类目、品牌、运费模板、发货地址等 ID 须由商家后台或官方查询接口取得，本版提供填写位而非类目 / 品牌选择器。官方其余高阶可选字段（如质检资质、尺码表、定时开售、视频上传等）未全部纳入表单，见 [docs/VERIFICATION.md](docs/VERIFICATION.md) 与 [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) §16。

## v0.8.0：PW-LAN 局域网协作（保留）

- **每台设备是完整本地节点**：本地后端 + 本地数据库 + 本地媒体目录，保留原有 RBAC、逐级开户、商品下发和发布逻辑。新增独立的 Java 认证助手 [auth-agent](auth-agent/pom.xml)（`pw-auth-agent.jar`），在宿主机运行，管理本机节点身份、证书、信任设备、网络账号目录与隔离传输。默认 `APP_NETWORK_ENABLED=false` 时不启用网络 UI，直连单机方式与 v0.7 相同。
- **建网与一次性邀请码**：`/setup` 首次设置可创建新网络（成为信任根节点并初始化网络管理员），或粘贴管理员生成的一次性邀请码加入已有网络。节点间使用 **mTLS 1.3 + 双向证书校验**；邀请码默认有效期 600 秒、一次性使用；新设备加入后同步的是公开账号目录，不复制密码散列，也不共享数据库。
- **网络账号登录**：局域网模式下登录页使用 `用户名@节点码`（如 `admin@HQ01`）；账号保留在归属节点，网络登录时由归属节点校验密码 / 状态并签发短时断言，本机后端再换发本地 JWT。新增用户仍由上级逐级创建，没有自助注册。演示种子在局域网模式下不会自动写入。
- **跨设备商品发送：显式、签名、接收方确认才入库**：商品仓库新增「发送到设备」；选择本机可发送商品与同网络其他已信任设备后，后端生成带 `productUid`、SKU、平台规格、图集 / 视频媒体清单及哈希签名的快照，通过 mTLS 投递到对端认证助手的**隔离收件箱**。对方在「收到的商品」查看来源与清单，点击确认后逐件导入为本地 **DRAFT 草稿副本**（复制媒体、保留来源、去重、不覆盖已有商品、不自动上架）；也可以拒绝并清除收件包。归档商品不能发送，一次最多 100 件，单次快照受 `APP_NETWORK_MAX_TRANSFER_BYTES` 限制（默认 25MB）。
- **网络与设备页面**：仅管理员可见邀请新设备、查看已信任设备与网络审计；成员可查看本机状态、同步账号目录、打开隔离收件箱。后端 `NetworkController` 在 `/api/network` 提供 13 个受控用例，浏览器不直接访问 agent 内部接口或任意对端 URL；默认超时 20 秒。
- **实际验证范围**：完成本机回环上的**双独立节点**实测：两个独立认证助手（19443/19453）、两个后端（18080/18081）、两个独立数据库（`pw_lan_a` / `pw_lan_b`）与两个 Vite 前端（5174/5175），在 Edge headless 依次走通 A 建网 → 产生邀请码 → B 加入网络 → B 用网络账号登录 → A 发送商品 → 发件状态 DELIVERED → B 隔离收件箱确认导入为 2 个 SKU 的本地草稿。详见 [v0.8.0 验收归档](docs/VERIFICATION_v0.8.0.md) 与 `docs/screenshots/lan-*.png`。**未做第二台物理机 / 真实局域网网卡 / 防火墙 / 跨网段验收**；`advertise-url` 必须手工配置为对端可达地址，不包含自动发现、NAT 穿透、安装器自启动或持续多主同步。

## v0.7.0：官方商城选品与商品链接采集（保留）

- **搜索来源改为对应商城主页**：商品仓库的「热门采集」弹窗现在先展示三个平台的官方商城入口卡片：
  - 抖音商城：<https://www.douyin.com/>
  - 微信小店：<https://store.weixin.qq.com/shop>
  - 快手小店：<https://www.kwaixiaodian.com/>
- **直接复制商品网页链接**：在商城找到商品后，复制浏览器地址栏链接、App 分享文案，或点击前端「粘贴剪贴板」按钮；可粘贴包含链接的整段分享文案（≤4000 字符），由后端提取第一个链接。
- **真实公开页面解析**：`POST /api/hot-products/resolve-link` 由后端获取公开 HTML，优先读取微信小店内嵌公开商品数据，其次读取 `schema.org JSON-LD Product/Offer` 与 Open Graph / meta 信息。返回标题、店铺、主图、品牌、分类、描述、公开价格（如有）、属性、来源链接和人工核实提示。
- **不伪造字段**：官方页面未公开的价格、库存、规格、SKU 不生成；前端映射到「新建商品」表单后，价格、库存、规格等由用户人工补充并确认保存。采集中不登录平台账号、不使用 Cookie、不绕过验证码或权限。
- **安全校验**：只接受三个平台的官方商品域名，支持分享链接 / 短链提取、http(s) 跳转校验；拒绝非官方、伪造域名、带用户信息、非标准端口、私网 / 回环 / 链路本地 / 保留地址；限制响应 2 MB、超时 8 秒、最多 3 次重定向。详细域名与解析边界见 [docs/HOT_RANKING.md](docs/HOT_RANKING.md)。
- **旧热榜接口已移除**：旧 `GET /api/hot-products`、旧前端热榜候选类型、OKDATA / normalized Feed 适配与 `APP_HOT_MODE`、`APP_HOT_*_URL` 等配置不再存在。新接口为：
  - `GET /api/hot-products/portals` — 获取三个官方商城主页入口；
  - `POST /api/hot-products/resolve-link` — 解析官方公开商品页链接。
- **实际验证范围**：用 2026-12-22 的微信小店公开商品页完成真实外网解析与 UI 映射；抖音、快手有域名校验与通用 / 平台解析逻辑和模拟 HTML 单测，但本机未对其真实商品页做外网联调（页面可能要求登录、验证码或由前端渲染）。找不到可公开读取的商品数据时接口返回明确 422 原因，不猜测、不编造。

### 版本沿革

- **v0.21.0**：默认仅 admin/123456、删登录页快捷登录与预填、旧演示账号一次性归并（保留商品/店铺）、用户可编辑姓名/重置密码/删除（有依赖保护）、新增 Markdown 使用说明；同目录放置 mdview 2.0.45 官网安装包（公示哈希不一致，已记录）。后端 **92 tests / 26 类**、前端 **1759 modules / 8.65 s**、浏览器 E2E **9 / 9**、smoke **8 / 8**；接口 **64**、V1–V9。记录见 [docs/VERIFICATION.md](docs/VERIFICATION.md)，v0.20.0 记录归档为 [docs/VERIFICATION_v0.20.0.md](docs/VERIFICATION_v0.20.0.md)。
- **v0.20.0**：下发商品可「复制本地」为本人 DRAFT 并编辑；新增 `POST /api/products/{id}/copy-local`，不复制任务/上架/同步关系，复制本身不触发微信同步；商品列表改摘要投影 + SKU 聚合 + 页级批量查找，实体加载 1068→18、集合 52→2、中位耗时 70.0→40.5 ms（夹具实测）。后端 **90 tests / 25 类**，前端 **1759 modules / 7.49 s**，E2E **7 / 7**，smoke **8 / 8**，纯文字回归 **4 / 4**；接口 **62**、V1–V9。v0.19.0 记录归档为 [docs/VERIFICATION_v0.19.0.md](docs/VERIFICATION_v0.19.0.md)。
- **v0.19.0**：窗口读取插件新增真实媒体抓取（主图 9、详情图 11、视频 1 保存到 Goods）；helper 只取页面地址数字商品/店铺 ID；新增 WebView 缓存媒体定位、多 MAIN 角色下载重载、本地预览与表单主图/图库/视频映射。后端 **87 tests / 23 类**，前端 **1759 modules / 7.41 s**，真实窗口媒体 UI E2E **4 / 4**，纯文字回归 **4 / 4**；接口仍 61、无迁移。v0.18.0 记录归档为 [docs/VERIFICATION_v0.18.0.md](docs/VERIFICATION_v0.18.0.md)。
- **v0.18.0**：微信文件传输助手→快手小程序窗口读取插件（Windows 桌面，同机手动触发）：本机 PowerShell UI Automation 读取 WMPF「快手短视频」窗口可见文本，归一化标题、券后参考价、店铺、已售/好评、款式数、卖点、发货与商品参数，带入新建表单；不调用快手接口、不读聊天记录/剪贴板、不下载图片/视频、不自动保存。后端 **83 tests / 22 类**，前端 **1759 modules / 7.47 s**，真实窗口 UI E2E **4 / 4**；接口 61 个端点、仍为 V1–V9。记录归档为 [docs/VERIFICATION_v0.18.0.md](docs/VERIFICATION_v0.18.0.md)，v0.17.1 记录归档为 [docs/VERIFICATION_v0.17.1.md](docs/VERIFICATION_v0.17.1.md)。
- **v0.17.1**：微信分享导入新增快手 App 纯文字商品分享本地识别（无网址也能提取标题、参考价、销量/好评提示，不造假素材、不保存口令、零外网）；前端区分本地解析与公开网页读取；接口/数据库不变。后端 **77 tests / 20 类**，前端 **1759 modules / 7.15 s**，隔离 Edge E2E（纯文字）**4 / 4**，安装包已重建。记录归档为 [docs/VERIFICATION_v0.17.1.md](docs/VERIFICATION_v0.17.1.md)。
- **v0.17.0**：独立微信分享导入模块，手动分享文案中公开链接解析与私有小程序卡片前置拒绝；快手/拼多多可用，微信小店预留入口，不新增数据库迁移。后端 **72 tests / 19 类**，前端最终构建 **1759 modules / 5.78 s**，隔离 Edge E2E **7 / 7**。记录归档为 [docs/VERIFICATION_v0.17.0.md](docs/VERIFICATION_v0.17.0.md)，v0.16.0 记录为 [docs/VERIFICATION_v0.16.0.md](docs/VERIFICATION_v0.16.0.md)。
- **v0.16.0**：拼多多复制商品链接读取资料、Goods 下载与表单带入；发布弹窗选择上架平台后按平台拉取启用店铺，在弹窗内补平台专属规格和本次 SKU，确认时先保存再创建异步任务。后端 **62 tests / 18 类**，隔离 Edge E2E **16 / 16**。历史记录见 [docs/VERIFICATION_v0.16.0.md](docs/VERIFICATION_v0.16.0.md)，v0.15.0 记录归档为 [docs/VERIFICATION_v0.15.0.md](docs/VERIFICATION_v0.15.0.md)。
- **v0.15.0**：商品新增独立可空 `listingPlatform`（PostgreSQL / MySQL `V9__product_listing_platform.sql`）；库存商品可不选上架平台，发布时必须已选择且只向匹配平台的店铺建任务，不匹配店铺明确跳过。`sourcePlatform` 语义保持不变。后端 **61 tests / 18 类**，隔离 Edge E2E **14 / 14**。记录见 [v0.15.0 归档](docs/VERIFICATION_v0.15.0.md)。
- **v0.14.0**：拼多多关键词查询改为服务端读取指定移动网页版搜索页 `search_result.html` 首屏 SSR `window.rawData`，移除 DDK 客户端与旧搜索配置；需私密 `APP_PINDUODUO_H5_COOKIE`，缺会话/验证页明确提示，不破解验证码。后端 **59 tests / 17 类**。记录见 [v0.14.0 归档](docs/VERIFICATION_v0.14.0.md)。
- **v0.13.1**：拼多多关键词候选 `sourceUrl`、渠道状态 `storefrontUrl` 与前端入口统一为用户指定的拼多多门户 URL；可匿名打开该入口，但关键词结果仍由官方开放平台 API 提供并仍需真实凭据，不抓取登录页、不虚构商品。核心验证仍 **58 tests / 17 类 / 1756 modules**，默认运行 smoke **10/10**。历史记录见 [docs/VERIFICATION_v0.13.1.md](docs/VERIFICATION_v0.13.1.md)，v0.13.0 记录归档为 [docs/VERIFICATION_v0.13.0.md](docs/VERIFICATION_v0.13.0.md)。
- **v0.13.0**：微信商品同步新增持久化 outbox、后台 worker、失败自动重试与人工重试、脱敏状态面板；新建商品校验自动汇总并滚动聚焦到首个问题、修正后实时移动；新增搜索渠道凭据诊断端点；Goods 下载支持同目录去重与并发许可控制。V8 迁移只新增同步任务表，已有业务数据与接口兼容。记录见 [docs/VERIFICATION_v0.13.0.md](docs/VERIFICATION_v0.13.0.md)，v0.12.0 记录归档为 [docs/VERIFICATION_v0.12.0.md](docs/VERIFICATION_v0.12.0.md)。
- **v0.12.0**：关键词候选来源链接改为快手 / 拼多多商城主页（目录哈希使用内部来源身份，避免同标题/同首页碰撞）；启用 Spring 响应压缩、SKU 批量加载、用户与组织显示名轻量投影、网络被动刷新 5 秒节流、后端搜索 HTTP 公共边界；前端收件箱角标共享刷新、隐藏标签页不轮询、批量保存后只刷新一次列表。完成全项目性能与模块化审计，见 [docs/PERFORMANCE_AUDIT.md](docs/PERFORMANCE_AUDIT.md)。
- **v0.11.0**：采集弹窗新增关键词查找（快手小店、拼多多）、游标/页码翻页、最多 30 件跨页多选、批量保存 Goods 素材并逐件带入新建表单；未自动保存、发布或绕过校验。仅以本地契约桩验收，真实开放平台未联调。记录归档为 [docs/VERIFICATION_v0.11.0.md](docs/VERIFICATION_v0.11.0.md)。
- **v0.9.0**：新增微信小店商品资料（`wechatInfo`，V7）与官方商品同步：有稳定版凭据的启用中 WECHAT 店铺，新建 / 修改 / 删除商品会同步微信草稿或远端商品，发布 / 下架任务使用 `listing` / `delisting`；仅用本地契约桩验收，抖音 / 快手不变。其验证记录归档为 [docs/VERIFICATION_v0.9.0.md](docs/VERIFICATION_v0.9.0.md)，v0.10.0 / v0.10.1 的记录归档为 [docs/VERIFICATION_v0.10.1.md](docs/VERIFICATION_v0.10.1.md)，v0.11 / v0.12 / v0.13.0 归档为 [VERIFICATION_v0.11.0.md](docs/VERIFICATION_v0.11.0.md) / [VERIFICATION_v0.12.0.md](docs/VERIFICATION_v0.12.0.md) / [VERIFICATION_v0.13.0.md](docs/VERIFICATION_v0.13.0.md)，v0.14.0 / v0.15.0 记录见 [docs/VERIFICATION.md](docs/VERIFICATION.md) 及 [v0.14.0 归档](docs/VERIFICATION_v0.14.0.md)，v0.13.1 记录归档为 [docs/VERIFICATION_v0.13.1.md](docs/VERIFICATION_v0.13.1.md)。
- **v0.8.0**：PW-LAN 局域网协作（独立认证助手、mTLS 1.3、网络账号登录、签名隔离收件箱）。当日在 v0.8.0 上修复微信 `stable_token` 检测 HTTP 412：真实微信网关拒绝无 `Content-Length` 的 chunked POST；改用 JDK `HttpClient`（HTTP/1.1）发送固定长度 `byte[]` 并补回归夹具，37 tests 通过，真实网关用非真实测试凭据返回业务错误 `40013`。详见 [docs/VERIFICATION_v0.8.0.md](docs/VERIFICATION_v0.8.0.md)。
- **v0.7.0**：热门采集改为三平台官方商城主页入口 + 复制官方公开商品链接解析（`/api/hot-products/portals`、`/api/hot-products/resolve-link`）；旧第三方实时榜单 / OKDATA feed 与回退逻辑已移除。
- **v0.6.0**：微信小店稳定版接口凭据 `stable_token` 格式校验、真实检测与 AES-256-GCM 加密保存；不保存时检测失败明确提示，API / 日志不回显 AppSecret 与 token。未配置真实凭据的微信店铺仍显示「API 未接入」。
- **v0.5.0**：接口一览仅管理员可见（菜单 + 路由守卫）；店铺下发绑定 `POST /api/shop-distributions`，接收人可将绑定店铺作为发布 / 下架目标但不能编辑原店铺。
- **v0.4.0**：商品资料增强（上架名称、上架数量、库存代码、多图、宣传视频、平台规格）；图片 / 视频本地上传；AI 素材工坊（DEMO 默认，图片可配 OpenAI 兼容接口）；mock 发布消息带平台规格。
- **v0.2.0**：管理员单独设立；主管 → 组长 → 组员只能由直属上级逐级开户（无注册入口）；数据范围沿汇报链；商品可下发给下辖成员，接收人可查看 / 发布但不可编辑删除。

## 1. 访问入口

| 入口 | 地址 | 说明 |
| --- | --- | --- |
| 管理后台（开发） | <http://localhost:5173> | Vite dev server，`/api` 代理到本机 8080 |
| 后端 API | <http://localhost:8080/api> | 健康检查 <http://localhost:8080/actuator/health> |
| Swagger UI | <http://localhost:8080/swagger-ui.html> | 点 Authorize 填登录返回的 `accessToken` |
| 局域网模式首次设置 | <http://localhost:5173/setup> | 仅 `APP_NETWORK_ENABLED=true` 且认证助手可用时开放；默认单机访问会回到工作概览 |
| 全容器栈（历史镜像） | <http://localhost:8088> | 四容器；**本机 8088 目前仍是 v0.4.0 旧构建**，未用 v0.8.0 及以后版本重建 |

本轮 v0.20.0 的最终构建产物是 `backend/target/product-warehouse-backend-0.20.0.jar`（**69,288,612 字节**，2026-12-26 19:46:40，SHA-256 `068b90334926b4492075b23607c4001aa2a301a56f3ca22f2be2e7a74dc02fb1`），前端生产构建为 `frontend/dist/`（1759 modules，7.49 s）。默认 `一键启动.exe -NoBrowser -NoPause` 于 19:55:24 → 19:55:39 启动成功（14 秒；后端 PID 10784、前端 PID 1792），`health=UP`、`app.version=0.20.0`、前端 200；`runtime-v020-smoke.json` **8/8**。隔离测试库 + Edge headless 本地副本 E2E **7 / 7，browserErrors=0**（member 看到上级下发只读行 → 确认复制 → 自动打开带入内容的编辑表单 → 改标题保存；原商品版本/标题/价格不变；清理残留 0）；旧纯文字分享 UI 回归 **4 / 4**。后端 **90 tests / 25 类**全通过；性能夹具：实体加载 1068→18、集合 52→2、中位耗时 70.0→40.5 ms。安装包 `ProductWarehouse-Setup-0.20.0.exe` **118,792,538 字节**，SHA-256 `f0aca4a7ce2c728a6fc5d5d842e7cac0e1c881304a19263947da1b2c9c751b21`，未重复安装交互验收。默认库只读 smoke，未写入测试商品；E2E 的微信同步边界见 §10 与 [docs/VERIFICATION.md](docs/VERIFICATION.md)。日常在默认宿主入口启动，推荐直接双击根目录的 `一键启动.exe`（见 §4「一键启动」）。

历史（v0.19.0）的构建产物为 `backend/target/product-warehouse-backend-0.19.0.jar`（69,282,922 字节，2026-12-26 19:01:39，SHA-256 `4a3c86655b5b4414223c3e94fc5fcdf2faebf2e909757f90eff1e8c066812e9d`），真实窗口媒体 E2E 4/4、Goods 21 个真实文件等证据保留在 [docs/VERIFICATION_v0.19.0.md](docs/VERIFICATION_v0.19.0.md) 与 [docs/WECHAT_KUAISHOU_WINDOW_PLUGIN.md](docs/WECHAT_KUAISHOU_WINDOW_PLUGIN.md)。

### 界面截图（Edge headless，1440×900，docs/screenshots）

| 登录页已删除快捷登录、输入为空（v0.21.0） | 仅 admin、管理员行受保护（v0.21.0） |
| --- | --- |
| ![v0.21.0 登录页无快捷登录](docs/screenshots/v0.21.0-login-no-quick-login.png) | ![v0.21.0 人员管理仅 admin](docs/screenshots/v0.21.0-users-admin-only.png) |

| 人员管理编辑成员弹窗：姓名 + 可选重置密码（v0.21.0） | 删除临时主管后恢复仅 admin（v0.21.0） |
| --- | --- |
| ![v0.21.0 编辑成员弹窗](docs/screenshots/v0.21.0-user-edit-dialog.png) | ![v0.21.0 清理后仅 admin](docs/screenshots/v0.21.0-users-after-cleanup.png) |

| 上级下发行新增「复制本地」入口（v0.20.0） | 确认后自动打开副本的编辑表单（v0.20.0） |
| --- | --- |
| ![上级下发商品的复制本地入口](docs/screenshots/v0.20.0-local-copy-entry.png) | ![复制为本地草稿后自动打开的编辑表单](docs/screenshots/v0.20.0-local-copy-edit.png) |

| 保存本地副本后列表（v0.20.0） |
| --- |
| ![保存本地副本后的列表](docs/screenshots/v0.20.0-local-copy-edited.png) |

| 真实窗口读取并下载媒体：本地主图预览与 Goods 统计（v0.19.0） | 应用后的新建表单：主图预览 + 宣传视频播放器（v0.19.0） |
| --- | --- |
| ![微信小程序窗口读取结果（含主图预览与 Goods 下载统计）](docs/screenshots/v0.19.0-ks-window-result.png) | ![窗口读取结果带入新建表单（含主图和视频）](docs/screenshots/v0.19.0-ks-window-form.png) |

| 微信文件传输助手里的真实快手商品卡片（v0.18.0） | 点开后：微信「快手短视频」小程序商品详情（v0.18.0） |
| --- | --- |
| ![微信文件传输助手快手商品卡片](docs/screenshots/v0.18.0-wechat-file-transfer-assistant.png) | ![快手短视频小程序商品详情](docs/screenshots/v0.18.0-wechat-ks-miniprogram.png) |
| **从真实窗口读取结果（v0.18.0）** | **应用到新建商品表单（v0.18.0）** |
| ![微信小程序窗口读取结果](docs/screenshots/v0.18.0-ks-window-result.png) | ![窗口读取结果带入新建表单](docs/screenshots/v0.18.0-ks-window-form.png) |

| 快手纯文字分享识别结果（v0.17.1） | 应用到新建商品表单（v0.17.1） |
| --- | --- |
| ![微信分享导入：快手纯文字解析结果](docs/screenshots/v0.17.1-ks-plaintext-result.png) | ![微信分享导入：纯文字结果带入新建表单](docs/screenshots/v0.17.1-ks-plaintext-form.png) |
| **本地解析：只提取文案实际字段，不伪造素材、不展示口令** | **隔离 Edge E2E：4 / 4，浏览器错误 0** |

| 微信私有小程序卡片：说明边界与公开链接指引（v0.17.0） | 拼多多分享文案读取与 Goods 下载（v0.17.0） |
| --- | --- |
| ![微信分享导入私有卡片指引](docs/screenshots/v0.17-share-private-card.png) | ![微信分享导入 PDD 读取结果](docs/screenshots/v0.17-share-import-pdd.png) |
| **应用到新建商品表单：带入标题、资料、本地图片与视频（v0.17.0）** | **隔离契约桩 E2E：7 / 7，浏览器错误 0** |
| ![分享导入应用到新建表单](docs/screenshots/v0.17-share-applied-form.png) | 未真实线上验收，详见 [验证报告](docs/VERIFICATION.md) |

| 拼多多复制链接读取与 Goods 素材（v0.16.0） | 带入新建商品表单（v0.16.0） |
| --- | --- |
| ![拼多多商品链接解析结果与 Goods 下载](docs/screenshots/v0.16-pdd-link-result.png) | ![拼多多采集带入新建商品表单](docs/screenshots/v0.16-pdd-form.png) |
| **上架弹窗选择平台、拉取店铺并填写规格/SKU** | **确认后保存上架资料并创建任务** |
| ![发布弹窗内填写上架平台规格与 SKU](docs/screenshots/v0.16-publish-target-configured.png) | ![发布弹窗创建任务结果](docs/screenshots/v0.16-publish-target-result.png) |

### v0.13.0 基线界面截图（历史，保留）

| 新建商品自动定位 SKU 错误并高亮聚焦（v0.13.0） | 微信同步失败：任务尝试次数、原因与重试（v0.13.0） |
| --- | --- |
| ![新建商品错误自动定位](docs/screenshots/v0.13-validation-locate.png) | ![微信同步失败及重试面板](docs/screenshots/v0.13-sync-failed.png) |
| **微信同步成功与任务状态** | **v0.13.0 浏览器验收：基础回归 26 / 26 + 新增功能 12 / 12** |
| ![微信同步成功](docs/screenshots/v0.13-sync-synced.png) | 见[验证记录](docs/VERIFICATION.md)；真实开放平台线上仍未验收 |

![v0.13.1 拼多多关键词查找的指定商城入口](docs/screenshots/v0.13.1-pdd-entry-before-search.png)

### v0.12.0 基线界面截图（历史，保留）

| 快手小店关键词查找（v0.12.0，来源链接为商城主页） | 批量采集带入新建表单（v0.12.0） |
| --- | --- |
| ![快手关键词查找 v0.12](docs/screenshots/v0.12-ks-search.png) | ![快手批量带入 v0.12](docs/screenshots/v0.12-ks-batch-form.png) |
| **拼多多关键词查找（v0.12.0）** | **v0.12.0 历史浏览器流程：26 / 26 检查通过** |
| ![拼多多关键词查找 v0.12](docs/screenshots/v0.12-pdd-search.png) | 历史记录见[验证归档](docs/VERIFICATION_v0.12.0.md) |

### v0.11.0 基线界面截图（历史，保留）

| 快手小店关键词查找（v0.11.0，本地契约桩） | 跨页加载更多与已选保留 |
| --- | --- |
| ![快手关键词查找](docs/screenshots/v0.11-ks-search.png) | ![快手跨页结果](docs/screenshots/v0.11-ks-paginated.png) |
| **批量采集后带入新建商品表单（第 1 / 2 件）** | **保存首件后自动载入第 2 / 2 件** |
| ![快手批量带入首件](docs/screenshots/v0.11-ks-batch-form.png) | ![自动载入下一件](docs/screenshots/v0.11-ks-batch-next.png) |
| **拼多多关键词查找（64 位 ID 字符串）** | **跨商品多选，显示参考价 / 原价 / 佣金率** |
| ![拼多多关键词查找](docs/screenshots/v0.11-pdd-search.png) | ![拼多多多选](docs/screenshots/v0.11-pdd-selected.png) |
| **拼多多批量带入：Goods 图与本地 MP4** | **退出批次：已保存保留，其余不计为已创建** |
| ![拼多多批量表单](docs/screenshots/v0.11-pdd-batch-form.png) | ![拼多多自动下一件](docs/screenshots/v0.11-pdd-batch-next.png) |
| **编辑既有商品时关键词查找只提示、不覆盖** | **v0.10.x 基线：微信规则、模板与 Goods（保留）** |
| ![编辑态保护](docs/screenshots/v0.11-edit-guard.png) | 见下方截图与 [v0.10 验证归档](docs/VERIFICATION_v0.10.1.md)；真实微信 / 开放平台线上均未验收 |

### v0.10.x 基线界面截图（保留）

| 采集结果：Goods 已保存目录与图片 / 视频数量（v0.10.0） | 从实时账号资料选择类目与模板 |
| --- | --- |
| ![Goods 采集结果](docs/screenshots/v0.10-goods-result.png) | ![实时账号资料](docs/screenshots/v0.10-wechat-catalog.png) |
| **按类目规则显示必填 / 选填、选项与单位** | **运费模板、售后地址与账号售后内容** |
| ![动态类目规则](docs/screenshots/v0.10-wechat-rule.png) | ![账号物流与售后](docs/screenshots/v0.10-wechat-shipping-aftersale.png) |
| **编辑已有微信商品：账号锁定、规则回显** | **v0.9.0 基线：微信字段与同步截图** |
| ![编辑态回显与锁定账号](docs/screenshots/v0.10-wechat-edit-locked.png) | 见 [docs/VERIFICATION.md](docs/VERIFICATION.md) 与旧版截图；真实微信未验收 |

下方为 v0.8.0 与更早版本的界面。

| 局域网首次设置（v0.8.0） | 网络账号目录填入登录页 |
| --- | --- |
| ![局域网首次设置](docs/screenshots/lan-setup-init.png) | ![网络账号登录](docs/screenshots/lan-login.png) |
| **两个已信任节点与管理员控制台** | **选择商品并发送到目标设备（隔离收件箱）** |
| ![网络与设备](docs/screenshots/lan-network-two-nodes.png) | ![发送到设备](docs/screenshots/lan-send-dialog.png) |
| **发送成功：等待对方确认，不直接入库** | **接收方隔离收件箱：确认导入为草稿** |
| ![发送成功](docs/screenshots/lan-send-success.png) | ![确认导入收件包](docs/screenshots/lan-inbox-confirm.png) |
| **导入完成后的收件箱** | **接收方商品仓库出现本地草稿副本** |
| ![导入完成](docs/screenshots/lan-inbox-imported.png) | ![成员商品仓库](docs/screenshots/lan-node-b-products.png) |
| 官方商城选品入口（v0.7.0） | 微信小店官方商品链接解析（真实公开页） |
| --- | --- |
| ![官方商城主页入口](docs/screenshots/hot-collect-portals.png) | ![解析结果](docs/screenshots/hot-collect-resolved.png) |
| **非官方链接拒绝提示** | **解析结果映射到新建商品表单** |
| ![非官方链接](docs/screenshots/hot-collect-rejected.png) | ![映射到表单](docs/screenshots/hot-collect-applied.png) |
| **店铺管理（v0.7.0）** | **微信小店 stable_token 凭据编辑** |
| ![店铺管理](docs/screenshots/shops.png) | ![凭据编辑](docs/screenshots/shop-wechat-edit.png) |
| **接口一览（仅管理员，当前界面见 54 端点）** | **人员管理（逐级开户）** |
| ![接口一览](docs/screenshots/api-list.png) | ![人员管理](docs/screenshots/users.png) |
| **接口一览 · 局域网协作 13 条** | **网络与设备：两节点与目录** |
| ![接口一览网络分组](docs/screenshots/api-list-network.png) | ![网络与设备](docs/screenshots/lan-network-two-nodes.png) |
| **商品仓库（含下发、官方商城采集）** | **工作概览** |
| ![商品仓库](docs/screenshots/products.png) | ![工作概览](docs/screenshots/dashboard.png) |
| **店铺下发对话框** | **组员收到的绑定店铺** |
| ![店铺下发](docs/screenshots/shop-distribution-dialog.png) | ![绑定店铺](docs/screenshots/shops-member-bound.png) |
| **登录页** | **发布任务** |
| ![登录页](docs/screenshots/login.png) | ![发布任务](docs/screenshots/tasks.png) |

更多历史截图（AI 素材工坊、商品表单、下发结果、发布绑定店铺等）保留在 `docs/screenshots/`。v0.8.0 的局域网建立、邀请入网、发送清单、隔离收件与草稿导入截图见 §1 的 PW-LAN 表格；这些是本机回环双节点实测，不是设计稿。

## 2. 已实现能力

- **认证与逐级开户**：BCrypt 密码、HS256 JWT（默认 8 小时）；每次请求实时加载状态与权限；停用立即生效。角色链 `ADMIN → SUPERVISOR → TEAM_LEAD → MEMBER`，只能由直属上级创建下一级，目标角色由后端推导，**没有自助注册接口**。`GET /api/users`、`POST /api/users`、`PATCH /api/users/{id}/status`；停用级联下级，不能停用自己或管理员。
- **RBAC 与汇报链数据范围**：15 个权限码；`ALL / TEAM_SUBTREE / SELF` 决定可见的 userId 集合，商品 / 店铺 / 任务按 `ownerId` 过滤；组织树用于归属展示。不可见资源按 404 处理，越权写操作返回 403。
- **接口一览仅 ADMIN**：左侧菜单不给其他角色显示「接口一览」，直接访问 `/api-list` 也会被路由守卫重定向到工作概览；该限制按角色而非权限码控制，后端无独立 API 列表接口。
- **商品下发**：`POST /api/distributions`（`product:distribute`）把商品下发给下辖 ACTIVE 成员，返回 `created[] + skipped[]`；不复制商品。接收人列表带 `distributed/manageable/distributedByName`，可查看并发布 / 下架到自店，不可编辑 / 删除原商品，可继续向下转发。
- **店铺下发与员工绑定**：`POST /api/shop-distributions`（`shop:distribute`）请求 `{shopIds, recipientIds, note}`；只能下发自己可见且可管理的店铺给下辖 ACTIVE 非管理员成员，跳过无效 / 已可直接管理 / 重复项。接收人在店铺管理看到「上级下发」徽标，只读且可用于自己有权限商品的发布 / 下架目标，不可编辑 / 删除原店铺。
- **商品仓库**：多 SKU、自动编号、分类 / 品牌 / 关键词 / 状态筛选、分页、乐观锁、删除保护；字段含仓库标题、上架名称 `listingTitle`、上架数量 `listingQuantity`、库存代码 `stockCode`、派生库存合计 `stockQuantity`、图集 `images`、宣传视频 `promoVideoUrl`、属性 JSON、分平台规格 `platformSpecs`，独立可空的上架平台 `listingPlatform`（v0.15；仅库存可留空，v0.16 起可在发布弹窗选择平台并补上架规格/SKU）以及微信小店专用资料 `wechatInfo`（v0.10 另含所选账号、销售属性与类目额外服务）。
- **微信小店商品资料与官方同步（v0.10.0）**：选已配置并启用的微信账号，实时读取类目树、类目属性规则、运费模板、地址、账号已有商品售后文本；商品参数 / 销售属性按规则显示必填、选填、条件必填、单选 / 多选、整数、小数与单位，更多设置从账号选项选择并写入当前商品。SKU 行保留条码与规格图，SKU 同名属性覆盖商品级销售属性默认值。对**已保存稳定版凭据且启用**的 WECHAT 店铺：新建同步官方 `add` 草稿，编辑同步覆盖 `update`（保留远端 SKU ID），删除先 `delete` 再删除本地；发布任务用 `listing=1` 提交审核、下架用 `delisting`，审核中按官方接口需要先撤回。商品级宣传视频可为本机 / Goods MP4，同步前分片上传并轮询临时 `video_url`（不落库该临时地址）；GIF 仅将首帧转 PNG 上传，不修改 Goods 原件。已绑定账号且有真实微信 listing 的商品不能直接改绑另一账号；未绑定账号的旧数据保留多店 fan-out。抖音 / 快手仍为 MOCK。**仅本地契约桩 / 隔离库验收，真实微信未验收**；细节见上方 v0.10.0 与 v0.9.0 说明。
- **媒体上传与 AI 素材**：`POST /api/media/upload` 校验文件头魔数（图片 png/jpg/gif/webp ≤10MB，视频 mp4/webm ≤200MB），本地存储 `APP_MEDIA_STORAGE_DIR`；`POST /api/media/ai/generate` 默认 DEMO（SVG 海报 / 内置短片），配 `APP_AI_API_KEY` 后图片可调用 OpenAI 兼容接口，真实视频生成预留。演示素材由服务端生成，仅供演示。
- **官方商城商品采集（v0.11.0 增强）**：`GET /api/hot-products/portals`、`POST /api/hot-products/resolve-link` 保留；v0.11 新增 `POST /api/hot-products/search` 与 `POST /api/hot-products/search/collect`，支持快手 / 拼多多关键词查找、会话内跨页勾选（最多 30 件）并下载真实返回的图片 / 视频到每个候选独立 `Goods/` 目录。前端 `HotCollectDialog.vue` 提供「官方链接采集 / 关键词查找」双模式，`HotSearchPanel.vue` 负责关键词与候选勾选；批量采集成功逐件带入新建表单，保存后自动下一件，退出/跳过不伪造已保存记录。公开链接单件采集仍可在新建或编辑当前商品时带入，编辑仅替换当前宣传素材、不覆盖 SKU / 类目属性，也不允许关键词批量覆盖编辑中商品。后端 `HotProductLinkService`、`OfficialProductParser`、`GoodsMediaService`、`KuaishouProductSearchClient`、`PinduoduoProductSearchClient`、`ProductKeywordSearchService`、`OfficialMallCatalog`。v0.14 拼多多改读移动网页版首屏 SSR 并需服务端会话 `APP_PINDUODUO_H5_COOKIE`；真实登录 Chrome 已人工核验字段，默认后端未配置有效会话。快手仍为开放平台 API 契约桩，未用真实凭据验收。详见 [docs/HOT_RANKING.md](docs/HOT_RANKING.md) 与 [docs/API_LIST.md](docs/API_LIST.md) §12.3.3 / §12.9。
- **店铺管理与微信 stable_token 凭据**：三平台店铺登记、启停、平台店铺 ID 唯一、删除保护；微信小店编辑可填 AppID / AppSecret，`POST /api/shops/wechat-credential/check` 检测不落库；保存后 AES-256-GCM 加密存 `shop_wechat_credential`，接口只回显安全元数据，不回显 AppSecret / access_token。已保存凭据的启用中微信店铺使用当前官方商品同步；未配置凭据的店铺仍走 MOCK。stable_token 客户端使用 JDK `HttpClient`（HTTP/1.1）与固定 `Content-Length`，修复了真实微信网关对 chunked JSON 返回 HTTP 412 的问题；详见 [v0.8.0 验收归档](docs/VERIFICATION_v0.8.0.md) 与当前 [VERIFICATION.md](docs/VERIFICATION.md)。
- **上下架异步任务**：数据库队列 + 定时 Worker；进行中任务去重、每店每日配额（默认 100）、失败重试（默认 3 次尝试 + 5 秒线性退避）、人工重试；`ProductListing` 维护上下架状态、官方远端 ID / SKU 映射 / 同步时间与错误；已配置凭据的 WECHAT 走官方 `listing` / `delisting`，未配置 WECHAT 及抖音 / 快手仍为 mock 发布消息。
- **PW-LAN 局域网协作（v0.8.0，可选，默认关闭）**：独立认证助手 [`auth-agent`](auth-agent/pom.xml)（mTLS 1.3、节点证书、一次性邀请码、设备信任、账号目录、短时登录断言、按哈希校验的隔离收件包）；后端 `network` 包与 `/api/network/*`；前端首次设置、网络与设备、收到的商品、发送到设备弹窗。原单机登录、商品、下发、发布流程不变。细节与限制见上方 v0.8.0 新增及 [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md)、[docs/VERIFICATION.md](docs/VERIFICATION.md)。
- **工作概览与工程化**：按可见范围聚合统计；Flyway V1–V9 双数据库脚本（v0.13 新增 V8 微信同步 outbox，v0.15 新增 V9 可空 `listing_platform`；PostgreSQL 已实测，MySQL 脚本未实机回归）；Dockerfile ×2（旧 v0.4.0 镜像）、Nginx、PowerShell 脚本、Swagger、后端 **62 tests**（18 类）+ 认证助手 2 tests（本轮未重跑）、生产构建与隔离 Edge E2E。

### 尚未实现 / 预留

| 项目 | 状态 |
| --- | --- |
| 微信小店官方商品接口 / 抖音快手真实发布 | 微信小店已实现商品 `add/update/delete/listing/delisting` 与图片上传、审核中撤回重试，并通过本地契约桩验证；未用真实凭据与真实微信线上验收，审核结果 / 线上生效以微信为准。抖音、快手未接入真实发布，仍为 mock；订单与平台库存实时同步未实现 |
| 抖音 / 快手真实商品页外网解析 | 已实现官方域名校验、通用 / 平台解析与单测夹具；未对真实抖音 / 快手页面联调。页面若要求登录、验证码或纯客户端渲染会返回明确 422 |
| 快手 / 拼多多关键词查找线上可用性 | v0.11.0 已提供官方开放平台适配、签名、分页与批量采集，仅用本地契约桩验收；需服务端配置开放平台凭据 / 权限，真实线上未联调。拼多多仅用于选品带入，不提供发布适配器 |
| 官方热榜 / OKDATA 实时榜单 | v0.7.0 已按用户要求移除，不再提供「热门榜单」接口、轮询、聚合或第三方数据源 |
| 真实 AI 视频 / 以图搜图 / 视频理解 | 预留；当前真实图片仅可选 OpenAI 兼容接口，视频 DEMO |
| USB 加密狗 / 自加密、GitHub CI | 按约定预留，无代码依赖 |
| 角色权限配置 UI、重置密码、换绑上级、撤回下发、消息通知 | 未实现；下发即时生效，无撤回 / 通知 |
| MySQL 8 实机运行 | 仅备 V1–V8 等价脚本，未实机验证 |
| 第二台物理机 / 真实局域网部署 | v0.8.0 的 PW-LAN 已在本机回环上以两套独立节点、独立数据库、独立认证助手实测；没有在第二台物理机、真实无线 / 有线网卡、防火墙、跨网段环境验收。不提供自动发现、NAT 穿透、安装器 / 自启动、持续多主同步、跨节点撤回或账号远程改密 |
| 局域网运维增强 | 认证助手目前需手动启动（非 Windows 服务）；设备移除 / 吊销、邀请码撤销、节点迁移及冲突合并策略尚未提供；备份仅由部署者自行负责数据库与助手数据目录 |
| v0.8.0 / v0.9.0 容器镜像与局域网脚本 | 未重建 Docker 镜像；本机 8088 仍是历史 v0.4.0，不能视作当前版本；根目录的 `一键启动.exe` 只用于**默认单机开发模式**，不会启动 PW-LAN 认证助手或第二个节点；仓库暂未附一键启动双节点脚本，§4.3 给出手动启动方式 |

## 3. 技术栈与目录

- 后端：Java 21、Spring Boot 3.5.16 单模块、Spring Security、Spring Data JPA / Specification、Flyway、Actuator、springdoc-openapi、Lombok、Maven 3.9+。
- 局域网认证助手：独立 Maven 模块 [`auth-agent`](auth-agent/pom.xml)（`pw-auth-agent` 1.0.0），Java 21 `HttpsServer` + mTLS 1.3、BouncyCastle 1.81 本地 CA / 节点证书、Jackson 2.21、Maven Shade；默认控制口仅回环 `127.0.0.1`，节点端口监听网卡供局域网设备互连。
- 数据库 / 缓存：PostgreSQL 16（默认，宿主通过 Docker 端口 `15432`）、MySQL 8 兼容脚本、Redis 7（随容器启动但应用不依赖）。
- 前端：Vue 3.5.48、TypeScript 5.9.3、Vite 7.3.8、Vue Router 4、Pinia 3、Element Plus 2.14.10、Axios、pnpm 12.30.1。
- 部署：Docker Compose（项目 `management-system`）、Nginx 1.27、Temurin 21 JRE、命名卷 `ms_pgdata / ms_redisdata / ms_media`。

```
E:\DSH WorkState\Management Syetem
├─ backend/  Spring Boot 单模块 com.productwarehouse（0.19.0）
│  ├─ src/main/java/com/productwarehouse/{common,config,security,identity,organization,product,distribution,shop,publish,dashboard,media,platform,network,shareimport}
│  ├─ src/main/java/com/productwarehouse/network/{agent,api,entity,repository,service}
│  ├─ src/main/java/com/productwarehouse/platform/wechat/  stable_token 客户端、WeChatAccessTokenProvider、WeChatProductApiClient、WeChatProductSyncService、WeChatAccountCatalogService
│  ├─ src/main/java/com/productwarehouse/media/service/  SearchApiHttp、快手 / 拼多多搜索客户端、ProductKeywordSearchService、GoodsMediaService
│  ├─ src/main/resources/application.yml、db/migration/{postgresql,mysql}/V1..V9、static/media
│  ├─ src/test/java/...  23 个测试类（87 tests，含 ProductListingPlatformIntegrationTest、WechatSyncOutboxIntegrationTest、GoodsMediaDownloadConcurrencyTest、HotSearchIntegrationTest、shareimport/ShareImportServiceTest、KuaishouPlainTextShareParserTest、KuaishouWindowCaptureParserTest、WechatKuaishouWindowCaptureServiceTest、WechatWebViewCacheMediaLocatorTest）
│  └─ Dockerfile、pom.xml（0.19.0）
├─ auth-agent/  PW-LAN 本机认证助手（1.0.0；无数据库，数据目录保存 CA/证书/信任设备/目录/收件箱）
│  ├─ src/main/java/com/productwarehouse/agent/{AgentMain,AgentServer,AgentStore,Crypto,Models,AgentException,PeerClient}
│  ├─ src/test/java/.../LanAgentIntegrationTest（2 tests）
│  └─ pom.xml、target/pw-auth-agent.jar（Maven Shade 可执行 jar）
├─ frontend/ Vue 3 + Vite
│  ├─ src/{api,stores,router,layout,views,components,utils,data,styles}
│  ├─ src/components/{AiGenerateDialog,HotCollectDialog,HotSearchPanel,SendProductsDialog,WechatProductFields}.vue
│  └─ Dockerfile、nginx.conf、package.json、vite.config.ts
├─ tools/wechat-kuaishou-reader/  Windows UI Automation 读取助手（只读微信 WMPF 小程序窗口文本；安装版打入 app/tools/）
├─ docs/{ARCHITECTURE,API_LIST,HOT_RANKING,VERIFICATION,OPEN_SOURCE_SOURCING_RESEARCH,PERFORMANCE_AUDIT,LAN_INTERACTION_SYSTEM_DESIGN}.md、screenshots/（含 v0.16.0 当前截图与历史版本截图）
├─ Goods/  v0.10 起采集素材（运行时生成；含每来源独立目录与主图 / 详情图 / 视频，已加忽略规则）
├─ scripts/、logs/、docker-compose.yml、.env、.env.example、README.md
```

## 4. 快速开始

### 一键启动（Windows，推荐）

双击项目根目录的 **`一键启动.exe`**。不需要管理员权限；它会自动完成下面三件事，然后打开默认浏览器进入 <http://127.0.0.1:5173/>：

1. 刷新 PATH 并读取项目根目录 `.env`，通过 `scripts/start-infra.ps1` 启动 / 检查 PostgreSQL 与 Redis（Docker Compose 只操作 `postgres`、`redis` 两个服务）。
2. 用已构建的 `backend/target/product-warehouse-backend-0.19.0.jar` 启动后端（`java.exe` 隐藏运行，控制台输出写到日志）；若 jar 缺失，会尝试用 Maven 自动打包（跳过测试）。
3. 检查 `frontend/node_modules`（缺少依赖时尝试 `pnpm install --frozen-lockfile`），再用 Node 直接启动 Vite 开发服务器（`127.0.0.1:5173`），等后端与前端都就绪后才提示成功。

启动窗口会显示每一步进度；看到「启动成功」和系统地址后可以关闭窗口，**关闭窗口不会停止后台服务**。同一版本的后端 / 前端已经在运行时，再次双击会直接复用（约 1 秒），不会重复启动进程。

```powershell
# 不自动打开浏览器（适合脚本 / 远程桌面）
.\一键启动.exe -NoBrowser

# 停止由启动器启动的后端与前端（PostgreSQL / Redis 保持运行）
.\一键启动.exe -Stop

# 不等待“按任意键关闭”，适合批处理 / CI 调用
.\一键启动.exe -NoBrowser -NoPause
```

- **停止与安全**：`-Stop` 只结束记录了 PID 且命令行确认为本项目后端 jar / Vite 的进程，不会结束占用端口的其它程序，也不会停止数据库；PID 文件在 `logs\one-click\backend.pid`、`frontend.pid`。
- **日志与排障**：启动过程写入 `logs\one-click\launcher.log`，后端 / 前端标准输出与错误分别是 `backend.out.log`、`backend.err.log`、`frontend.out.log`、`frontend.err.log`。如果端口被其他程序占用、已有服务版本与项目 `pom.xml` 不一致，或依赖缺失，启动器会显示具体原因并退出；此时可先看日志与提示。若启动过程中检查失败，启动器会回收**本次由它启动**的进程。
- **前提与重建**：目标机器需已安装 JDK 21、Node.js ≥ 20.19、pnpm、Docker（本机 Docker 位于 WSL `UbuntuDev`，启动器沿用现有 `scripts/start-infra.ps1` 的探测与保活），并保留仓库的 `frontend`、`backend`、`scripts` 目录。修改启动器 C# 源码后可执行 `powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\build-launcher.ps1` 重新编译根目录 exe（只依赖 Windows 自带 .NET Framework `csc.exe`）。源码在 `launcher\OneClickLauncher.cs`，实际流程在 `scripts\one-click-start.ps1`。
- **范围**：这是本地单机开发启动器（前台 Vite 开发服务器 + 预构建后端 jar），不是生产部署器；不启动认证助手、不配置局域网节点、不操作旧容器镜像。`.env` 若自定义 `SERVER_PORT`，后端与 Vite 代理会跟随，但 Vite 固定使用 5173；`APP_NETWORK_ENABLED` 等高级模式仍按 §4.3 手动启动。启动器日志目录已加入 `.gitignore`。

### 4.1 环境要求

- JDK 21（本机 `E:\JDK\Java 21`，JDK 环境变量已设置）
- Maven 3.9+（本机 `D:\dev-tools\apache-maven-3.9.16`）
- Node.js ≥ 20.19（本机 26.x）+ 全局 pnpm 12.30.1
- Docker + Docker Compose v2（本机运行于 WSL `UbuntuDev`，host 经 `docker.cmd` 调用）

新 PowerShell 窗口如找不到命令，可刷新 PATH：`$env:Path = [Environment]::GetEnvironmentVariable('Path','Machine') + ';' + [Environment]::GetEnvironmentVariable('Path','User')`。

### 4.2 开发模式

```powershell
cd "E:\DSH WorkState\Management Syetem"
powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\start-infra.ps1
powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\dev-backend.ps1 -SkipInfra
# 另开终端：
powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\dev-frontend.ps1
```

| 服务 | 地址 / 端口 | 备注 |
| --- | --- | --- |
| 前端 Vite | <http://localhost:5173> | `/api` 代理到 `http://127.0.0.1:8080`；代理键正则 `^/api/` 不拦截 `/api-list` |
| 后端 | <http://localhost:8080> | Swagger `/swagger-ui.html`，健康 `/actuator/health` |
| PostgreSQL 16 | `127.0.0.1:15432` | 库 `management_system`、`management_system_test`；用户 `pw_admin` |
| Redis 7 | `127.0.0.1:16379` | 应用暂未使用，供后续扩展 |

Flyway 启动时自动迁移 V1–V8；旧开发库会自动应用新迁移（V8 新增同步任务表）。`DemoDataInitializer` 在空库、`app.seed-demo=true` **且未启用局域网模式**时写入演示数据。测试环境与隔离验收库都使用独立数据库；未在生产库上执行真实微信商品同步测试。

### 4.3 局域网模式（PW-LAN，可选，需手动启动认证助手）

> 本模式为 v0.8.0 新增。默认不设置 `APP_NETWORK_ENABLED` 时为单机模式，下面步骤全部可跳过。v0.8.0 的双独立节点验证是在**同一台 Windows 主机、回环地址**上以不同端口/数据库/助手数据目录完成的；跨物理机请先确保节点间 TCP 端口（默认节点端口 18443）可达并配置正确 `--advertise-url`。

每个节点各自拥有 **一个空数据库、一个独立媒体目录、一个 agent 数据目录、一个后端进程和一份前端**；节点间不共享数据库。先构建两个 jar（见 §5），再对每个节点分别执行（新开终端，示例为节点 A；`<LAN_IP>` 填该设备被其他节点访问到的局域网 IP）：

```powershell
cd "E:\DSH WorkState\Management Syetem"

# 1) 认证助手：控制口只绑 127.0.0.1，节点口对局域网监听
$env:PW_AGENT_TOKEN = "pw-lan-shared-secret-at-least-24-chars"   # 每节点自己设置，>=24位；后端须使用同一值
java -jar .\auth-agent\target\pw-auth-agent.jar `
  --data-dir "D:\pw-lan\node-a-agent" --peer-port 19443 --control-port 19444 `
  --advertise-url "https://<LAN_IP>:19443"
```

```powershell
# 2) 同一节点的后端（另开终端；数据库需提前创建为空库，演示种子在 LAN 模式跳过）
cd "E:\DSH WorkState\Management Syetem"
$env:DB_URL = "jdbc:postgresql://127.0.0.1:15432/pw_node_a"
$env:DB_USERNAME = "pw_admin"; $env:DB_PASSWORD = "pw_dev_password"
$env:APP_MEDIA_STORAGE_DIR = "D:\pw-lan\node-a-media"
$env:APP_NETWORK_ENABLED = "true"
$env:APP_NETWORK_AGENT_URL = "http://127.0.0.1:19444"
$env:APP_NETWORK_AGENT_TOKEN = "pw-lan-shared-secret-at-least-24-chars"
Push-Location .\backend
java -jar .\target\product-warehouse-backend-0.19.0.jar
Pop-Location
```

```powershell
# 3) 本机前端（另开终端）
cd "E:\DSH WorkState\Management Syetem\frontend"
$env:VITE_PROXY_TARGET = "http://127.0.0.1:8080"
pnpm run dev
```

1. 在节点 A 打开 <http://127.0.0.1:5173/setup>，选择「创建新网络」：填写网络名称、本机设备名称、网络管理员用户名 / 姓名 / 密码（密码 ≥8）。首台设备成为信任根节点并初始化本机管理员，成功后回到登录页，用 `管理员用户名@节点短码` 登录（例如 `admin@HQ01`；实际短码以界面显示为准）。
2. 在 A 的「网络与设备」生成一次性邀请码；节点 B 也按上面启动自己的 agent、空数据库、后端与前端。若在同一主机做双节点演练，须为 B 使用不同端口：agent `--peer-port 19453 --control-port 19454`、backend `SERVER_PORT=18081`、Vite `pnpm run dev -- --port 5175`（`VITE_PROXY_TARGET=http://127.0.0.1:18081`），并使用 B 自己的数据目录、媒体目录与数据库。跨物理机时各设备可使用相同默认端口，但端口不能被其他程序占用。
3. 在 B 打开 `http://127.0.0.1:5173/setup`（或对应端口）选择「使用邀请码加入」，粘贴 A 生成的邀请码并填写 B 设备名称；加入后账号目录同步。B 的登录页「网络账号」卡片点击管理员账号只填入 `用户名@节点码`，**仍需输入该账号密码**；密码校验由归属节点完成。A 的登录页同样可以按 `用户名@节点码` 登录。
4. 在 A 的「商品仓库」勾选可发布 / 可下发的商品，点「发送到设备」选择 B 的在线设备并填写留言；成功只表示进入 B 的隔离收件箱（发件状态 `DELIVERED`）。到 B 的「收到的商品」核对来源、清单与警告，点「确认导入为草稿」后才会在 B 的本地商品仓库生成草稿副本（状态 `DRAFT`，不覆盖既有商品、不自动上架）；也可拒绝并清除收件包。接收方需自行补充价格、库存后再上架。

说明：`APP_NETWORK_AGENT_URL` 是**本机**认证助手的控制口，保持 `127.0.0.1` / `http://127.0.0.1:<control-port>`；对端设备只通过 `--advertise-url` 中对外可达的地址通信。`advertise-url` 必须使用对端可解析 / 可达的 IP 或局域网域名，且与节点证书绑定；若从另一台电脑的浏览器直接访问本机 UI（而不是本机 `localhost`），还需把该来源加入 `APP_CORS_ALLOWED_ORIGINS`。当前 agent 必须手动启动，没有 Windows 服务、托盘管理器或自动重连运维包装；双节点验证用的临时脚本不随仓库交付。

### 4.4 初始账号（v0.21.0：仅管理员 `admin` / `123456`，单机默认）

| 用户名 | 初始密码 | 显示名 | 角色 | 组织 | 说明 |
| --- | --- | --- | --- | --- | --- |
| `admin` | `123456` | 系统管理员 | ADMIN | 总部 | 唯一初始账号/受保护；数据范围全部；可看接口一览；页面不能改/删自己 |

- 登录页不再显示演示账号快捷登录或预填；请输入 `admin / 123456`。旧演示账号 `supervisor/leader/leader2/member/member2` 与旧密码 `Admin@123456` 已从默认库清理；需要其他人员时由管理员按第 4 节逐级创建（ADMIN→主管→组长→组员），并可编辑/停用/删除。
- 全新库只创建「总部」组织、15 权限、4 角色、admin，**没有演示商品/店铺**。当前本机默认库是从上一版升级而来：升级前 5 个商品、4 家店铺保留并归 admin，原商品/店铺下发关系已清零；这是本机升级数据，不是新安装种子。
- 权限码（15）：`dashboard:view`、`product:read/write/publish/delete/distribute`、`shop:read/write/distribute`、`task:read/retry`、`user:read/create/manage`、`org:read`。管理员创建主管、主管创建组长、组长创建组员；主管/组长没有 `product:delete`/`shop:write`，组员没有人员管理/下发/删除/店铺写权限。接口一览只由 ADMIN 角色控制。
- 详细操作步骤见 [docs/USER_GUIDE.md](docs/USER_GUIDE.md)（登录、店铺/商品/用户增改删、微信小店 API 等）。

## 5. 构建与测试

```powershell
# 后端测试（需 ms-postgres 健康；使用 management_system_test，不影响开发库）
cd "E:\DSH WorkState\Management Syetem\backend"
mvn test

# 打包（Windows 先停占用旧 jar 的 java 进程，否则 clean 可能文件锁失败）
mvn clean package
# 产物：backend/target/product-warehouse-backend-0.21.0.jar

# 认证助手（独立 Maven 模块；纯 Java 单测 + shaded jar）
cd "E:\DSH WorkState\Management Syetem\auth-agent"
mvn clean package
# 产物：auth-agent/target/pw-auth-agent.jar

# 前端
cd "E:\DSH WorkState\Management Syetem\frontend"
pnpm install --frozen-lockfile
pnpm run build      # vue-tsc 类型检查 + vite build → dist/
```

- 本机 `pnpm install` 已在 `frontend/pnpm-workspace.yaml` 允许 esbuild 构建脚本。
- 最新结果（v0.21.0）：后端 **92 tests / 26 类，0 failures / 0 errors / 0 skipped，BUILD SUCCESS**（`logs/verification/backend-v021-test.log`，Total time 01:02 min；新增 `UserManagementIntegrationTest` 2 例）。`mvn -B -DskipTests package` 成功（`backend-v021-package.log`），`backend/target/product-warehouse-backend-0.21.0.jar` **69,293,837 字节**，2026-12-27 11:41:33，SHA-256 `4f49195092fb39638ca24a304f2d48632e6734cc03e093faf2a1ac4487bc6727`。最终前端生产构建 `logs/verification/frontend-v021-build.log`：**1759 modules，8.65 s**（exit 0，仅既有 chunk 提示）。v0.21 账号/用户 CRUD E2E **9/9**、默认库 smoke **8/8**、全新空库只种 admin 实测通过；详见 `docs/VERIFICATION.md`。
- 历史结果（v0.20.0）：后端 **90 tests / 25 类，0 failures / 0 errors / 0 skipped，BUILD SUCCESS**（`logs/verification/backend-v020-test.log`，59.238 s；新增 `ProductLocalCopyIntegrationTest` 2 例、`ProductListEfficiencyTest` 1 例）。`mvn -B -DskipTests package` 成功（`backend-v020-package.log`），`backend/target/product-warehouse-backend-0.20.0.jar` **69,288,612 字节**，2026-12-26 19:46:40，SHA-256 `068b90334926b4492075b23607c4001aa2a301a56f3ca22f2be2e7a74dc02fb1`。最终前端生产构建 `logs/verification/frontend-v020-build.log`：**1759 modules，7.49 s**（exit 0，仅既有 chunk 提示）。列表效率夹具前后见 `perf-v020-baseline-test.log` / `backend-v020-test.log`（实体加载 1068→18、集合 52→2、中位耗时 70.0→40.5 ms，不是生产压测）。
- 历史结果（v0.19.0）：后端 **87 tests / 0 failures / 0 errors / 0 skipped（23 个测试类）**，全量测试日志 `logs/verification/backend-ks-window-media-test.log`（`mvn -B test`，BUILD SUCCESS，45.700 s；新增 `WechatWebViewCacheMediaLocatorTest` 4 例、修复窗口解析器旧断言并通过原 83 例）。全量通过后以 `mvn -B -DskipTests package` 重新打包成功（日志 `logs/verification/backend-v019-package.log`），产物 `backend/target/product-warehouse-backend-0.19.0.jar`（69,282,922 字节，2026-12-26 19:01:39，SHA-256 `4a3c86655b5b4414223c3e94fc5fcdf2faebf2e909757f90eff1e8c066812e9d`）。最终前端生产构建 `logs/verification/frontend-ks-window-media-build.log`：**1759 modules，built in 7.41 s**（exit 0，仅既有 chunk 体积提示）。

## 6. 容器化部署（可选，本机未重建 v0.8.0 及以后镜像）

```powershell
cd "E:\DSH WorkState\Management Syetem"
docker compose --profile full up -d --build --wait
docker compose --profile full ps
docker compose --profile full down      # 停止，保留数据卷
```

- 后端 Dockerfile 多阶段构建（Maven → Temurin JRE），非 root `app`，上传卷 `/app/data/uploads` 需属主 `100:101`；Dockerfile 的 COPY 已指向 `product-warehouse-backend-0.20.0.jar`，但**本机未用 v0.8.0 及以后版本重新构建镜像**，Compose 未编排认证助手；容器入口仅覆盖单机模式，且真实微信 / 开放平台 API 基址与凭据需按部署环境配置。容器部署需把 `APP_GOODS_STORAGE_DIR` 指向持久化挂载并确保运行用户可写，否则容器重建会丢失 Goods；本版未验证容器内 Goods 路径 / 卷配置。局域网模式按 §4.3 在宿主机运行。
- 前端 `node:22-alpine` 构建 → `nginx:1.27-alpine`；入口 8088，Nginx SPA 回退、`/api` 反代、回环 / 私网白名单。
- **CORS**：经 Nginx 同源代理但 POST 仍带 `Origin`，`BACKEND_CORS_ORIGINS` / `APP_CORS_ALLOWED_ORIGINS` 必须含地址栏实际来源（默认含 5173 与 8088）。变更 `.env` 后用 `--force-recreate` 使环境变量生效。
- **版本提示**：本机 8088 容器仍为 v0.4.0，且 `.env` 可能保留旧 `APP_HOT_*` 变量（v0.7.0 起不再读取，不影响启动）；要用 v0.16.0 容器须重新构建并另行验收。MySQL 脚本未实机验证（V9 已同步提供可空列定义，仅 PostgreSQL 在隔离环境执行）。生产必须更换 JWT / 数据库 / 微信凭据主密钥、关闭 `APP_SEED_DEMO`、设置正确的 `APP_GOODS_STORAGE_DIR` 并保持测试专用私网逃逸关闭；`.env.example` 已提供空白快手 / 拼多多网页会话占位，根 `.env` 未写入任何真实平台密钥。`APP_PLATFORM_MOCK` 控制未接入真实适配器的店铺 / 平台回退，设置为 `false` 后未配置凭据的 WECHAT 店及抖音 / 快手发布会明确失败；选品关键词搜索的凭据启用状态独立，未配置时给出明确提示。

## 7. 配置速览

配置集中在根 `.env`（模板 `.env.example`，不入库）。与热门采集相关的当前配置：

| 变量 | 开发默认 | 说明 |
| --- | --- | --- |
| `APP_HOT_TIMEOUT_SECONDS` | `8` | 后端抓取外部官方商品页的连接 / 读取超时（秒） |
| `APP_HOT_MAX_REDIRECTS` | `3` | 跟随重定向最大次数；每一跳都必须仍是同平台官方域名 |
| `APP_HOT_MAX_RESPONSE_BYTES` | `2097152` | 响应体最大字节数（2MB）；超过返回 413 |
| `APP_HOT_ALLOW_PRIVATE_HOSTS` | `false` | 仅测试用的逃逸开关（允许 127.0.0.1 夹具）；**生产保持 false**，防 SSRF |

> 旧的 `APP_HOT_MODE`、`APP_HOT_FALLBACK_TO_DEMO`、`APP_HOT_KUAISHOU_*`、`APP_HOT_DOUYIN_*`、`APP_HOT_WECHAT_*`、`OKDATA_API_KEY` 不再被 v0.7.0 使用；根 `.env`、`.env.example` 与 `docker-compose.yml` 已清理，仅保留 `APP_HOT_TIMEOUT_SECONDS`、`APP_HOT_MAX_REDIRECTS`、`APP_HOT_MAX_RESPONSE_BYTES`、`APP_HOT_ALLOW_PRIVATE_HOSTS` 四个抓取参数。

响应与刷新优化（v0.12.0）：

| 变量 | 默认 | 说明 |
| --- | --- | --- |
| `SERVER_COMPRESSION_ENABLED` | `true` | Spring Boot 响应压缩开关（`server.compression.enabled`）；仅对客户端声明支持的响应压缩，实测商品列表 JSON 2,680 → 993 字节（-62.9%）。反向代理若重复压缩需在部署层确认 |
| `APP_NETWORK_REFRESH_THROTTLE_MS` | `5000` | 被动网络目录刷新合并窗口（毫秒）；设为 `0` 可关闭节流，恢复每次请求刷新。显式同步账号与主动管理操作不走该节流 |

微信同步 outbox 与 Goods 并发（v0.13.0）：

| 变量 | 默认 | 说明 |
| --- | --- | --- |
| `APP_WECHAT_SYNC_MODE` | `ASYNC` | 商品保存后的微信同步模式：`ASYNC` 先落本地并登记持久化任务、由 worker 执行；`SYNC` 保留在保存流程内调用。真正调用微信仍取决于店铺启用且已保存稳定版凭据 |
| `APP_WECHAT_SYNC_WORKER_ENABLED` | `true` | 是否启用后台同步 worker；关闭时请求仍可登记任务，但不会自动消费，需恢复 worker 才能重试 / 同步 |
| `APP_WECHAT_SYNC_POLL_MS` / `APP_WECHAT_SYNC_INITIAL_DELAY_MS` | `1000` / `1500` | worker 轮询间隔与首次延迟（毫秒） |
| `APP_WECHAT_SYNC_BATCH_SIZE` / `APP_WECHAT_SYNC_MAX_ATTEMPTS` | `5` / `5` | 每次领取最大任务数、单任务最大尝试次数 |
| `APP_WECHAT_SYNC_RETRY_BACKOFF_SECONDS` / `APP_WECHAT_SYNC_LEASE_SECONDS` | `10` / `900` | 失败后的退避基数（秒，随次数递增且有上限）与处理租约（秒）；租约到期可恢复卡住的任务 |
| `APP_GOODS_MAX_CONCURRENT_DOWNLOADS` / `APP_GOODS_MAX_CONCURRENT_PER_HOST` | `4` / `2` | Goods 素材文件传输的全局与单原始主机并发上限；同一商品目录并发调用合并为一次下载，不缓存失败结果 |

关键词查找（v0.11.0 引入；`.env.example` 已列完整占位，真实凭据只由部署者在本机 `.env` 或系统环境注入，不写入仓库；空凭据启动不会阻止商品管理，只会在查找时明确提示未配置）：

| 变量 | 开发默认 | 说明 |
| --- | --- | --- |
| `APP_HOT_SEARCH_TIMEOUT_SECONDS` | `15` | 快手 / 拼多多开放平台搜索 HTTP 连接及读取超时（秒） |
| `APP_HOT_SEARCH_MAX_RESPONSE_BYTES` | `4194304` | 单次搜索响应读取上限（4 MB） |
| `APP_HOT_SEARCH_SESSION_TTL_SECONDS` | `1800` | 内存搜索会话空闲有效期（至少 60 秒）；重启或过期要重新搜索 |
| `APP_HOT_SEARCH_MAX_SESSIONS` / `APP_HOT_SEARCH_MAX_ITEMS` | `50` / `200` | 最多保留的并发会话数、每会话最多候选条数 |
| `APP_HOT_SEARCH_MAX_SELECTED` / `APP_HOT_SEARCH_DEFAULT_PAGE_SIZE` / `APP_HOT_SEARCH_MAX_PAGE_SIZE` | `30` / `20` / `50` | 单批最多采集数、默认 / 最大每页条数 |
| `APP_KUAISHOU_BASE_URL` / `APP_KUAISHOU_APP_KEY` / `APP_KUAISHOU_SIGN_SECRET` / `APP_KUAISHOU_ACCESS_TOKEN` / `APP_KUAISHOU_SIGN_METHOD` / `APP_KUAISHOU_PLAN_TYPE` | 官方网关 / 空 / 空 / 空 / `MD5` / `1` | 快手 CPS 精选商品列表适配。三项凭据缺一返回未配置；签名密钥与 appSecret 分离，access_token 由应用方在开放平台授权取得，本系统不代办 OAuth |
| `APP_PINDUODUO_BASE_URL` / `APP_PINDUODUO_H5_COOKIE` / `APP_PINDUODUO_H5_USER_AGENT` | `https://mobile.yangkeduo.com` / 空 / 默认桌面 Chrome UA | v0.14 拼多多移动网页版搜索：读取 `search_result.html` 的 SSR `window.rawData`。Cookie 为服务端私密登录会话；未配置明确提示，不返回前端/日志。仅首屏 SSR，不绕过验证码/登录，不支持动态加载下一页，不调用 DDK |

> 快手开放平台地址只应指向官方 HTTPS 网关；自动化测试以 Spring 属性指向本机 HTTP 契约桩，不存在 `APP_HOT_SEARCH_ALLOW_PRIVATE_HOSTS` 之类的生产逃逸变量。凭据、会话 Cookie、签名与 token 不会随搜索结果返回或写入日志；若真实接口权限不包含上述 method / operation，平台错误会被整理为可读提示，不能靠本系统绕过授权。拼多多 ID 以字符串保留完整精度；网页版不提供佣金率/佣金金额，保留 null，销量为页面原文提示。旧的拼多多 DDK 客户端已不再使用，快手佣金估算以平台结算为准。

微信小店官方商品接口（v0.10.0；`application.yml` 已给默认值）：

| 变量 | 默认值 | 说明 |
| --- | --- | --- |
| `APP_WECHAT_API_BASE_URL` | `https://api.weixin.qq.com` | 官方商品 API 基址；仅测试或代理部署时改为自己的可达地址。本地契约桩验收将其设为 `http://127.0.0.1:19090`，不表示可省略凭据 |
| `APP_WECHAT_STABLE_TOKEN_URL` | `https://api.weixin.qq.com/cgi-bin/stable_token` | 稳定版 `access_token` 换取地址；与上面的 `apiBaseUrl` 分开配置 |
| `APP_WECHAT_TIMEOUT_SECONDS` | `10` | 调微信 HTTP 接口的连接 / 读取超时（秒） |
| `APP_WECHAT_CREDENTIAL_KEY` | 开发默认值（仅本地） | AppSecret / access_token 的 AES-256-GCM 加密密钥；生产务必替换并妥善保管，丢失后已保存凭据无法解密 |

`app.platform.mock-enabled`（`APP_PLATFORM_MOCK=true`）保持默认兼容；WECHAT 在「有稳定版凭据 + 启用中」时优先走官方商品同步，不依赖此开关。微信商品同步不新增前端环境变量；`VITE_PROXY_TARGET` 仍只决定 Vite 代理到的后端。

Goods 素材（v0.10.0；默认相对后端工作目录为 `../Goods`，一键启动即项目根 `E:\DSH WorkState\Management Syetem\Goods`）：

| 变量 | 开发默认 | 说明 |
| --- | --- | --- |
| `APP_GOODS_STORAGE_DIR` | `../Goods`（后端工作目录为 `backend/` 时） | 采集素材根目录；手工从项目根启动时请显式设为本项目 Goods 绝对路径，或先进入 `backend/` 再启动 jar |
| `APP_GOODS_DOWNLOAD_ENABLED` | `true` | 解析商品链接时下载公开图片 / 视频到独立来源目录；false 仅解析候选地址 |
| `APP_GOODS_TIMEOUT_SECONDS` | `45` | 单个素材下载超时（秒） |
| `APP_GOODS_MAX_IMAGE_BYTES` | `31457280` | 单张下载上限（30MB） |
| `APP_GOODS_MAX_VIDEO_BYTES` | `314572800` | 单个下载视频上限（300MB；微信商品视频另有 500MB / 180 秒限制） |

`app.goods.max-redirects`（默认 3）与 `app.goods.allow-private-hosts`（默认 false，仅自动化测试本地夹具用）是 Spring 配置项，不提供环境变量模板；**生产绝不可打开私网逃逸**。Goods 下载不等于微信已接收，更不等于审核通过；下载的 GIF 同步到微信时仅首帧转 PNG，Goods 原件保持不变。

PW-LAN（v0.8.0，默认关闭；根 `.env` / `.env.example` 已提供单机默认值）：

| 变量 | 开发默认 | 说明 |
| --- | --- | --- |
| `APP_NETWORK_ENABLED` | `false` | 后端是否启用 PW-LAN。为 `false` 时保留原单机登录、不加载网络状态 / 路由；为 `true` 时启动时与认证助手协商本机身份，并让登录 / 开户 / 状态操作走归属节点校验 |
| `APP_NETWORK_AGENT_URL` | `http://127.0.0.1:18444` | 本机认证助手控制口（只应走回环）；不是对端节点地址 |
| `APP_NETWORK_AGENT_TOKEN` | 空 | 与启动 agent 的 `PW_AGENT_TOKEN` 相同的共享密钥，≥24 字符；只在后端 ↔ 本机助手控制口使用 |
| `APP_NETWORK_TIMEOUT_SECONDS` | `20` | 后端调用本机 agent 的读超时（秒）；agent 连接超时最多 5 秒 |
| `APP_NETWORK_TOKEN_TTL` | `PT30M` | 后端调用本机 agent 时签发的控制令牌有效期（ISO-8601 Duration） |
| `APP_NETWORK_MAX_TRANSFER_BYTES` | `26214400` | 商品快照及媒体包最大字节数（25MB）；不是 agent 上限，agent 自身默认同样为 25MB，可独立设置 `PW_AGENT_MAX_TRANSFER_BYTES`（1KB–200MB） |

认证助手环境变量：`PW_AGENT_TOKEN`（≥24 字符，必填，支持 `--token`）、`PW_AGENT_DATA_DIR`（默认 `./auth-agent-data`，保存 CA / 节点证书 / 信任设备 / 目录 / 收件箱）、`PW_AGENT_PEER_PORT`（18443）、`PW_AGENT_CONTROL_PORT`（18444）、`PW_AGENT_ADVERTISE_URL`（默认 `https://127.0.0.1:<peer-port>`，局域网节点必须改为对端可达的 `https://<可达IP或域名>:<peer-port>`）、`PW_AGENT_MAX_TRANSFER_BYTES`（26214400）。对应命令行参数 `--token`、`--data-dir`、`--peer-port`、`--control-port`、`--advertise-url`、`--max-transfer-bytes` 见 `auth-agent/.../AgentMain.java`（v1 未实现 `--help`）。`APP_NETWORK_DEFAULT_PASSWORD` 仅内部占位、不参与建网，请勿配置或依赖。

其他常用变量：`POSTGRES_PORT=15432`、`REDIS_PORT=16379`、`DB_URL`、`DB_USERNAME`、`DB_PASSWORD`、`APP_JWT_SECRET`、`APP_WECHAT_CREDENTIAL_KEY`、`APP_SEED_DEMO=true`、`APP_PLATFORM_MOCK=true`、`APP_PUBLISH_WORKER_ENABLED=true`、`APP_MEDIA_STORAGE_DIR=./data/uploads`、`APP_AI_API_KEY`（空则 DEMO 素材）、`VITE_API_BASE_URL=/api`、`VITE_PROXY_TARGET=http://127.0.0.1:8080`。完整说明见 `docs/ARCHITECTURE.md` §9。

## 8. 接口与文档

- **接口一览**：[docs/API_LIST.md](docs/API_LIST.md) — **64 个端点**（60 业务 + 4 系统），13 个公开端点、51 个需鉴权端点。v0.21.0 新增 `PUT /api/users/{id}`（改姓名/可选重置密码）与 `DELETE /api/users/{id}`（删除下级，有依赖 409 保护）；无迁移，仍 V1–V9。v0.20.0 的 `POST /api/products/{id}/copy-local`、v0.19.0 窗口媒体抓取、v0.18.0 窗口文本、v0.17.1 纯文字 / v0.17.0 公开链接导入等既有能力保留。也可用 admin 登录后在左侧「接口一览」查看（`frontend/src/data/apiList.ts` 驱动）。
- **PW-LAN 局域网设计**：[docs/LAN_INTERACTION_SYSTEM_DESIGN.md](docs/LAN_INTERACTION_SYSTEM_DESIGN.md) — 安全模型、进程与端口、数据表、时序、接口契约与 v1 边界；具体操作见本文 §4.3。
- **官方商城采集说明**：[docs/HOT_RANKING.md](docs/HOT_RANKING.md) — 三平台入口、链接采集允许域名 / SSRF / 重定向、v0.11 快手 / 拼多多关键词查找契约、会话与批量 Goods 下载、错误边界和前端双模式说明。
- **架构设计**：[docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) — v0.12.0 的模块边界与响应优化在 §19，v0.13.0 的异步 outbox 见 §20，v0.14.0 的拼多多网页版 SSR 在 §22.1，v0.15.0 的独立上架平台与 V9 在 §22.2，v0.16.0 拼多多链接与发布阶段资料准备在 §23，v0.17.0 独立微信分享导入模块与 SPI 边界在 §24，v0.17.1 快手纯文字分享本地解析在 §25，v0.18.0 窗口读取在 §26，v0.19.0 媒体抓取（主图/详情图/视频）在 §27，v0.20.0 下发商品复制本地与列表摘要/聚合优化在 §28，v0.21.0 单管理员/去快捷登录/用户增改删与使用指南在 §29。
- **性能与模块化审计**：[docs/PERFORMANCE_AUDIT.md](docs/PERFORMANCE_AUDIT.md) — 已实施的四类低风险优化、全项目模块划分与耦合点、请求链路分析、"不要做"的伪优化、按收益/成本/回归风险排序的分阶段路线及本轮未执行原因。
- **微信小店同步**：架构设计 §16 为 v0.9 基线，v0.10.x 增量在 §17，v0.13 的 outbox / worker / 状态面板与 V8 表在 §20；接口一览当前共 64 个端点，商品 CRUD 另有与 `sourcePlatform` 独立的可空 `listingPlatform`（v0.15）。商品 CRUD 的 `wechatInfo` 在兼容旧字段基础上含 `sourceShopId / saleAttributes / extraServices`，详情回显规则 / 账号快照见架构文档。用户使用说明见 [docs/USER_GUIDE.md](docs/USER_GUIDE.md)。
- **关键词查找架构**：`docs/ARCHITECTURE.md` §18 — 独立搜索平台枚举、官方适配签名与分页、搜索会话与采集、前端多选 / 表单逐件队列及不自动落库原则。配置键与排障见 [docs/API_LIST.md](docs/API_LIST.md) §12.3.3 / §12.7。
- **微信快手小程序窗口插件**：[docs/WECHAT_KUAISHOU_WINDOW_PLUGIN.md](docs/WECHAT_KUAISHOU_WINDOW_PLUGIN.md) — 真实微信文件传输助手卡片→窗口 UIA 文本→页面数字 ID→本机 WebView 缓存定位→Goods 下载主图/详情图/视频的可行性、实现、配置、使用步骤、字段边界与实测结果；v0.18.0 旧版归档 `docs/WECHAT_KUAISHOU_WINDOW_PLUGIN_v0.18.0.md`。
- **验证记录**：[docs/VERIFICATION.md](docs/VERIFICATION.md) — 命令、测试数量、E2E、清理状态与未验证项。
- **在线调试**：`http://localhost:8080/swagger-ui.html`、`http://localhost:8080/v3/api-docs`。

```powershell
$login = Invoke-RestMethod -Method Post -Uri 'http://127.0.0.1:8080/api/auth/login' `
  -ContentType 'application/json' -Body (@{ username='admin'; password='123456' } | ConvertTo-Json)
$headers = @{ Authorization = 'Bearer ' + $login.data.accessToken }

Invoke-RestMethod 'http://127.0.0.1:8080/api/hot-products/portals' -Headers $headers
$body = @{ url = 'https://store.weixin.qq.com/shop/a/<公开商品链接标识>' } | ConvertTo-Json
Invoke-RestMethod -Method Post 'http://127.0.0.1:8080/api/hot-products/resolve-link' -Headers $headers -ContentType 'application/json' -Body $body
```

前端「热门采集」按钮完成后端采集，不保存商品；只有用户确认「创建商品」才写入数据库。商品编辑里的图片 / 视频上传使用 `FormData`，不要手动设置 `Content-Type: application/json`。

## 9. 后续对接顺序（建议）

1. 微信小店：在真实商家测试店铺用有效资质（类目 / 品牌 / 运费模板 / 发货地址）做沙箱或灰度验收，补充类目 / 品牌选择器、审核结果事件或主动轮询刷新、失败补偿与重试；用稳定版 token 之外的生命周期管理接入多店并发。抖音、快手仍按 `PlatformProductAdapter` 待接入。
2. 如需更多官方商品端页面，按平台补充「公开可访问」解析规则并加脱敏 HTML 夹具测试；不要用登录 Cookie、爬虫绕过或第三方热榜假称官方实时数据。
3. 接入真实 AI 视频、对象存储 / CDN、ERP 库存；多实例再引入 Redis / 消息队列；补齐审计、告警与撤回 / 通知。
4. PW-LAN 下一阶段：给认证助手补 Windows 服务 / 托盘与备份恢复工具、邀请码撤销、设备吊销 / 轮换证书、节点迁移与冲突合并策略；在第二台物理机、真实 DHCP / 无线漫游 / 防火墙与断线重连环境完成验收，再把 agent 编排进部署模板。当前只建议在可信局域网内试用，不要暴露到公网。
5. USB 加密狗、GitHub CI 继续预留。

## 10. v0.21.0 验证摘要

- **后端测试**：`logs/verification/backend-v021-test.log` 全量 `mvn -B test` **BUILD SUCCESS**，**92 tests / 26 类，0 failures / 0 errors / 0 skipped**（Total time 01:02 min）。新增 `UserManagementIntegrationTest` 2 例（姓名/密码重置与旧密码失效、自改/自删/管理员保护、MEMBER 403、下级/商品依赖 409、清理）。最终 `mvn -B -DskipTests package` 生成 `product-warehouse-backend-0.21.0.jar` **69,293,837 B**，SHA-256 `4f49195092fb39638ca24a304f2d48632e6734cc03e093faf2a1ac4487bc6727`（`backend-v021-package.log`）。
- **账号升级与种子**：默认库升级前 users=6/products=5/shops=4/distributions2+1、已备份 `logs/backup/management_system-before-v0.21.0.dump`（68,543 B）；启动 v0.21.0 日志 `Consolidated 5 legacy demo accounts into admin`；升级后 users=1 仅 admin、products=5、shops=4 均 owner=1，distributions=0、jobs/listing 保留。`runtime-v021-smoke.json` **8/8**：旧密码 `Admin@123456` 401、`admin/123456` 200 code0、用户列表仅 admin、商品/店铺仍归系统管理员、dashboard 可读。全新空库只种 admin/123456 实测：users=1 roles=4 orgs=1 products=0 shops=0（`v021-fresh-seedcheck.json`）；管理员新建临时主管跨重启保留且可登录、日志不再归并，随后删除（`v021-restart-persistence.json`）。
- **浏览器 E2E（v0.21.0，9/9）**：`logs/verification/e2e-v021/ui-v021-admin-users.mjs` 在默认实例运行，`ui-v021-admin-users-result.json` / `ui-v021-admin-users.log`：**9/9，browserErrors=0**，登录页无 `.demo-block/.demo-card`、无旧演示账号名、输入/密码为空；admin/123456 登录到工作概览；人员管理仅 admin 一行、无操作按钮；UI 新增主管成功；编辑弹窗回显姓名/用户名只读→改名+设置新密码→旧密码 401/新密码 200→角色/用户名/上级不变；删除二次确认→删除成功→API users 恢复仅 admin；临时账号清理 `alreadyGone`。截图 `docs/screenshots/v0.21.0-login-no-quick-login.png`、`v0.21.0-users-admin-only.png`、`v0.21.0-user-edit-dialog.png`、`v0.21.0-users-after-cleanup.png`。
- **前端/文档/安装包**：最终 `frontend-v021-build.log` exit0，1759 modules / 8.65s；`LoginView-M_U2fOF8.js` 8.56kB、`UsersView-DiB4N1op.js`17.79kB、`ProductsView-CWOTyVpd.js`193.67kB、入口 `index-tzCHprP8.js`1,132.02kB(gzip376.25)；仅既有 chunk 提示。`installer-v021-build.log` exit0；`ProductWarehouse-Setup-0.21.0.exe` **118,794,680 B**，SHA-256 `8277f8df13b73f854230d8c338c314af4a56a353d7956c138c25ff279db2d3c7`；manifest version0.21.0 / stagedPayloadBytes226,412,884 / builtAtUtc2026-12-27T03:54:45.8861419Z；EXE ProductVersion0.21.0 一致。**未重复安装/覆盖/卸载实机验收**。使用说明 `docs/USER_GUIDE.md` 已复制到项目根 `使用说明.md` 和 `dist/installer/产品仓库管理系统使用说明.md`（哈希一致）。同目录 `mdview-setup-2.0.45.exe` 2,031,400 B（SHA-256 bc785a29…53433，PE2.0.45，未签名，Defender 无威胁）来自 mdview.cn，实际字节与官网公示的 d797…0b0c7 不一致（页面仍写 v2.0.36 校验标题）已在 `mdview-installer-source.json` 记录，**未运行/安装**，原 mdview1.0.195 未升级。
- **最终运行**：19:55:07→19:55:22 一键启动 v0.21.0（14 秒），后端 PID 2416、前端 PID 1908；health UP、info 0.21.0、frontend 200、smoke 8/8。默认库 users=1（admin）、products=5、shops=4、tasks=0、listings=1、jobs=3、distributions=0。**边界**：admin/自己不能在人员页修改或删除；用户名/角色/上级不可改；密码重置不会立即吊销未过期 JWT；网络模式仍保留仅填用户名的账号目录（不自动登录）；微信小店真实凭据未线上联调；mdview 官网哈希不一致且未安装；详见 [docs/VERIFICATION.md](docs/VERIFICATION.md) §5。

### v0.20.0 验证摘要（历史归档）

- **后端测试**：`logs/verification/backend-v020-test.log` 全量 `mvn -B test` **BUILD SUCCESS**，**90 tests / 25 类，0 failures / 0 errors / 0 skipped**（59.238 s）；新增 `ProductLocalCopyIntegrationTest` 2 例（复制内容/SKU/`_`缓存清理/无任务复制/源不变/成员改副本；未认证401、越权404、归档400、无残留）与 `ProductListEfficiencyTest` 1 例（60 个重商品 ×20 SKU 的隔离夹具、实体/集合阈值）。最终 jar `product-warehouse-backend-0.20.0.jar` 69,288,612 B，SHA-256 `068b90334926b4492075b23607c4001aa2a301a56f3ca22f2be2e7a74dc02fb1`。
- **复制本地接口 + UI E2E**：`POST /api/products/{id}/copy-local` 真实接口与浏览器流程通过；脚本 `logs/verification/e2e-v020/ui-v020-local-copy.mjs` 在隔离测试库（无微信凭据、SYNC、worker off、显式 datasource `management_system_test`）运行，**7 / 7 checks，browserErrors=0**：下发只读行有「复制本地」且无编辑/删除 → 确认框语义 → 自动编辑表单带入标题/上架名称/2 SKU/属性/微信字段 → 副本 owner=member/DRAFT/manageable=true/distributed=false → 改标题保存成功、源版本 0/标题/价格不变 → 清理副本+源成功且测试库残留 0。截图 `v0.20.0-local-copy-entry.png`、`v0.20.0-local-copy-edit.png`、`v0.20.0-local-copy-edited.png`。
- **列表性能对照**：同夹具三回合，优化前 `perf-v020-baseline-test.log` 65.4–79.4 ms（中位 70.0）、entity loads 1068、collection loads 52/2、statements 9/queryExec 6；优化后 `backend-v020-test.log` 39.7–47.6 ms（中位 40.5）、entity loads 18、collection loads 2/1、statements 9/queryExec 7；响应仍 34,448 B 且 50 条摘要字段断言通过。约 −42% 中位耗时，**单机夹具实测，不是生产 P95/吞吐/前端堆内存结论**。
- **运行与回归**：默认 v0.20.0 一键启动 **14 秒**（19:55:24→19:55:39，后端 PID 10784、前端 PID 1792），`health=UP`、info `0.20.0`、前端 200；`runtime-v020-smoke.json` **8 / 8**（health、version、frontend、login、products/shops、summary shape、member 仍见 distributed、三平台入口）。v0.17.1 纯文字 UI 回归 **4 / 4**（`ui-v0171-plaintext.log`）。**未重跑**真实微信窗口媒体 E2E（未改插件代码；旧证据归档在 v0.19.0）。
- **前后端构建**：前端 `frontend-v020-build.log` exit 0，1759 modules / 7.49 s，`index-BvlNL1m-.js` 1,132.02 kB (gzip 376.25)、`ProductsView-Cilhvg-B.js` 193.67 kB (gzip 58.94)；仅有既有 >500 kB chunk 提示。后端最终 `mvn -B -DskipTests package` 成功（`backend-v020-package.log`）。
- **安装包**：`installer-v020-build.log` exit 0；`ProductWarehouse-Setup-0.20.0.exe` **118,792,538 字节**，SHA-256 `f0aca4a7ce2c728a6fc5d5d842e7cac0e1c881304a19263947da1b2c9c751b21`；manifest version 0.20.0 / bytes 118792538 / stagedPayloadBytes 226,402,996 / builtAtUtc 2026-12-26T11:55:19.4150905Z；`.sha256`、Get-FileHash、EXE ProductVersion=0.20.0 一致。**未重复安装/覆盖/卸载实机验收**；安装版内的复制本地/列表改动未实测。
- **未验证边界**：副本不联动源（不合并回写），媒体 URL 共用不复制字节；复制本身不触发微信同步，但之后显式保存副本仍可能走现有微信同步（默认库有既有凭据，本轮 E2E 使用无凭据测试库）；MEMBER 仍无删除权限；性能数据仅单机合成夹具；未做 Element Plus 按需拆包或前端堆内存测量；安装版未实机；完整边界见 [docs/VERIFICATION.md](docs/VERIFICATION.md) §5。默认库本轮只读 smoke，未写入测试商品（一次误连默认库的创建被 502 事务回滚，详见验证报告 §4.3）。

### v0.19.0 验证摘要（历史归档）

- **后端测试**：`logs/verification/backend-ks-window-media-test.log` 全量 `mvn -B test` **BUILD SUCCESS**，**87 tests / 23 类，0 failures / 0 errors / 0 skipped**（45.700 s）。新增 `WechatWebViewCacheMediaLocatorTest` 4 例（当前 seller 的主图/详情图/视频 URL 提取与去 query、父 profiles 目录支持、超过轮播位拒绝混缓存、非法 seller/缺缓存提示）；原 83 例全通过。最终 `mvn -B -DskipTests package` 生成 `backend/target/product-warehouse-backend-0.19.0.jar`（69,282,922 字节，SHA-256 `4a3c86655b5b4414223c3e94fc5fcdf2faebf2e909757f90eff1e8c066812e9d`，日志 `backend-v019-package.log`）。
- **真实窗口媒体抓取**：`logs/verification/ks-window-media-uia-live.json` 显示 helper `ok=true, textCount=77, pageProductId=27285310105456, pageSellerId=2122877456` 且无 `shareToken`；`logs/verification/ks-window-media-live-api.json` 显示 POST `/api/share-import/window/kuaishou` HTTP 200 / RESOLVED / 3,564 ms / `externalId=27285310105456` / `assets` 21 项（MAIN 9、DETAIL 11、VIDEO 1） / `goodsFolder` 非空 / `downloadWarnings=[]`。Goods 目录保留 21 个真实文件，共 13,798,738 字节；视频 `video-01.mp4` 9,530,263 字节、magic `ftypisom`、SHA-256 `020a4cbb61b045ded36bfb048650a34b3e6a31a4975b7a5ef63ee279c7b8f1b3`；21/21 与独立直接下载原对象 SHA-256 一致。`main-05.png`/`detail-04.png` 由 CDN 返回 PNG 字节，按魔数保存。
- **前端构建**：`logs/verification/frontend-ks-window-media-build.log`：exit 0，**1759 modules / built in 7.41 s**，仅既有 chunk 体积提示。结果卡在窗口读取有 resources 时显示本地预览、20 张图片·1 个视频、商品 ID、素材已保存 Goods；新建表单填入 main-01 主图、19 行图库（其余主图+详情图）、video-01.mp4 宣传视频与 attributes；编辑有素材的窗口结果可按已有素材逻辑更新；无素材窗口结果仍拦截编辑。
- **真实窗口媒体 UI E2E**：`logs/verification/e2e-v019/ui-v019-ks-window-media.mjs` 在默认 v0.19.0 实例 + 真实微信窗口/缓存上：**4 / 4 checks，browserErrors=0**（入口说明更新；真实下载媒体并本地预览；应用后表单 main-01/video-01/19 图库及商品 ID/属性正确；控制台无错）。截图 `docs/screenshots/v0.19.0-ks-window-result.png`、`v0.19.0-ks-window-form.png`；证据 `e2e-v019/ui-v019-ks-window-media-result.json` 与 `logs/verification/ui-v019-ks-window-media.log`。
- **回归与运行**：v0.17.1 纯文字 UI E2E 复跑 **4 / 4**（`ui-v0171-plaintext.log`）。默认服务重启 v0.19.0 用时 **14 秒**（19:09:20 → 19:09:36；后端 PID 3204、前端 PID 2932）；`runtime-v019-smoke.json` 11 项全通过（health UP/version 0.19.0/frontend 200/login/商品店铺只读/纯文字 RESOLVED 无口令/私有卡片拒绝等）。未写入默认库商品记录、未发布。
- **安装包**：重建 exit 0，`ProductWarehouse-Setup-0.19.0.exe` **118,791,041 字节**，SHA-256 `6ee71e15209bd42dfcd724984ef6e2159b4c19f5409db3778658ccdb943afda0`，manifest 与 `.sha256` 一致（`installer-v019-build.log`）；只核对构建/哈希/manifest，**未重复整轮安装/覆盖/卸载实机验收**，安装版内实际 UIA、缓存扫描/媒体下载也未实机验收（v0.19.0 开发版/默认实例已实测）。
- **未验证边界**：仅同一台 Windows 上已登录微信、手动点开商品详情后触发；WebView 缓存格式/位置随微信版本变化，缓存被清理/媒体未加载完可能无媒体；媒体归属靠当前 sellerId + 轮播位数量启发式，同店铺多商品缓存混合时超过轮播位会拒绝，不足会 warning；具体 SKU 规格/条码/库存/分款价格、品牌/类目/平台规格仍需人工补全；标题/价格/销量等来自页面文本，未经官方接口复核。下载媒体会请求快手公开 CDN，不调用快手商品接口。

### v0.15.0 验证摘要（历史归档）
### v0.13.1 验证摘要（历史归档）

- 旧验证保留在 [docs/VERIFICATION_v0.13.1.md](docs/VERIFICATION_v0.13.1.md)：当时拼多多关键词仍走官方开放平台 API，仅将来源入口替换成用户指定门户；该实现已由 v0.14.0 的移动网页版 SSR 搜索替换。
### v0.13.0 验证摘要（历史归档）

- **后端 / 前端**：最终 `mvn -B package` 日志 `logs/verification/backend-v013-final-package.log`，**58 tests / 17 类，0 failures / 0 errors / 0 skipped**，BUILD SUCCESS；产物 `backend/target/product-warehouse-backend-0.13.0.jar`（**69,215,019 字节，2026-12-24 10:37:51**）。新增 Goods 并发 4 tests 与异步 outbox 1 test。final 前端构建（同步接口一览三条新端点后）日志 `logs/verification/frontend-v013-final-build.log`，**1756 modules / 5.94 s**，`ProductsView` JS 161.42 kB（gzip 49.64）、入口 JS 1,132.02 kB（gzip 376.25），仍有 chunk 体积提示；未做 Element Plus 按需拆包。认证助手未改、2 tests 本轮未重跑。
- **异步同步**：保存商品时同一本地事务写入 V8 `wechat_sync_job`，后台 worker 负责微信图片/视频/新增/更新；默认异步、失败可自动退避并由同一任务人工重试。状态接口不回传密钥；失败时本地资料保留，面板解释原因并提供重试，不等同于微信成功。契约测试覆盖自动重试、转成功、状态脱敏及 8 例既有微信生命周期；没有把异步说成 Exactly-once 或生产压测通过。
- **保存定位与界面**：浏览器专项脚本 `logs/verification/e2e-v013/ui-e2e-features.mjs` 的 **12 / 12** 检查通过、browserErrors=0：空表单聚焦首项、下方 SKU 错误滚动聚焦、修正后高亮前移、微信规则定位；保存后自动显示内联同步面板，成功/失败/重试复用同任务到成功，从表格「查看状态」重新读取；页面不泄漏令牌。截图 `docs/screenshots/v0.13-sync-{synced,failed,retried}.png`、`v0.13-validation-locate.png`、`v0.13-wechat-rule-focus.png`。既有搜索/批量采集回归也通过。隔离栈 Vite `15175` → 后端 `18081` → 本地桩 `19445` / `19444`，独立库 `product_warehouse_e2e_v13`（已删除），默认业务库不被测试写入。
- **默认入口**：最终 `一键启动.exe -NoBrowser -NoPause` 于 10:51:17–10:51:30 启动成功（约 11 秒），后端 PID 13892 / 前端 PID 18460；`logs/verification/runtime-v013-smoke.json` **9 / 9**：健康 UP、info `0.13.0`、前端 200、管理员登录、三平台入口、搜索渠道状态可诊断且未配置时 `configured=false`、状态无凭据、商品分页可读、同步状态 `mode=ASYNC,state=NONE`。仅只读检查，未用默认库创建商品。
- **真实联调边界**：真实微信/快手/拼多多 HTTP 客户端与凭据入口已接通，搜索渠道状态端点只报告缺少哪些环境变量。默认库已有一个已配置微信店铺（只读 `configured=true`），但本轮未用其真实凭据执行商品同步/写入联调；快手与拼多多凭据缺失。**真实线上搜索、发布、媒体同步或审核验收尚未完成**。搜索与异步同步以本地契约桩验收，桩故障注入不代表真实平台。详细证据与限制见 [docs/VERIFICATION.md](docs/VERIFICATION.md)；架构见 [ARCHITECTURE §20](docs/ARCHITECTURE.md)；已实施/未实施优化见 [PERFORMANCE_AUDIT](docs/PERFORMANCE_AUDIT.md)。

### v0.12.0 验证摘要（历史，保留）

- **后端 / 前端**：最终 `mvn -B package` 日志 `logs/verification/backend-v012-package.log`，`Tests run: 53, Failures: 0, Errors: 0, Skipped: 0`，15 类，BUILD SUCCESS，49.084 s；jar `backend/target/product-warehouse-backend-0.12.0.jar`（**69,184,280 字节，2026-12-23 21:22:12**）。前端 `pnpm.cmd run build` 最终日志 `logs/verification/frontend-v012-final-build.log`，1752 modules，6.92 s（接口一览文案同步后重编），仅既有 chunk 大小提示（未新增依赖或做按需拆包）。`auth-agent` 未改、本轮未重跑。
- **契约测试**：`HotSearchIntegrationTest` 3 例验证快手 / 拼多多 `sourceUrl` 返回各自商城主页，同标题不同 ID 仍落入不同 Goods 目录（内部旧详情身份不暴露给前端）；快手 MD5 / 分页、拼多多大写 MD5 / list_id 分页、批量采集 30 上限 / 非法 ID 零下载 / 会话过期 410 / 权限与本地素材下载继续通过。运行测试需 PostgreSQL 测试库可用；本轮以 WSL UbuntuDev 中 Docker 容器和 `15432` 测试库完成全量验证。
- **浏览器复验**：隔离 Vite `15174` → 后端 `18081` → 本地契约桩 `19445` / 微信桩 `19446`，独立数据库 `product_warehouse_e2e_v12`（已删除）。Edge headless **26 / 26 checks 通过，browserErrors=0**，实际创建后清理测试商品 ID 4、5；新增断言两平台每张候选的来源链接文本「打开商城首页」，快手指向 `https://www.kwaixiaodian.com/`，拼多多指向 `https://mobile.yangkeduo.com/`；原 24 项跨页多选、Goods 下载、两平台各保存两件、自动下一件、退出保留和编辑保护回归通过。证据 `logs/verification/ui-v012-search.log`、`logs/verification/e2e-v012/ui-e2e-result.json`、`docs/screenshots/v0.12-*.png`。复验期间因 16 GB 主机内存紧张，隔离实例曾发生 Node/Java 内存不足，使用较小堆的隔离进程重新运行通过；这是测试环境资源事件，非产品断言失败。
- **响应实测与边界**：默认运行实例 `GET /api/products?page=1&pageSize=4` 启用压缩后 JSON 2,680 → 993 字节（-62.9%）；未声称低端设备或生产吞吐已测。默认入口最终已冷启动，健康检查 UP，`/actuator/info` 为 **0.12.0**，登录与旧 / 新接口装配正常。快手 / 拼多多只做本地契约桩验证，无真实线上联调；尚未实施 Element Plus 按需引入、大服务拆分、异步 outbox、Redis 会话共享等，已列入审计路线。真实微信同样未验收。详见 [docs/VERIFICATION.md](docs/VERIFICATION.md)。

### v0.11.0 验证摘要（历史，保留）

- **后端 / 前端构建**：`mvn -B package` 最终日志 `logs/verification/backend-v011-package.log`，产物 `backend/target/product-warehouse-backend-0.11.0.jar`（**69,180,057 字节，2026-12-23 20:45:19**），Surefire **53 tests / 0 failures / 0 errors / 0 skipped（15 个测试类）**。新增 `HotSearchIntegrationTest` 3 例；其中本地契约桩验证快手 MD5 签名 / 当前页游标、拼多多大写 MD5 / `list_id` 翻页、价格分→元与 64 位 ID 字符串、会话过期 410 / 非法 ID 零下载以及 Goods 仅经 `search/collect` 落盘。最终前端构建见 `logs/verification/frontend-v011-build.log`（**1752 modules / 6.80 s**，仅既有 chunk 大小提示；接口一览已含两个新端点，共 56 个）；`auth-agent` 未改、2 tests 本轮未重跑。
- **隔离浏览器 E2E**：Edge headless 连接 Vite `15174` → 隔离后端 `18081` → 本地搜索契约桩 `19445` / 微信契约桩 `19446`，独立数据库 `product_warehouse_e2e`、隔离 Goods 和临时媒体、伪造凭据；**24 / 24 checks 通过，browserErrors=0**。路径：原官方链接入口保留 → 快手关键词查找 / 签名桩响应 2 件 → 加载更多去重为 3 件且保留首件已选 → 跨页勾选 2 件 → 批量采集保存到各自 Goods 目录并带入新建首件 → 填通用 / 微信必填与 SKU 保存成功、自动载入第二件 → 保存一件后退出批次（已创建 1、其余 1 未保存）→ 拼多多查找两件显示完整 64 位字符串 ID 与两档价格 / 佣金 → 全选两件批量采集带入本地 2 图与 MP4 → 保存拼多多首件（`sourcePlatform=null`）并自动第二件 → 退出 → 编辑快手商品时关键词模式被提示不可用、不覆盖规格。证据 `logs/verification/e2e-v011/ui-e2e-result.json`、`ui-e2e.mjs`、`logs/verification/ui-v011-search.log` 与截图 `docs/screenshots/v0.11-*.png`。E2E 清理了临时商品；本地契约桩只证明请求形状与 UI 流程，不代表真实平台结果。
- **真实边界与最终启动**：未配置真实快手 / 拼多多凭据，未对真实开放平台响应做线上联调；快手列表按实际返回通常只有一张主图，拼多多佣金率 / 佣金与销量为平台公开提示或估算，库存 / SKU / 品牌 / 完整类目仍需人工核对。服务重启后关键词搜索会话清空，单实例内存会话不共享；不新增迁移（仍 V1–V7）。最终默认入口已成功冷启动（13 秒），`/actuator/info` 为 0.11.0，前端 200、管理员登录及关键词搜索端点鉴权装配通过；结果与边界见 [docs/VERIFICATION.md](docs/VERIFICATION.md) §5。

### v0.10.0 / v0.10.1 验证摘要（历史，保留）

- **后端 / 前端构建**：修正版本资源后最终 `mvn -B package` 通过，产物 `backend/target/product-warehouse-backend-0.10.0.jar`（**69,133,380 字节，2026-12-23 18:46:13**）；Surefire **50 / 0 / 0 / 0**，14 个测试类，构建耗时 45.469s，日志 `logs/verification/backend-v010-final-test.log`（此前 `clean package` 同样 50 / 0 / 0 / 0，日志 `backend-v010-package.log`）。相对 v0.9.0 的 42 tests 新增 8 个：Goods 下载 3、实时账号资料 / 规则 1、解析器 +1、微信同步 +3（视频分片、换绑保护、GIF 首帧转 PNG）；v0.9 原有生命周期 / 回滚测试继续通过。`auth-agent` 本轮未改、2 tests **未重跑**。最终 `pnpm --dir frontend run build` 成功（vue-tsc + vite，**1749 modules / 6.74s**，仅既有 chunk 体积提示），日志 `logs/verification/frontend-v010-build.log`；可见版本标签已统一为 v0.10.0。
- **动态规则与账号资料**：`WeChatAccountCatalogIntegrationTest` 用 SpringBootTest + 本地契约桩验证官方形状的类目树、运费模板 / 地址 ID 列表与详情、账号商品售后文本去重、规则请求数值 ID 及多类型 / 单位 / 选项 / 条件必填映射；非法类目 ID 在访问上游前返回 400。前端按当前所选微信店读取并在末级类目变化时加载规则；发货方式 = 快递时可选择从账号同步的运费模板；单号 / 多选 / 文本 / 整数 / 小数 / 单位与额外服务；必填与 OR-of-AND 条件即时校验；售后地址与售后文本从账号选择并保存。资料是实时读取而非新表复制；售后文本来自最近 2 页 × 每页 30 个账号商品的 `aftersale_desc` 去重，**没有独立官方售后模板接口**。
- **Goods 与视频**：`GoodsMediaIntegrationTest` 3 tests 用本地 PNG / JPG / WebP / MP4 与失败、伪装、重定向、超限响应验证每来源独立 `Goods/<标题片段_来源短哈希>/`、主图 / 详情图 / 视频命名、原字节落盘、路径穿越拒绝、私网 / 非默认端口拒绝和重新下载清理；解析器 11 tests（+1 覆盖微信 window.data 的图集 / 视频 / 封面 / 图标排除）。视频经 init → uploadpart → finish → getplayinfo 的临时 URL 提交 `head_videos`；稳定 uploadKey 可复用、清空发空 `video_url`；GIF 仅将首帧转 PNG，不修改 Goods 原件。
- **隔离浏览器 E2E**：Edge headless 1749 modules 前端 + 最终 clean package **之前**的同源码中间构建，Vite `15173` → 后端 `18080` → 本地契约桩 `19444`，独立数据库 `product_warehouse_e2e`、隔离媒体 / Goods 目录、测试专用伪造凭据；**20 / 20 checks 通过，browserErrors=0**。路径：解析本地公开商品页夹具 → 卡片显示 `Goods/e2e-goods/` 和 1 主图 / 2 详情图 / 1 视频 → 应用到新建（图、视频、属性及微信主图 / 详情图字段）→ 选实时账号与末级类目 → 规则显示材质必填、领型条件必填等，空必填 / 条件必填 / 尺码被拦 → 选材质 `涤纶`、填领型 / 尺码 / 额外服务 / 运费 / 售后 → 创建成功且上游收到 `cats_v2`、`attrs`、`sku_attrs`、`extra_service`、`express_info`、`after_sale_info`、图片与视频上传 → 编辑时账号锁定、规则与所选项回显 → 编辑态重新采集只更新宣传素材并保留 SKU / 属性 → 保存仅 update 所选账号一次。证据 `logs/verification/e2e-v010/ui-e2e-result.json`、`ui-e2e.mjs`、`wechat-stub.mjs`；截图 `docs/screenshots/v0.10-goods-result.png`、`v0.10-wechat-{catalog,rule,shipping-aftersale,edit-locked}.png`（已目视核验）。E2E 后隔离 18080 / 15173 / 19444 已停。最终 v0.10.0 jar 重新全测 / 打包后经默认 `.\一键启动.exe -NoBrowser -NoPause` **13 秒启动成功、再次启动 0 秒复用**；`/actuator/info` 为 0.10.0，admin 登录、微信资料与商品接口 smoke 均为 code 0，见 [docs/VERIFICATION.md](docs/VERIFICATION.md) §4.4。最终 v0.10.0 当前保留运行（后端 PID 22964 / 前端 PID 19308）。
- **已知边界 / 未验证**：**仅本地契约桩、隔离库、伪造凭据；没有真实商家凭据、真实商品 / 上传 / 审核验收。** 类目规则以官方公开文档与自写桩为准，灰度 `new_attr_list` 属性 ID 模式、复杂标题规则 / 资质未完整实现；真实店铺应先用测试店核实限流、权限与返回差异。售后文本不是官方话术模板，只汇总最近约 60 个账号商品中非空文本；模板 / 地址各最多读 100 条（超出 warning）。公网样例当前只公开一张海报，**Goods 只能下载公开响应实际暴露的白名单媒体，不绕过登录、不执行页面 JS、不保证每链接都有详情图 / 视频**；微信主图仍需 3–9 张时由用户补足。视频 500 MB / 180 秒规则、转码延迟与临时 URL 有效期未线上实测；GIF 静态首帧。同一商品的真实 listing 不可直接换绑账号；旧数据无 `sourceShopId` 仍向全部已配置启用微信店 fan-out，无跨店补偿。仍 Flyway V1–V7（无新表），MySQL 未实机，Docker 8088 仍为旧 v0.4.0 且新增 Goods 路径需配置持久化卷；抖音 / 快手仍 MOCK，PW-LAN 与认证助手本轮未重跑。详见 [docs/VERIFICATION.md](docs/VERIFICATION.md) §6 与旧版归档 [v0.9.0](docs/VERIFICATION_v0.9.0.md) / [v0.8.0](docs/VERIFICATION_v0.8.0.md)。
