# 产品仓库管理系统 — 对话交接摘要（2027-01-02，v0.25.5；工作副本 E:\DSH WorkState\Management Syetem）

> **2027-01-02 GitHub 上传完成（当前发布状态；覆盖下文历史“仅本地/未上传/暂停上传”状态）**：按用户要求已将发布源码提交 `main`（`9db754dc1c3ed26d138e955a5a32f4ab0634458f`）与 9 个 annotated tags `v0.22.0`、`v0.23.0`、`v0.24.0`、`v0.24.1`、`v0.25.0`、`v0.25.2`、`v0.25.3`、`v0.25.4`、`v0.25.5` 推送至公开仓库 `KiryuEmu/product-warehouse`。9 个正式 GitHub Release 均已发布，各含 3 项原始资产：安装器、同名 `.exe.sha256`、独立后端 JAR，共 27 项；**GitHub Latest = v0.25.5**。v0.25.1 是未交付的中间实测版，不单独发布。上传只归档已验证的本地构建，不改变各版本的功能/测试/未签名边界；v0.25.5 未重做真实微信重抓、全量101项或本版安装烟测。Release：https://github.com/KiryuEmu/product-warehouse/releases/tag/v0.25.5 。

> **2027-01-02 v0.25.5 小程序素材重复抓取改为按日期、按商品全称独立留档（当前最高优先级口径；已发布 GitHub Releases）**：用户反馈已抓取过的小程序商品再次抓取会提示失败，要求改为 `Goods/抓取日期/商品全称/`，每次重抓新建文件夹保存。原因定位到小程序没有公开 `sourceUrl`，role-aware 抓取沿用普通链接的「短标题_来源哈希」会让每次抓同一商品的目录相同；`downloadInto` 会清理该目录下 GENERATED_FILE，同目录重抓不再是独立留档，且存在目录竞争/清理或写入占用导致整体失败的风险。`GoodsMediaService.downloadWithRoles` 现只改走 `downloadSnapshot`：每次抓取原子创建全新目录，旧快照永不覆盖，历史文件夹不变。日期用本机日期 `YYYY-MM-DD`，名称取完整商品标题并做 Windows 安全清理；同日同名依次 `商品全称 (2)`、` (3)`… 最多9999次；NTFS 单个目录名最长255个UTF-16单元，超长标题/重名后缀在该上限内安全截断并保留代理对；保留设备名加 `_`，空标题回退。`urlOf` 逐段 URL 编码，`resolveLocalFile` 接受普通单层旧目录以及新日期/商品两层目录（总深度 Goods 下2或3段，逐段UTF-8解码并拒空白、`.`、`..`、内嵌斜杠/反斜杠/NUL，最终仍必须位于 Goods 根内）。普通官方商城/公开商品页的 `download(product)` 仍刷新原 `Goods/<短标题_来源哈希>/`，不影响既有公开链接功能；本版无数据库结构/API路径变更。
>
> **前端与验证**：`frontend/src/api/media.ts` 的 `captureKuaishouFromWechatWindow` 超时由 30s 调到 **300s**，覆盖窗口扫描默认约20s加多文件原图下载，避免重抓因旧超时误报失败；`WechatShareImportDialog.vue` 成功提示改为“本次主图/详情图/视频已保存为新的 Goods 快照”。新增 `GoodsMediaSnapshotTest` **5 tests / 0 failures / 0 errors**，既有 `GoodsMediaDownloadConcurrencyTest` **4 tests / 0 failures / 0 errors**（`logs\verification\v0255-*`、Maven surefire报告）。覆盖：完整长标题和同日(2)/(3)、旧目录字节不变、8线程并发唯一目录、非法字符/保留设备名/超长代理对、嵌套URL编码及各类路径穿越拒绝、旧单层兼容、普通下载原位刷新。后端打包 `-DskipTests package` 成功；前端 `vue-tsc --noEmit && vite build` 成功，仅保留 Vite 大 chunk 警告。
>
> **最终制品（本地）**：`dist\installer\ProductWarehouse-Setup-0.25.5.exe` **141,463,459 B，SHA-256 `ede1fd9797698232b535a8c028ed513a8748f4b612f8f016b3593322433f3269`**；`backend\target\product-warehouse-backend-0.25.5.jar` **68,140,871 B，SHA-256 `e8f301143aa315ee85a12e2400c593a27fc5d39d4f6a3d4517ea2256193ac1ad`**；随包认证助手 SHA-256 仍 `f363e116d8c4be194a5954238044c7412668e961c069e757af1c5e14b2a3ccf6`。manifest `version=0.25.5`、`builtAtUtc=2027-01-02T00:12:00.3334132Z`，`.sha256` 与实测一致。全项目版本标记已同步0.25.5（含一键启动脚本，保留其BOM）。**边界**：本版未在真实微信窗口重跑会新建外部目录的实机 E2E，也未重跑后端全部101例或全新Win10安装；9项为本次实际跑的后端定向测试，前次全量/安装/双机 LAN 证明是历史，不冒充本次结果。构建日志 `logs\verification\installer-v0255-build.log`（中途原生 stderr 被 PowerShell EAP 中止已重跑最终 exit0）、`v0255-backend-package.log`、`v0255-frontend-build.log`。安装包未签名，继续暂停 GitHub 上传。

> **2027-01-01 v0.25.4 双机 LAN 实测与安装包修复（上一版历史已验证口径；已发布 GitHub Releases）**：用户要求在虚拟机上实际测试局域网协同并迭代修复。已在同一 Windows 主机以 QEMU 11.2/WHPX 运行**两套相互独立的 Windows 10 Pro 22H2 x64 VM**（A：2 vCPU/3 GiB；B：2 vCPU/2 GiB；各自独立 60GB 动态盘、独立 MySQL、各自管理 NAT 与同一私有虚拟 LAN `192.168.250.0/24`，不是本机回环）。先升级两套旧安装（原 v0.25.3）到 v0.25.4，确认保留原有数据、版本与助手运行；节点 A `MHDL2J`（华东一号）ROOT `https://192.168.250.10:18443`，节点 B `5TCZYR`（华南二号）MEMBER `https://192.168.250.20:18443`，网络名「仓库局域网实测」；认证助手实际监听 peer TCP 18443 和 loopback control 18444，UDP 18445 discovery running/enabled。B 的真实 UI 以网络管理员 `lanadmin@mhdl2j` 登录成功，商品仓库显示源下发的商品。测试临时账号、防火墙和测试商品属于隔离 VM 范围，不外泄真实密钥。
>
> **根因与修复**：旧安装器只打业务后端，`app` 无 `pw-auth-agent.jar`；随包 JRE 也缺 `jdk.httpserver`。启用 LAN 时没有助手进程/18443 监听，旧手工调试日志可见 `NoClassDefFoundError ...HttpsConfigurator`。v0.25.4 在 `scripts/build-installer.ps1` 校验 `auth-agent/pom.xml` 版本同主版本、Maven 构建并复制 shaded `pw-auth-agent.jar` 进包、JRE jlink 增 `jdk.httpserver`、manifest `lanDiscovery` 如实标注随包 agent；`auth-agent/pom.xml` 从 1.0.0 统一到 0.25.4。`installer/runtime/one-click-start.ps1` 在首次配置补随机 `APP_NETWORK_AGENT_TOKEN`、默认 peer/control/discovery 端口与 `APP_NETWORK_ENABLED=false`（已有值绝不覆盖，不轮换既有 token/key）；启用时校验高熵 token、合法 advertise URL/可达端口，启动随包 agent，Bearer `/control/health` 等待最多30秒，日志 `auth-agent.out.log`/`auth-agent.err.log`，并保持 LAN-only 设置；`stop-installed.ps1` 同时停记录的 agent。版本字段/页脚/在包 README 同步 0.25.4。业务 Java、Flyway V1–V11、API 契约与默认单机模式均未改。
>
> **最终制品（实测哈希）**：`dist\installer\ProductWarehouse-Setup-0.25.4.exe` **141,452,294 B，SHA-256 `6362725c5dc189fb13ff926bc23c5b4c0af7df353109be9a3e9ad72a6cde272c`**；`backend\target\product-warehouse-backend-0.25.4.jar` **68,139,398 B，SHA-256 `558b6a1acc7c2f54d18c62483a3ba5cf5001bda3b11f51bdd0d1eff3aca9a98d`**；`auth-agent\target\pw-auth-agent-0.25.4-shaded.jar`（包内名 `pw-auth-agent.jar`）**12,551,202 B，SHA-256 `f363e116d8c4be194a5954238044c7412668e961c069e757af1c5e14b2a3ccf6`**。安装包未签名。`logs\verification\v0254-installer-build.log` 构建成功；认证助手 `v0254-auth-agent-test.log` **2 tests / 0 failures / 0 errors / 0 skipped / BUILD SUCCESS**；前端生产构建通过。后端业务源码未变；本版未重新跑全量后端测试，沿用 v0.25.3 的101 tests通过历史，不将历史结果写成新跑。
>
> **真实 LAN 验收摘要**：A 建网/创建测试商品（真实PNG/JPEG/MP4上传）、邀 B 加入；B 发现并加入，目录同步使 B 原单机 admin 无效（401），网络管理员可登录；A 列表新增 B 用户及一组/二组。下发/传输隔离收件箱在 B 为 PRODUCT/SHOP/MEMBER 三类；B PRODUCT 的引用为已收到商品，确认导入后 `DRAFT` 商品 id22 `productNo=P20270101-E3ADC029`、标题「LAN验收·蓝帆帆布包 A7K9」、2 SKU，源库存及状态未受影响，重复处理不新增。店铺 LAN验收·蓝帆杭州抖音店 owner/店铺归属和 B 成员归属正确；B导入后 inbox0/outgoing0，A源保持 READY。B 下载源 main PNG(1969 B SHA da17a7f6…)、detail JPEG(7884 B SHA0d2a2549…)、video MP4(1,128,375 B SHA0cd83d94…) 三个文件哈希与A逐字节一致；原始输出 `E:\DSH WorkState\VMwareWin10Test\logs\v0254-*.txt`，仓库证据 `logs\verification\v0254-vm-ui-receiver-product.txt`、截图 `docs\screenshots\v0.25.4-vm-receiver-imported-product.png`（实际 guest Edge渲染，v0.25.4/网络管理员/草稿/2SKU）。
>
> **边界/环境说明**：本次两节点是 QEMU/WHPX，不是 VMware，原始 VM 镜像在 `E:\DSH WorkState\VMwareWin10Test\vm`，**不得当正式交付或分发含测试密码/密钥的镜像**。测试 LAN 在主机私有隔离网段、Windows 防火墙仅临时对专用网18443 TCP/18445 UDP放行并在测试后清理规则；不能宣称公网零信任/任意NAT穿透/真实物理局域网规模测试。此前 v0.25.0–v0.25.3 是单节点历史；其中 v0.25.2 首次全新 Win10 QEMU 零安装通过，v0.25.3 为同测试VM覆盖升级；最终 v0.25.4 针对 LAN bug 真正复现与修复回归。保留云/平台凭证不外发；继续暂停 GitHub push/release。详细文档见下条及 VERIFICATION 顶部。

> **2027-01-01 v0.25.3 JWT 即时失效与媒体内容安全校验（当前最高优先级口径；已发布 GitHub Releases）**：真实 VM 安全验收发现旧 JWT 在自助改密/管理员重置密码或账号被停用后仍可调用接口，上传仅改扩展名+Content-Type 的文本可被当作图片保存。后端新增 Flyway `mysql/V11__jwt_token_version.sql`（`sys_user.token_version BIGINT NOT NULL DEFAULT 0`），签发/验签带代次；`UserAccountService` 在密码及状态安全变更时递增代次，`JwtAuthenticationFilter` 同时检查用户启用和代次匹配，`UserPrincipal` 将代次放 Auth details，`JwtService` 增加显式代次签发重载；停用后重启用不恢复旧 token。`MediaStorageService` 对上传内容做真实格式魔数/结构校验（不信任文件名和请求 Content-Type），文本伪装 PNG 返回 400「文件内容与扩展名不匹配，请上传真实的图片或视频文件」，真实 1×1 PNG 正常。`UserService` 改密递增代次；微信 outbox/同步任务改为持久化主体 ID 在处理器内重新读取，避免旧 token 跨异步线程校验及已被禁用的主体继续走任务；相关后端测试同步调整；最终源码后端全量 101 tests、Failures 0、Errors 0、Skipped 0、BUILD SUCCESS（`logs\verification\v0253-backend-tests-final5.log`，2027-01-01 19:45:13+08:00，早于最终打包 19:51:45）。
>
> **最终交付与本次真实验收**：`dist\installer\ProductWarehouse-Setup-0.25.3.exe` **132,915,519 B，SHA-256 `9135398bc4637bc32431ca8d6b41c4c2f3cde15285d17f79f1cb8a674e4512f1`**；`backend\target\product-warehouse-backend-0.25.3.jar` **68,139,400 B，SHA-256 `a3c7da34f3df692cdd2c9c9c4295513a11d2b90da578e23b0c7a19a0edb2a881`**。验收在已经完成 v0.25.2 从零首装的真实 Win10 Pro 22H2 x64 / QEMU 11.2 + WHPX / 2 vCPU・4 GiB VM 上进行：**覆盖升级，不是重新测首装**。升级前普通用户交互启动 v0.25.2 并预置/确认数据；VMware被UAC阻挡，实际仍QEMU不可冒充VMware。真实 v0.25.2 基线库：MySQL 8.4.11（33306/utf8mb4_0900_as_cs）、22表、Flyway V1–V10、15用户/20商品/20SKU/3店铺/2任务/8分发。复制最终安装包到 guest `C:\pwtest-transfer` SHA一致；普通非管理员 Limited 交互启动 `ProductWarehouse-Setup-0.25.3.exe /S`，START 19:59:31.15→DONE 19:59:54.44，**exit 0 / 23.29 s**。安装器未自动启动，显式启动后日志 **20:00:52 READY v0.25.3**（请求20:00:31.869，约20 s；Native MySQL 33306、backend8128/frontend4496/mysql1460）；guest实际安装的 jar 哈希与最终源一致。
>
> **实测结果/边界**：guest MySQL V11 success=1，`token_version` 为 bigint NOT NULL 默认0，原 V10 `package_kind varchar(16) NOT NULL DEFAULT 'PRODUCT'` 仍保留；22表，保留行数 sys_org1/sys_user15/product20/product_sku20/shop3/publish_task2/product_distribution8；安全测试后15保留用户代次均0、临时 audit 账号残留0。真实后端（非 H2 模拟）：健康匿名200；匿名 API文档401；管理员admin/123456登录200；临时账号登录/me200；管理员改密后旧JWT me401、旧密码401、新密码200；管理员停用200后旧JWT401、重置过的新密码登录403，重新启用后停用期JWT仍401；临时账号删除200、最后临时账号数0；伪PNG文本400、真PNG200 `image/png`。真实 Edge 截图 `docs\screenshots\v0.25.3-vm-login.png` 显示 v0.25.3/MySQL 8.4，dashboard 显示20商品/3店铺/2成功任务/0失败与 v0.25.3页脚，证明旧数据在升级后的真实 UI 可用。证据 `logs\verification\v0253-vm-*.txt`，其余原始日志在 `E:\DSH WorkState\VMwareWin10Test\logs`。**最终源码全量后端 101 tests/0失败/0错误/0跳过通过，迁移工具8项单测通过，V11真实MySQL e2e PASS（fresh SUCCESS、幂等 ALREADY_MIGRATED、篡改拒绝、--replace-target恢复、失败回滚）；最终同一安装包真实VM升级与安全回归通过。未做真实外部平台发布、未签名安装包、未 push/建 release。** 本次改后端pom/application.yml版本和前端/安装器元数据为0.25.3，迁移工具重新构建并 V11 e2e 通过。

> **2026-12-31 v0.25.2 原生 MySQL 运行版（上一版历史口径，已发布 GitHub Releases；已被顶部 v0.25.3 取代）**：按用户要求完成“干净 Windows 10、中低档虚拟机、从零安装”的真实测试，发现并修复 v0.25.0 的首次启动致命问题。根因是全新 Win10 没有全局 VC++，安装版随包 `mysqld.exe` 缺 `MSVCP140.dll`、`VCRUNTIME140.dll`、`VCRUNTIME140_1.dll`，launcher 报 `MySQL data initialization failed (exit -1073741515)`。`scripts/prepare-mysql-runtime.ps1` 现在把未修改的 Microsoft VC++ x64 **14.50.35719.0** 三个 DLL 随 MySQL `runtime\mysql\bin` 准备，`scripts/build-installer.ps1` 校验随包运行库；不需另装全局 VC++、更无 Docker/WSL/Redis/管理员依赖。`LoginView.vue` 的技术栈标识跟随数据库配置，MySQL 显示 `MySQL 8.4`（v0.25.1 中间实测发现旧 PostgreSQL 16 文案后修正），最终版号统一 **0.25.2**。详见 [VERIFICATION.md](VERIFICATION.md) 顶部。
>
> **交付与实测（最终 v0.25.2）**：`dist\installer\ProductWarehouse-Setup-0.25.2.exe` **132,899,348 B，SHA-256 `9ecdc144f569fc887ae5f90de8259972c4baea71d03629387669ea3543be814e`**；manifest version0.25.2、payload317,014,649 B、builtAtUtc `2026-12-31T14:51:07.6553731Z`；JAR `backend\target\product-warehouse-backend-0.25.2.jar` **68,138,070 B，SHA-256 `8a9be90ad66ad8bef22b1f066fb042e56728c7406357fab2b3fabe2d5cc4b76d`**。最终包构建 exit0、stderr 空（`logs\verification\v0252-build-installer-v3.out.log`；v2是补第三方声明前候选，不交付）。**最终包在新建的干净 Win10 Pro22H2 x64 / QEMU11.2＋WHPX / 2 vCPU、4 GiB / 新建60GB动态盘内，普通非管理员从零安装**：NSIS真实静默 `23:05:33.19→23:05:52.24`，exit0 **19.05s**；首启全空数据 launcher 自建 `.env`、数据目录并 `READY v0.25.2` **23:06:51，请求至就绪约32.9s**（backend5200/frontend7044/mysql33306）；health UP、info0.25.2、前端200、MySQL8.4.11 V1–V10全成功22表InnoDB、API 401/登录/admin/全空业务列表正确，真实Edge登录与仪表盘截图通过。客户机实际安装的JAR/README/第三方声明与最终源哈希一致，随包VC DLL版本/哈希核对，独立VC++产品0。证据 `logs\verification\v0252-vm-*.txt`、原始日志 `VMwareWin10Test\logs\v0252-final\`、截图 `docs\screenshots\v0.25.2-vm-login.png`、`v0.25.2-vm-dashboard.png`。
>
> **验证边界/口径**：用户点名 VMware，已取得校验哈希与签名的 Workstation Pro17.6.4 安装器，但当前会话无管理员权限、UAC不能放行，**实际用 QEMU11.2/WHPX，不冒充 VMware**。未做多机LAN或真实外部平台发布；安装包未签名。v0.25.0 的 **101后端测试/0失败**（真实MySQL）是同一业务代码的历史全量结果；v0.25.1/0.25.2只改版本元数据、运行库/打包说明及登录页技术栈文案，**没有宣称v0.25.2重跑过101项**，本轮新增证据是最终包真机首装/首启/全库迁移/API/UI。验收后已通过客户机 ACPI 正常关机，QEMU pid26112 六秒内退出、宿主确认无 qemu-system-x86_64 进程（`logs\verification\v0252-vm-shutdown.txt`）；VM磁盘与脚本保留在 `E:\DSH WorkState\VMwareWin10Test`（非交付目录，可追溯）。新对话仍先读 VERIFICATION 顶部。
>
> **上传/资料**：当时按此前要求暂停 GitHub 上传、提交仅本地；该历史状态已由本文件顶部 2027-01-02“GitHub 上传完成”取代，此后不要把“未推送”当成当前状态。`.env`、`data\mysql`、备份/旧PG卷不可删，不输出密码/密钥/token。历史 v0.25.0 的交付/实测及 v0.24.1 及更早记录保留在下文仅作基线；当前交付、依赖与验收以本顶部和 [VERIFICATION.md](VERIFICATION.md) 顶部为准。

> **2026-12-31 v0.25.0 原生 MySQL 运行版（历史，已被 v0.25.2 取代）**：用户反馈旧版反复重启仍卡 WSL/Docker，要求降低依赖、改用更简单快速的设计并数据库专用 MySQL。v0.25.0 移除默认运行时的 WSL 2 / Docker Desktop / PostgreSQL / Redis / 管理员依赖：安装包携带 jlink Java 21、Node.js、官方 **MySQL 8.4.11**；`scripts/prepare-mysql-runtime.ps1` 生成可离线使用的运行时；`installer/runtime/one-click-start.ps1` 首次启动初始化 `data\mysql`、随机凭据/密钥、自动空闲端口并同步 `.env`/CORS/代理；轻量内存替代 Redis 白名单缓存。升级先备份旧 `.env` 到 `data\backup\env-pre-mysql-<时间>.bak`，不自动删除旧 PostgreSQL 容器/卷，也不自动迁业务行，保留旧资料须独立 `migration-tool`。v0.25.0 最终旧包 `dist\installer\ProductWarehouse-Setup-0.25.0.exe` 132,767,691 B / SHA-256 `689764bbd534f20d07942fb3b06acdf95a69173cb392bd36dbfd9f594798a546`，旧JAR68,138,071B / `cfa80c98afa0182461efa6fa0a4ca14e2eeb30ac80f7c0e48a166a1003150a7`；只在本机覆盖及开发机真实MySQL验证，未干净机验收，在VM首启失败见本轮VERIFICATION。旧版源码增量：MySQL-first runtime-config/两份 one-click 仍UTF-8 BOM；后端MySQL驱动/Flyway V1–V10；受控LAN V10六表、101测试；migration-tool独立PG→MySQL CLI已做真实基线/夹具迁移、幂等/篡改拒绝/--replace-target/冲突回滚验证，不替代完整生产库预演。

> **2026-12-31 v0.24.1 覆盖升级热修（当前，已发布 GitHub Releases）**：用户反馈多次重启后首先卡在 `Checking Windows virtualization/WSL and Docker runtime (first-run preparation)...`，随后闪退；本地复现出升级时旧 JAR 仍被管理员权限的旧 Java 占用，旧停止逻辑把 `taskkill` 的“拒绝访问”当成已停止，删除 PID 文件后 NSIS 继续覆盖，最终 `app` 留下 v0.24.0 与 v0.24.1 两个 JAR，下一次启动报“Expected exactly one backend jar found (2)”。修复：新增 `installer/runtime/stop-installed.ps1`，用只读进程信息、实际端口和退出检测判断旧服务；需要时请求 UAC 后停止旧进程，无法确认停止返回退出码 2，NSIS 随即中止升级而不是复制出双 JAR；更新 `one-click-start.ps1` 的 Stop 同样验证结束状态并提权重试，更新期间保留旧 PID 状态，修复中止升级后的误报；启动日志不再只在文件重定向时写入，等待 Docker 时输出心跳。版本字段、安装包 README 同步为 0.24.1；业务 Java、API64、数据库迁移 V1–V9 未改。
>
> **v0.24.1 验证与交付（最终制品）**：后端 `92 tests / 0 失败/错误/跳过`；运行时配置 65、启动/停止修复回归 5、首次安装编排 30、Docker CLI 13 项全部通过；前端生产构建成功。最终安装包 `dist\installer\ProductWarehouse-Setup-0.24.1.exe` **118,820,876 B，SHA-256 `a9c0f7945b3e30ffeaa8c32ce0badee8ffa3f50a66099d8e33972fdcad48a55e`**；JAR `backend\target\product-warehouse-backend-0.24.1.jar` **69,293,838 B，SHA-256 `cb7b62b4fe0cd36c6be70401478a3aa74fc1caaa7afe23db0027fcb2505ccf69`**。在用户已安装的 v0.24.1 以管理员进程运行时，经历拒绝访问→请求 UAC→旧进程确实退出；同一新版本的普通实例也在 17:34:55 用最终短路径副本 `/S /D=E:\ProductWarehouse` 覆盖成功（exit0，26.55s），随后从安装根启动日志 `17:35:28 READY v0.24.1: ... (backend 14152, frontend 23348)`；health=UP、info=0.24.1、前端200；安装根唯一新 JAR，脚本/README 与交付源哈希一致，`.env` 私有数据库/Redis 保留。最终安装版当前保持运行 **http://127.0.0.1:5173/**。证据在 `logs\verification\v0241-*.log`；尚未在用户那台机器直接复测，不能把本地复现/提权实测等同于远端验证。详见 `docs\VERIFICATION.md`、`docs\INSTALLER.md` 顶部。
>
> **v0.24.0 首次安装自动准备修复与 Docker Desktop CLI 自动配置（历史记录，已发布 GitHub Releases）**：用户反馈（m03669/m03670）Windows 安装 v0.23.0 后显示“程序文件已安装，但运行环境准备未完成（退出码1）”，要求自动完成环境配置并设置 Desktop CLI；未拿到该目标机 `logs\setup-runtime.log`，不宣称已远程修复/实测该机。修复：`installer/runtime/setup-runtime.ps1` 遇到启用功能/WSL 安装后需要重启时保存续接进度并返回 `3010`，不再误报1；向导明确提示，重启后双击桌面「产品仓库」或重跑向导继续；`scripts/runtime-config.ps1` 与 `setup-runtime.ps1` 自动发现 per-user/all-users/自定义 Desktop 的 `docker.exe` 与 CLI 插件，尊重 `DOCKER_CLI_PATH`/`DOCKER_CLI_PLUGINS_EXTRA_DIRS`，写当前用户 PATH并接入当前进程；已装 Desktop 但 CLI 缺失时接受许可后修复，不覆盖已有健康自定义引擎。`scripts/one-click-start.ps1`、`installer/runtime/one-click-start.ps1` 均保持 UTF-8 BOM并接线续接/CLI；另新增 `scripts/test-runtime-docker-config.ps1`。业务/API64/迁移V1–V9未改；版本 poms、application.yml、package.json、LoginView/MainLayout/SetupView 统一0.24.0。
>
> **v0.24.0 验证与交付（历史）**：后端全量**92 tests/26类，0失败/错误/跳过，BUILD SUCCESS 52.771s**（低内存主机初次fork OOM，约束Maven/fork堆后通过）；JAR `backend\target\product-warehouse-backend-0.24.0.jar` **69,293,839B，SHA-256 `e03463d7a74aeb9e2d4dff7325e134fd7b8fd5a8308a61d22f6c65030a787610`**。前端1759 modules/built8.20s exit0。脚本测试**runtime-config65 assertions、runtime-setup27、docker-config13**全exit0；主机`-CheckOnly`仍识别健康自定义引擎。`dist\installer\ProductWarehouse-Setup-0.24.0.exe` **118,812,645B，SHA-256 `ee3bd83cc17a7880cb29397e321b6f83aa28ecd6d02701ec4cd7150d6018c8ec`**；manifest version0.24.0/stagedPayloadBytes226,481,525/builtAtUtc `2026-12-31T08:48:54.2409431Z`；7z解包221文件，关键脚本/README/JAR与源哈希相同，frontend30文件一致且编译JS仅v0.24.0标记。已用短路径副本标准NSIS `/S /D=E:\ProductWarehouse` 覆盖本地v0.23.0 exit0约20.5s；安装阶段新准备日志 Plan Ready/actions none/Host runtime ready，HKCU Version0.24.0 HostRuntimeReady1 PendingRestart0 PreparedVersion0.24.0；`.env` hash仍 `b070ec35c0642095cf72e10eb2a8f1d04057966ab34fd287050fd7aff461a2d8`，PG/Redis健康且卷保留。从安装根官方 `ProductWarehouse.exe` 启动：`16:50:44 READY v0.24.0: http://127.0.0.1:5173/ (backend 11484, frontend 19404)`，自带JRE/Node，health200 UP、info app.version0.24.0、前端200；安装版当前本地运行。证据 `logs\verification\backend-v024-test.log`、`backend-v024-package.log`、`frontend-v024-build.log`、`v024-test-runtime-*.log`、安装根同日志。

> **以下为 v0.24.0 及更早历史记录；当前状态以本顶部 v0.24.1 为准。**

> **2026-12-31 v0.23.0 数据库自动配置与端口自动选择（历史记录，已发布 GitHub Releases；已并入 v0.24.0）**：用户要求“数据库自动配置、端口自动选择功能完善”。源码与安装版启动器共用 `scripts/runtime-config.ps1`（安装 stage 中随 `scripts/` 分发）；`scripts/one-click-start.ps1` 以 `POSTGRES_PORT`、`REDIS_PORT`、`SERVER_PORT`、`DEV_FRONTEND_PORT` 为四角色首选键，`installer/runtime/one-click-start.ps1` 用 `FRONTEND_PORT` 而不是 `DEV_FRONTEND_PORT`（源码 `.env` 中残留的 `FRONTEND_PORT=8088` 与动态源码端口无关）。启动时检测占用/无效/角色重复/自有 Docker 发布端口；空闲或属于本项目的 PG/Redis 端口复用，不重建容器/卷，占用时向后选空闲端口，避免抢占其他角色所需端口；原子改写 `.env`（保留注释、其他键、密钥）。同步本机 `DB_URL`（外部主机不改）、`APP_CORS_ALLOWED_ORIGINS`（保留外部来源）、`VITE_PROXY_TARGET`；日志 `Runtime configuration updated: PostgreSQL x->y, Redis x->y, backend x->y, frontend x->y...`。
>
> **首次数据库配置**：`Initialize-RuntimeEnvironmentFile -Path -TemplatePath` 仅当 `.env` 不存在时从模板创建，随机生成独立的 PostgreSQL/DB 密码（24字节hex，两处相同）、Redis 密码（24）、JWT 密钥（48）、微信凭据密钥（32），UTF-8 无 BOM 原子落盘；已有 `.env` 不轮换密钥。源码脚本 `Import-ProjectEnv` 已接线；安装版此前已有随机密钥初始化，现有配置保持不变。`.env` 不入 Git，不打印密钥。
>
> **验证（自动化）**：后端 `mvn -B test` 92 tests/26类，0失败，BUILD SUCCESS 01:12；前端 `pnpm run build` 1759 modules transformed，built in 14.05s 成功；`scripts/test-runtime-config.ps1` **65 assertions PASS**（新随机密钥格式/一致性/独立、模板注释/BOM保留、已有配置哈希不变、端口与其他单元）。日志在 `logs/verification/backend-v023-test.log`、`frontend-v023-build.log`、`runtime-config-v023-test.log`。源码真机：旧安装版 v0.22.0 占用8080/5173，一键启动自动选后端8081、前端5174，DB/Redis保持15432/16379，服务就绪并版本0.23.0；停止后停止记录在 `runtime-v023-stop.log`。源码 `.env` 现为 `SERVER_PORT=8081`、`DEV_FRONTEND_PORT=5174`、CORS/proxy已同步，密钥不变。
>
> **验证（安装包与真机）**：`dist\installer\ProductWarehouse-Setup-0.23.0.exe` **118,808,419 B**，SHA-256 `270c1d54cb6ae37fc5e19d140475c48e4a85fd46a2a09c1d06683c18ac365c70`；`.sha256`、manifest（stagedPayloadBytes226,459,557，builtAtUtc2026-12-31T08:18:53.7974726Z）一致。首次打包 NSIS 在本机 `deflateToFile fwrite` 失败，删半成品重试成功。原包短路径副本 `E:\PWSetup-v023-test.exe`（哈希同）`/S /D=E:\ProductWarehouse` 标准安装 **exit0，21.5s**；停旧 Java/Node，安装 VERSION=0.23.0、唯一新 JAR 69,293,839B SHA-256 `73aafa4024c10dbf0a8fa22448be742223c253ab7de2b0ea8f7727b56ef070cf`，安装版脚本/README与源匹配；测试副本已删除。升级前后 `.env` 哈希均 `b070ec35c0642095cf72e10eb2a8f1d04057966ab34fd287050fd7aff461a2d8`（1,569B）；PG/Redis 容器ID与创建时间未变、healthy；PostgreSQL `pw_admin/management_system` 仍20个表、9条成功迁移。
>
> **安装版真实端口回退与恢复**：停旧服务后，用回环监听器临时占用8080/5173，启动安装版：`launcher.log` 16:20:04 记录 PostgreSQL 25432->25432、Redis 26379->26379、后端8080->8081、前端5173->5174，`16:20:20 READY v0.23.0: http://127.0.0.1:5174/ (backend 23312, frontend 21000)`；health/info(8081)200版本0.23.0、前端200；`-Stop` 用实际端口停止。随后把 `.env` 字节恢复为升级前原件（hash再核对），正常启动：`16:20:43 READY v0.23.0: http://127.0.0.1:5173/ (backend 29320, frontend 9656)`；health(8080)=UP、info=0.23.0、前端200标题产品仓库。**当前安装版v0.23.0保持运行5173/8080；源码一键栈已停止；开发Docker栈保留。** 证据 `logs\verification\v023-autoconfig-evidence.json`、安装根 `logs\launcher.log`。
>
> **文档/交付状态**：`README.md`、`docs\USER_GUIDE.md`、根 `使用说明.md`、`dist\installer\产品仓库管理系统使用说明.md`、`installer\README-INSTALL.txt`、`docs\VERIFICATION.md`、`docs\INSTALLER.md`、`docs\HANDOFF.md`、`docs\PRODUCT_SUMMARY.md` 已写 v0.23.0（安装/说明副本同步 hash 见 VERIFICATION）。版本字段统一0.23.0；API仍64、迁移仍V1–V9，业务代码未改。此次仅本地提交，不push、不创建GitHub release，沿用用户先前“暂停上传”要求。安装stage `installer\build\` 仅临时生成，提交前清理。

> 给新对话：先读本文件；再读 [VERIFICATION.md](VERIFICATION.md)（顶部 v0.25.0 当前记录；其下 v0.24.1、v0.24.0、v0.23.0、v0.22.0 与 v0.21.1 历史基线）→ [USER_GUIDE.md](USER_GUIDE.md)（v0.25.0 用户说明）→ [WECHAT_KUAISHOU_WINDOW_PLUGIN.md](WECHAT_KUAISHOU_WINDOW_PLUGIN.md)（插件说明，仍为 v0.19.0 实测）→ [README.md](../README.md) 顶部 → [ARCHITECTURE.md](ARCHITECTURE.md) 顶部 + §29 → [API_LIST.md](API_LIST.md) 顶部 + §18。历史归档只在追溯时看：`VERIFICATION_v0.21.0.md`、`VERIFICATION_v0.20.0.md`、`_v0.19.0.md`、`_v0.18.0.md` 等；不要通读旧归档。注意：本文件下方 §1–§5 大量为 v0.21.1 当时记录，活动路径与版本以本顶部记录及 README 为准。
>
> **2026-12-31 v0.22.0 首次安装运行环境准备（历史记录，已并入 v0.23.0 安装包；已发布 GitHub Releases）**：用户需求“添加初次安装流程：初次安装将虚拟机服务、docker desktop等流程准备完毕”。新增 `installer/runtime/setup-runtime.ps1`（PS5.1，仅ASCII，552行）：状态检测/决策/提权编排/日志/退出码；NSIS 安装阶段自动 `-EnsureReady -AcceptDockerLicense`，图形启动器每次前置快速检查并处理待续接；`/SKIPRUNTIME` 仅测试逃生；重启后再次启动继续。健康 Docker+Compose v2 直接复用；不覆盖已有不可用的自定义引擎，而是给出阻塞项。无健康引擎且无自定义 daemon 时，先必要 UAC 提权启用 `Microsoft-Windows-Subsystem-Linux`/`VirtualMachinePlatform`（DISM /NoRestart），更新/安装 WSL（`--install --no-distribution`），再从 Docker 官方下载安装包、验证有效 Authenticode 且签名者含 Docker，静默 `install --quiet --accept-license --backend=wsl-2`。退出码0就绪、3010重启、5 UAC取消、1失败。脚本对失败的下载/签名/命令留日志并给可手工重试路径；具体实现可读脚本及 `scripts/test-runtime-setup.ps1`（23 PASS）、`docs/INSTALLER.md`、`docs/USER_GUIDE.md` 当前节。
>
> **v0.22.0 已做真实验证**：后端92 tests/26类通过、前端构建成功；`setup-runtime.ps1 -CheckOnly` exit0约6.24s、`-EnsureReady -AcceptDockerLicense -Quiet` exit0约7.41s，在本机 admin=False、WSL3.0.5.0、自定义 Docker `D:\dev-tools\bin\docker.cmd` 29.1.3、Compose2.40.3均识别，actions none。生成 `dist\installer\ProductWarehouse-Setup-0.22.0.exe` 118,816,978B SHA256 `dd461d5399c476ff3ee090ce0f2ba905091d0386e594ef37ca62e6425300720b`、同目录 `.sha256` 与 manifest 一致（stagedPayloadBytes226,442,890, builtAtUtc2026-12-31T07:51:09Z）。用原包短路径副本 `E:\PWSetup-v022-test.exe` 标准NSIS `/S` 覆盖 `E:\ProductWarehouse` exit0，实际运行运行环境准备（host ready no-op）并写 HKCU `HostRuntimeReady=1,HostRuntimePendingRestart=0,HostRuntimePreparedVersion=0.22.0`；.env SHA256保持 `b070ec35…a2d8`；旧安装实为v0.21.1已更新为0.22.0。桌面快捷方式实际启动，启动根 `logs\launcher.log`: `2026-12-31 15:52:45 Starting private...`, `15:52:45 Checking Windows virtualization/WSL and Docker runtime (first-run preparation)...`, `15:52:52 Host runtime preparation reports Docker and Compose v2 ready.`, `15:53:13 READY v0.22.0: http://127.0.0.1:5173/ (backend 14144, frontend 10676)`；前端200、health UP、info app.version0.22.0。安装后 setup-runtime.log 15:52:11 mode=ensure admin=False -> 15:52:25 Plan: Ready; actions:none -> Host runtime is ready。测试副本已删除。真实安装版现为v0.22.0，应用当前保持运行，数据库卷保留；开发8088保持运行。
>
> **验证边界（必须如实）**：本机已有 WSL/健康 Docker，真实走的是检测/就绪复用/安装后启动；**真正全新机器上的 UAC 提权、DISM 启用功能、WSL 下载更新、Docker Desktop 下载/签名校验/静默安装、重启续接未实机执行**，只通过23项mock/编排测试与NSIS编译验证。未做卸载/重装、未重跑业务E2E，不能宣称“所有新机首次安装已实机通过”。安装版是未签名exe；Docker官方下载会按Docker许可；硬件虚拟化必须固件开启。
>
> **v0.22.0 测试/产物证据**：`logs\verification\backend-v022-test.log`（92 tests/26类0failure），`backend-v022-package.log`，`frontend-v022-build.log`（29.06s），`installer-v022-build.log`，`setup-runtime-v022-check.json/.log`、`setup-runtime-v022-ensure.log`，`v022-runtime-bootstrap-evidence.json`；安装根 `E:\ProductWarehouse\logs\setup-runtime.log` 与 `launcher.log`。新jar `backend\target\product-warehouse-backend-0.22.0.jar` 69,293,838B SHA256 `fb6fcb84f2be8983b09b5bf3da49ac5f98d3c2ad16845cc3fe21c22a58bf9ab0`。安装后JAR/README/setup脚本哈希与源匹配。README、HANDOFF、VERIFICATION、INSTALLER、PRODUCT_SUMMARY、GITHUB_RELEASES 的 v0.22 状态在顶部注明；USER_GUIDE/根使用说明/dist说明三份同步（26,535B SHA256 `ecb07842…e9bc`），INSTALLER/PRODUCT_SUMMARY其余正文仍v0.21.1基线仅作存档。本轮本地commit（不push，不创建GitHub release）。注意NSI必须有UTF-8 BOM，apply_patch会剥BOM；`scripts\build-installer.ps1`本身已支持新脚本，保留参数/校验，并用默认已构建jar/dist打包成功。
>
> **2026-12-30 v0.21.1 桌面启动热修（历史）**：修复 Windows 图形启动器（`/target:winexe` 无控制台）设置 `Console.Title` 抛 `IOException` 导致双击桌面快捷方式无反应。仅启动器、版本号和相应说明变化，业务代码、接口、数据库均未改。已在本机原安装目录 `E:\ProductWarehouse` 完成标准 NSIS `/S` 静默覆盖；v0.21.1 证据保留 `logs/verification/v0211-nsis-install-evidence.json`。
>
> **2026-12-30 目录迁移（最终位置）**：项目工作副本已整体迁至 `E:\DSH WorkState\Management Syetem`，这是当前唯一保留的本地工作副本。Git 仓库、本地数据、构建产物、Docker 命名卷与前端依赖已随迁；源与目标的文件哈希、Git 基线已核验，前端依赖已按锁文件刷新并构建成功。`management-system` 的 `ms-*` 容器从新目录启动，当前入口为 <http://127.0.0.1:8088/>；下文一键启动/5173 记录是源码开发版说明，Docker 开发栈的实际情况见本记录。本文活动路径已更新，`VERIFICATION_v*.md` 等历史归档保留旧路径原文。

## 0. 新对话启动提示词（可直接复制粘贴）

```text
你是“产品仓库管理系统”的接手开发，继续上一轮开发。

项目真实目录：E:\DSH WorkState\Management Syetem（注意拼写 Syetem）。
它不在会话默认工作目录下；不要改 C:\Users\gwy20\Documents\deepseek-harness\default-workspace 里的 product-warehouse 骨架。

请先按顺序读：
1. E:\DSH WorkState\Management Syetem\docs\HANDOFF.md（本交接摘要）
2. E:\DSH WorkState\Management Syetem\docs\VERIFICATION.md（当前 v0.24.1 验证）
3. E:\DSH WorkState\Management Syetem\docs\USER_GUIDE.md（使用说明）
4. E:\DSH WorkState\Management Syetem\docs\WECHAT_KUAISHOU_WINDOW_PLUGIN.md（插件说明）
需要时再看 README.md、ARCHITECTURE.md §29、API_LIST.md §18。
不要读旧的 VERIFICATION_v*.md 归档，除非需要追溯。

当前版本 v0.24.0：修复首次安装需要重启时的退出码1误报并续接，自动配置 Docker Desktop CLI；保留 v0.23.0 数据库自动配置/端口自动选择、v0.22.0 首次安装运行环境准备、v0.21.1 无控制台启动器修复。
业务基线与 v0.21.0 相同：单机默认仅 admin / 123456、登录页无快捷登录/预填、人员管理可编辑/重置密码/删除、旧演示账号已一次性归并。
v0.24.0 后端 92 tests/26 类通过，前端 1759 modules 构建成功，脚本测试 65+27+13 全通过；新安装包已在本机 E:\ProductWarehouse 就绪宿主上标准 NSIS 覆盖 exit0，启动日志 READY v0.24.0、health UP、info 0.24.0。全新机 UAC/DISM/WSL/Docker安装/真实重启续接仅自动测试验证，用户目标机需看 logs\setup-runtime.log。
已安装版入口 http://127.0.0.1:5173/（后端 8080）；开发 Docker 栈 http://127.0.0.1:8088/。源码一键启动：E:\DSH WorkState\Management Syetem\一键启动.exe -NoBrowser -NoPause（首选端口冲突时读取日志实际地址）。
构建/测试前先看 HANDOFF.md 的内存注意事项。先确认服务与文档状态，然后等我的下一步需求；不要重做已完成内容。
```

## 1. 项目位置与事实来源

| 项 | 值 |
| --- | --- |
| 真实项目根 | `E:\DSH WorkState\Management Syetem`（拼写确为 **Syetem**，路径含空格，命令中要引号） |
| 会话默认 cwd（非项目目录） | `C:\Users\gwy20\Documents\deepseek-harness\default-workspace`（仅临时运行；不要改其中的 `product-warehouse` 骨架。项目真实目录在 E 盘） |
| 当前版本 | **v0.23.0**（2026-12-31 数据库自动配置与端口自动选择；功能基线 v0.21.0；安装版已实测升级） |
| 当前服务 | 迁移后本地 Docker Compose `full` 开发栈前端 <http://127.0.0.1:8088/>，`ms-*` 仍保留。v0.21.1 实际安装副本 `E:\ProductWarehouse` 实测使用 bundled JRE/Node，入口 <http://127.0.0.1:5173/>、后端 8080；它使用 Docker 项目 `product-warehouse-installed`（PostgreSQL 25432、Redis 26379），不要与开发容器混淆。会话切换后先核对 `/actuator/info` 的 `app.version` |
| 启动/停止 | `cd 'E:\DSH WorkState\Management Syetem'; .\一键启动.exe -NoBrowser -NoPause`（无窗口会阻塞到就绪，约 13–16 秒）；停止 `.\一键启动.exe -Stop -NoPause`（只停后端/前端，DB/Redis 保留） |
| 本机安装副本 | `E:\ProductWarehouse`（v0.23.0，2026-12-31 标准NSIS升级实测）。启动桌面快捷方式「产品仓库」即运行安装根 `ProductWarehouse.exe`，再启动 `runtime\jre` 的 Java 与 `runtime\node` 的前端；入口以安装根 `logs\launcher.log` 的 READY 为准（默认5173、后端8080；占用自动换端口）。当前保持运行5173/8080。安装版与源码开发实例不要混为同一进程或数据库。 |
| 健康/版本 | `GET http://127.0.0.1:8080/actuator/health`、`GET /actuator/info` → `app.version` |
| 登录 | **当前默认库唯一账号 `admin` / 密码 `123456`**（角色 ADMIN、显示名系统管理员、受保护）。旧默认密码 `Admin@123456` 已失效。角色定义仍为 ADMIN/SUPERVISOR/TEAM_LEAD/MEMBER，供 admin 新建下级使用；没有注册入口 |
| 数据库 | PostgreSQL 16 `127.0.0.1:15432/management_system`（`pw_admin`，密码在 `.env`，勿写出来）；Redis 16379（`.env` 端口/密码）。Docker WSL；容器 `ms-postgres`、`ms-redis` |
| 迁移 | Flyway PostgreSQL/MySQL V1–V9；v0.21.0 无新迁移（旧账号归并由 DemoDataInitializer 启动逻辑完成） |
| 接口数 | **64**（60 业务 + 4 系统；13 公开 / 51 需鉴权）；`frontend/src/data/apiList.ts` 64 条；`API_LIST.md` 总表 1–64 |
| 当前默认库（升级后） | `sys_user=1` 仅 admin、product=5、shop=4、publish_task=0、product_listing=1、wechat_sync_job=3、product_distribution=0、shop_distribution=0；5 商品/4 店铺 owner 全为 admin(id=1)。此前 6 个演示账号升级时已归并；不要重复清理或误删现有商品/店铺。备份在 `logs/backup/management_system-before-v0.21.0.dump`（68,543 B，SHA c043f39a…e6cf43） |
| 测试库 | `management_system_test`：`application-test.yml` 设 `seed-demo-team: true` 保留旧的六账号夹具，供 92 个测试/26 类使用；测试库仍有大量历史 test 数据与 jobs。只有测试 profile 才用 legacy 六账号；默认 profile `seed-demo-team=false` |

## 2. 产品整体与近期版本

- 产品是给电商运营团队用的**产品仓库系统**：统一沉淀商品资料（标题/上架名称、SKU、图片/视频等），分层账号（管理员→主管→组长→组员，无自助注册）、RBAC + 汇报链数据范围、商品/店铺下发、发布/下架异步任务、官方商城采集、微信小店官方商品同步、AI 素材、可选 PW-LAN 局域网协作。默认单机、种子默认仅 admin。
- 后端 `com.productwarehouse` 模块化单体 Spring Boot 3.5 / Java 21 / Maven；前端 Vue 3.5 + Vite + TypeScript + Element Plus + Pinia；`auth-agent` 独立认证助手；`tools/` 桌面插件脚本；`Goods/` 采集媒体目录。
- 用户偏好：实际完成并测试，不只给方案；中文回复；**下载媒体要原始 CDN 原文件，不要转码/修改版**；审批 never ask；U 盘物理密钥+程序自加密、GitHub 集成继续预留。
- 近期版本（越上越新）：
  - **v0.21.1（当前）**：Windows 安装版图形启动器热修（无控制台保护 `Console.Title`、异常不再中止启动）；业务功能/接口/数据库不变。92 tests/26 类、前端构建通过；官方安装包完成标准 NSIS `/S` 静默覆盖，桌面快捷方式真实启动自带运行时、健康 UP、Chrome 可见 v0.21.1；见当前 `VERIFICATION.md`。
  - **v0.21.0（功能基线）**：登录页去快捷登录/预填；默认唯一 admin/123456；旧 5 演示账号一次性归并 admin（保留商品/店铺）；用户可修改姓名/重置密码/删除（含依赖保护）；新增完整 Markdown 使用说明；同目录交付 mdview 2.0.45。92 tests/26 类、E2E9/9、smoke8/8；见归档 `VERIFICATION_v0.21.0.md`。
  - **v0.20.0**：下发商品「复制本地」可编辑；商品列表摘要投影 + SKU 聚合（实体加载 1068→18，中位 70.0→40.5ms）；接口62；归档 `VERIFICATION_v0.20.0.md`。
  - **v0.19.0**：窗口媒体抓取（主图9/详情11/视频1，Goods 21文件，21/21 SHA一致）；插件文档仍为 v0.19.0 当前实测；归档 `VERIFICATION_v0.19.0.md`。
  - v0.18.0：窗口 UIA 文本；v0.17.1：快手纯文字分享；v0.17.0：微信分享导入；≤v0.16各归档。

## 3. v0.21.1 当前热修与 v0.21.0 功能基线——最重要

### 3.0 v0.21.1 桌面启动热修与实测（当前）

- **原始现象与根因**：v0.21.0 的 `scripts/build-installer.ps1` 用 `/target:winexe` 编译 `launcher/OneClickLauncher.cs`，桌面/开始菜单直接启动时没有控制台；入口无保护执行 `Console.Title = stop ? ... : ...` 抛 `IOException`（底层 0xE0434352）。旧安装版双击无界面、`logs` 无 `READY`，开发机从有控制台的 shell 启动不能代表真实快捷方式路径。v0.21.1 将该标题设置包在 `try/catch (IOException)` 与 `catch (PlatformNotSupportedException)` 中，标题纯装饰，失败不阻止后续 `one-click-start.ps1`。业务代码、API（仍64）、数据库（仍V1–V9）未改。
- **版本/产物**：`backend/pom.xml`、`application.yml app.version`、`backend/Dockerfile` jar名、`frontend/package.json`、`MainLayout.vue`/`LoginView.vue`/`SetupView.vue` 版本字样统一 0.21.1；`README.md`、`docs/USER_GUIDE.md`、根 `使用说明.md`、`installer/README-INSTALL.txt` 已写热修/版本；`docs/VERIFICATION.md` 当前为 v0.21.1，旧 v0.21.0 报告归档 `VERIFICATION_v0.21.0.md`。
- **后端测试**：`logs/verification/backend-v0211-test.log`：`mvn -B test`，**92 tests / 26 类，0 failures / 0 errors / 0 skipped，BUILD SUCCESS**，Total time 00:48.685s。未新增业务测试（不改业务逻辑）；前端 `logs/verification/frontend-v0211-build.log`：**1759 modules / built in 6.87s**，仅有既有 chunk 提示。
- **JAR**：`backend/target/product-warehouse-backend-0.21.1.jar` **69,293,839 B**，SHA-256 `fdc15daebb36c04801a800b1f0a58b6d7feb1712b228b864488264e410691cee`；`backend-v0211-package.log`。旧 0.21.0 jar 仍在 target 作历史。
- **安装包**：`dist/installer/ProductWarehouse-Setup-0.21.1.exe` **118,802,578 B（约113.3MiB）**，SHA-256 `185b370693da272acde79ebaf143138b7d18956622c3e10d389c41a94cb621bb`，PE ProductName产品仓库管理系统、ProductVersion/FileVersion 0.21.1；`.sha256`、manifest（bytes同上、stagedPayloadBytes226,413,324、builtAtUtc2026-12-30T11:54:13.0660705Z）三方一致。`logs/verification/installer-v0211-build.log` exit0。v0.21.0 及更早安装包仍保留在目录中作历史，不覆盖。
- **实装过程（最终成功路径）**：最初从较深原路径运行图形向导遇到 TEMP/目标 exe 写入失败，曾用同次构建产物手工等价覆盖恢复（官方手工编译启动器探针 SHA-256 `da71785f…e4f3`；该手工产物不是最终交付件）。随后把原安装包（SHA-256 `185b…21bb`）复制为短 ASCII 路径 `E:\PWSetup-v0211-test.exe`，在旧版 Java/Node 已停止状态执行 `Start-Process ... -ArgumentList '/S' -PassThru`，**标准 NSIS 安装器 exit 0**：20:46:53/54 停止旧前端/后端并替换安装根官方启动器（25,600B，SHA-256 `772cff26…71f187`）、v0.21.1 JAR、30 文件前端、内置 runtime、脚本；HKCU Version/卸载项 DisplayVersion 均 0.21.1，桌面/开始菜单快捷方式由安装器生成。测试复制件已删除，交付 exe 未变。
- **数据保留/启动实测**：安装后 `.env` 仍 1,569B、SHA-256 `b070ec35…a2d8`、最后修改19:42:19；安装版 `product-warehouse-installed` 的 PostgreSQL/Redis 仍 healthy，数据库卷 `product-warehouse-installed_pgdata`，Flyway 最大成功版本9，`sys_user=1`、业务表当时为空。标准安装后从停止状态于20:47:34运行桌面快捷方式「产品仓库」，官方启动器 PID8556 拉起服务后退出；安装根 `logs/launcher.log`：`2026-12-30 20:47:46 [INFO] READY v0.21.1: http://127.0.0.1:5173/ (backend 16528, frontend 14968)`。实际 Java/Node 来自 `E:\ProductWarehouse\runtime\jre\bin\java.exe` 与 `runtime\node\node.exe`；前端200标题产品仓库，health 200 UP，info `app.version=0.21.1`，无 token `/api/products` 401；Chrome 为工作概览、admin、侧栏 v0.21.1。证据 `logs/verification/v0211-nsis-install-evidence.json` 与 `v0211-nsis-installed-dashboard.webp`；手工阶段旧证据仍在 `v0211-installed-runtime-evidence.json`。未再验证交互向导、卸载/重装、安装版内整轮业务 E2E。

### 3.1 登录页与单管理员（已验证）

- `frontend/src/views/LoginView.vue`：删除 `DemoAccount`、`DEMO_PASSWORD`、`demoAccounts`、`quickLogin`、本地 `.demo-block` 一键登录卡片；表单 username/password 初始均为空（不预填）；文案提示初始管理员 admin。PW-LAN 原 `.demo-block.network-accounts` 改为 `v-if="networkMode"`，只在网络开启/初始化时显示原「网络账号 · 点击填入」列表（只填登录名、不填密码、不自动登录；本轮未删该网络功能）。旧 demo CSS 可能残留但无元素/无功能影响。
- 默认唯一账号 `admin / 123456`；显示名「系统管理员」，角色 ADMIN，受保护。管理员不能从人员管理页面修改/删除自己；没有管理员自助改密界面。弱密码仅适合可信本机/内网，不外露端口。
- 新库种子：`DemoDataInitializer.seedSingleAdmin()` 只创建总部、15权限、4角色、admin；**无演示商品/店铺**。空库实测 users1/roles4/orgs1/products0/shops0（`v021-fresh-seedcheck.json`，临时库已删）。
- 旧默认库归并：`AppProperties.seedDemoTeam=false` 默认；`application-test.yml` true（只测试 legacy 六账号 fixture）。`DemoDataInitializer.consolidateLegacyDemoAccounts()` **只当非管理员用户名恰好是旧五项 `{supervisor,leader,leader2,member,member2}`** 时触发：`product/shop/publish_task` 的 owner_id+org_id→admin；删除涉及这些用户的 product/shop_distribution；下级 parent_id 暂挂 admin；删 5 个用户（sys_user_role 级联、network_account FK CASCADE）；admin ACTIVE 且 passwordHash 重置为 `123456`。非该精确集合只 log 不清理（之后 admin 新建的账号不会被重启误删）。
- 默认库实际升级（11:42 左右）：日志 `Consolidated 5 legacy demo accounts into admin...`；pre 6 users/5 products/4 shops/dist2+1, post users1/products5/shops4/owners全1/distributions0、listing1/jobs3保留。旧密码 401、新密码 200。**备份 `logs/backup/management_system-before-v0.21.0.dump` 保留供回滚**。如需再次改变归并策略，先备份默认库。
- 重启不误删：新建临时 `persist114443`（主管 id13）→多次重启仍在并可 InitPass 登录；日志不再 Consolidated，提示 not legacy fixture；随后已 DELETE，usersAfterCleanup=["admin"]（`v021-restart-persistence.json`）。勿再创建测试用户留在默认库。

### 3.2 用户修改/删除（v0.21.0 新增）

- **PUT `/api/users/{id}`**（`user:manage`，单机）：`UpdateUserRequest{displayName @NotBlank @Size60, password 可空}`；password 非空须 `^(?=.*[A-Za-z])(?=.*\d).{8,64}$`，空/nil 不改；仅改 displayName 和可选密码 BCrypt；**不改 username/roles/parentId/orgId**。不能改自己（409 `不能修改当前登录账号`）、不能改 ADMIN（403 `管理员账号受保护，不能修改或删除`）、不在可见范围 404。网络模式两个端点返回 400（账号由网络目录管理）。重置后旧密码立即失败，已签发 JWT 到期前仍可能有效（无黑名单）。
- **DELETE `/api/users/{id}`**（`user:manage`，单机）：保护同 update；依次检查下级账号（`SysUserRepository.countByParentId`）→商品（`ProductRepository.countByOwnerId`）→店铺（`ShopRepository.countByOwnerId`）→发布任务（`PublishTaskRepository.countByOwnerId`），任一 >0 返回 409 + 数量/原因，**不删/不转资产**；通过后删除该用户作为 from/to 的 `product_distribution`/`shop_distribution`（新派生 `deleteByFromUserIdOrToUserId`），再删 sys_user（角色关联级联）。不能删自己/ADMIN。想只禁登录用原 `PATCH /api/users/{id}/status` 停用（级联下级；启用须上级全活跃）。
- 原新增用户 `POST /api/users`（`user:create`）与层级不变：ADMIN→SUPERVISOR；SUPERVISOR→TEAM_LEAD；TEAM_LEAD→MEMBER；MEMBER 无 user:manage。只有 admin 时要先「新增主管」，需组长/组员再由主管/组长登录后创建。新账号初始密码 8–64 位字母数字。
- 后端文件：新增 `identity/api/UpdateUserRequest.java`；改 `identity/api/UserController.java`（PUT/DELETE，网络模式 400）、`identity/service/UserService.java`（update/delete/loadManageableUser + 新仓储依赖）、各 repo 派生方法（countByParentId/countByOwnerId/deleteByFromUserIdOrToUserId）。前端：`api/types.ts UpdateUserPayload`、`api/user.ts update/remove`、`views/UsersView.vue`（networkMode、canEditRow、编辑成员弹窗、新密码+确认、删除按钮/二次确认、操作列宽204/row-actions）；`apiList.ts` 增 PUT/DELETE `/api/users/{id}`、登录示例密码123456、组织树说明。端点62→**64（60业务+4系统；13公开/51鉴权）**；无迁移 V1–V9。

### 3.3 使用说明与 mdview（同目录交付）

- **使用说明**：`docs/USER_GUIDE.md`（23,143 B，约280行）→ 复制到项目根 `使用说明.md` 与 `dist/installer/产品仓库管理系统使用说明.md`，三份 SHA 相同。目录内容：登录与唯一 admin/123456；店铺/商品/用户添加修改删除；商品复制本地/发布任务；微信小店 API（官方 AppID/AppSecret 获取「微信小店后台→服务市场→经营工具→自研」，在店铺管理填写→检测 stable_token→保存→API已接入；force_refresh限频；系统不签发密钥）；mdview 使用；故障/备份/规则速查。文档写实际操作与限制（用户删除依赖、管理员保护等）。
- **mdview 安装包**：`dist\installer\mdview-setup-2.0.45.exe`，2026-12-27 从 `https://www.mdview.cn/download/mdview-setup-2.0.45.exe` 官方链接下载（社区版），2,031,400 B，VersionInfo ProductName=mdview/FileVersion=ProductVersion 2.0.45，SHA-256 `bc785a295c01640c4286a9c11cc11a54629e7d982bbac880459493b1d1533433`，`Get-AuthenticodeSignature`=NotSigned。**官网下载页公示的 d79738b7…0b0c7 与实际下载不一致**（页面校验标题仍写 v2.0.36）；两次下载 hash 相同，Last-Modified 2026-12-25T04:58:14Z；已在 `mdview-installer-source.json` 记录 officialPageClaimedSha256/officialPageChecksumMatched=false/source/note，并有 `.sha256`。Windows Defender 自定义扫描 `found no threats.`。**本轮未运行/安装该安装包**，本机原有 mdview 1.0.195 未升级。mdview2026 GitHub release 最新查到 v2.0.13（较旧），未用它替换；若未来要改用需核对 digest 并说明。
- `dist\installer` 现有：`ProductWarehouse-Setup-0.21.0.exe` (+sha256)、`ProductWarehouse-Setup-manifest.json`、`mdview-setup-2.0.45.exe` (+sha256)、`mdview-installer-source.json`、`产品仓库管理系统使用说明.md`；旧 0.20/0.19/... 主安装包仍保留。mdview/说明书是旁置文件，**未打进 NSIS**；`scripts/build-installer.ps1` 未修改，重跑只改主 exe/manifest，不会自动更新旁置说明书/mdview。

### 3.4 版本文件与构建产物

- **v0.21.0 功能基线**（2026-12-27，历史）版本统一 **0.21.0**：`backend/pom.xml`、`backend/src/main/resources/application.yml` 的 `app.version`（注意 `info.app.name/version/description` 均 4 空格缩进；曾因版本补丁丢缩进启动失败，勿重犯）、`backend/Dockerfile` jar 名、`frontend/package.json`、`frontend/src/layout/MainLayout.vue`、`frontend/src/views/LoginView.vue`、`frontend/src/views/SetupView.vue`；`installer/README-INSTALL.txt` 已把初始凭据改成 admin/123456 并提示无快捷登录。当前 v0.21.1 的产物与哈希见 §3.0，下列 0.21.0 行仅作历史基线。
- Jar：`backend/target/product-warehouse-backend-0.21.0.jar` **69,293,837 B**，2026-12-27 11:41:33，SHA-256 `4f49195092fb39638ca24a304f2d48632e6734cc03e093faf2a1ac4487bc6727`（`backend-v021-package.log`）。旧 0.20 jar 留在 target 作历史。
- 最终前端：`logs/verification/frontend-v021-build.log` exit0，**1759 modules / 8.65s**；`LoginView-M_U2fOF8.js`8.56kB、`UsersView-DiB4N1op.js`17.79kB、`ProductsView-CWOTyVpd.js`193.67kB、入口 `index-tzCHprP8.js`1,132.02kB(gzip376.25)、`UsersView-1Iwdt9BV.css`5.84kB、`LoginView-CP59XDlj.css`9.39kB；仅既有 chunk>500kB warning。
- 安装包：`dist/installer/ProductWarehouse-Setup-0.21.0.exe` **118,794,680 B**，SHA-256 `8277f8df13b73f854230d8c338c314af4a56a353d7956c138c25ff279db2d3c7`；manifest version0.21.0 / bytes118794680 / stagedPayloadBytes226,412,884 / builtAtUtc2026-12-27T03:54:45.8861419Z；EXE ProductVersion0.21.0；`installer-v021-build.log`。**仅构建/哈希/manifest核对，未安装交互验收/安装副本内功能未实跑**。

## 4. 关键证据/日志（路径相对 `E:\DSH WorkState\Management Syetem`）

- **当前 v0.21.1 热修证据**：`logs/verification/backend-v0211-test.log`（92 tests/26 类通过）、`frontend-v0211-build.log`（1759 modules）、`backend-v0211-package.log`、`installer-v0211-build.log`；`v0211-nsis-install-evidence.json` + `v0211-nsis-installed-dashboard.webp`（标准 `/S` 静默覆盖、官方exe/JAR哈希、保留的 `.env`/Docker/数据库、从桌面快捷方式真实重启与HTTP/Chrome证据）；`v0211-installed-runtime-evidence.json` + `docs/screenshots/v0.21.1-installed-desktop-login.png`（更早的手工等价更新阶段）；`E:\ProductWarehouse\logs\launcher.log` 最终就绪 `20:47:46 READY v0.21.1`。完整报告当前 `VERIFICATION.md`；旧 v0.21.0 归档 `VERIFICATION_v0.21.0.md`。
- **全量后端**：`logs/verification/backend-v021-test.log` — `mvn -B test` **92 tests / 26 类，0 failures / 0 errors / 0 skipped，BUILD SUCCESS，Total time 01:02 min**。聚焦 `v021-user-focused-test.log`（UserManagement 2 + HierarchyDistribution 3 通过）。新增 `backend/src/test/java/com/productwarehouse/UserManagementIntegrationTest.java`。
- **性能/复制本地（v0.20 仍生效）**：`backend-v020-test.log`、`perf-v020-baseline-test.log`、`perf-v020-after-projection-test.log`；列表优化基线→结果 实体1068→18、集合52→2、中位70.0→40.5ms（单机隔离夹具，不代表生产 P50/吞吐）；本版未改商品列表/复制代码。
- **默认库升级/备份**：`logs/backup/management_system-before-v0.21.0.dump` 68,543B sha c043f39a…e6cf43（pg_dump -Fc，pg_restore -l 可读）；`logs/one-click/backend.out.log` 首次升级有 `Consolidated 5 legacy demo accounts into admin...`。`runtime-v021-smoke.mjs/json`：**8/8**（health UP/version0.21/front200/旧密码401/新密码200/用户仅admin/商品店铺归管理员/dashboard）。`v021-fresh-seedcheck.json`（空库只种 admin）、`v021-restart-persistence.json`（新用户跨重启保留）。`v021-seedcheck-backend.out.log` 为空库测试日志（临时库已 drop）。
- **浏览器 E2E**：`logs/verification/e2e-v021/ui-v021-admin-users.mjs` → `ui-v021-admin-users-result.json`、`ui-v021-admin-users.log`；**9/9，browserErrors=0**：登录页无 `.demo-block/.demo-card`、无旧账号、输入为空→admin/123456 登录→人员管理仅 admin 行/无按钮→UI 新增主管→编辑弹窗改名+新密码→旧密码401/新密码200→删除确认→恢复仅 admin；cleanup alreadyGone；默认库无临时用户。截图 `docs/screenshots/v0.21.0-login-no-quick-login.png`、`-users-admin-only.png`、`-user-edit-dialog.png`、`-users-after-cleanup.png`。
- **构建/安装包**：`frontend-v021-build.log` / `installer-v021-build.log` / `backend-v021-package.log`；`mdview-installer-source.json`、`mdview-setup-2.0.45.exe.sha256`；`本机 mdview 1.0.195` 仍在 `D:\Program Files (x86)\mdview`（原样未升级）。
- **文档（v0.21.0 基线证据）**：当时当前 `VERIFICATION.md`（v0.21）已归档 `VERIFICATION_v0.21.0.md`；`USER_GUIDE.md`、根 `使用说明.md`、`dist/installer/产品仓库管理系统使用说明.md` 三份同步；README/ARCHITECTURE/API_LIST 当前为 v0.21.1 热修说明加 v0.21.0 功能基线；INSTALLER 说明安装产物与边界；PERFORMANCE 审计顶部 v0.20 note（性能内容未改）；`WECHAT_KUAISHOU_WINDOW_PLUGIN.md` 顶部为未改插件 note。旧文档链接检查日志 `logs/verification/doc-links-v021.log`。

## 5. 启动/构建/测试/发布命令与内存注意事项（非常重要）

环境：Windows；`JAVA_HOME=E:\JDK\Java 21`；Maven `D:\dev-tools\apache-maven-3.9.16\bin\mvn.cmd`；`pnpm.cmd`/`node` PATH；PowerShell 5.1 `powershell.exe` 与 `pwsh`；Docker `D:\dev-tools\bin\docker.cmd`（WSL UbuntuDev）。物理内存16GB，虚拟提交经常紧；**并发跑 Maven/安装包/Edge E2E 会 OOM**。

- **Maven 测试/打包先停默认服务**：
  ```powershell
  Set-Location 'E:\DSH WorkState\Management Syetem'
  .\一键启动.exe -Stop -NoPause
  Set-Location 'E:\DSH WorkState\Management Syetem\backend'
  $env:JAVA_HOME='E:\JDK\Java 21'
  $env:MAVEN_OPTS='-Xms64m -Xmx640m'
  & 'D:\dev-tools\apache-maven-3.9.16\bin\mvn.cmd' -B test
  & 'D:\dev-tools\apache-maven-3.9.16\bin\mvn.cmd' -B -DskipTests package
  ```
  测试用 `management_system_test`（test profile 里 `seed-demo-team: true`，保留六账号夹具）；**`application-test.yml` 不在可执行 jar 中**，不要用 jar + 仅 `--spring.profiles.active=test` 误以为在测试库。手动空库/测试库实例需用环境变量 `SPRING_DATASOURCE_URL/USERNAME/PASSWORD` 或显式 `--spring.datasource.*`（见 VERIFICATION §4.2），并 `--app.wechat.sync-worker-enabled=false --app.wechat.sync-mode=SYNC --app.publish.worker-enabled=false --app.goods.download-enabled=false`。测试库现有历史数据多，不要清掉默认库。
- **前端**：`Set-Location 'E:\DSH WorkState\Management Syetem\frontend'; $env:NODE_OPTIONS='--max-old-space-size=1536'; pnpm.cmd run build`（1759 modules，约8–10s；最终日志 `frontend-v021-build.log`）。Vite dev 读取 `frontend/src` 为默认运行（构建用于安装包/最终产物）。
- **安装包（单独运行、停服务、低内存）**：
  ```powershell
  Set-Location 'E:\DSH WorkState\Management Syetem'
  .\一键启动.exe -Stop -NoPause
  $env:JAVA_TOOL_OPTIONS='-Xmx256m -XX:ReservedCodeCacheSize=64m'
  powershell.exe -NoLogo -NoProfile -ExecutionPolicy Bypass -File .\scripts\build-installer.ps1 *> .\logs\verification\installer-v021-build.log
  ```
  成功更新 manifest/.sha256/EXE（约几十秒），临时 stage 删除；旁置的说明书/mdview 不归构建脚本管，重建后仍需确认同目录文件在。源码开发启动：`.\一键启动.exe -NoBrowser -NoPause`。**桌面快捷方式对应的是已安装根 `E:\ProductWarehouse\ProductWarehouse.exe`，不是源码树的 `一键启动.exe`；v0.21.1 修复了安装根图形启动器的无控制台异常。** 安装根 launcher **只读 `E:\ProductWarehouse`，与源码副本不同**；覆盖发布需同步 exe/JAR/前端并保留用户 `.env`、data、logs、Docker 卷。当前安装版约10秒就绪。`-Stop`只停 Java/Node，DB/Redis 留。
- **默认库注意**：现在 users=1 admin、products=5、shops=4 全归 admin，distributions=0、listing1/jobs3历史；**不要再次运行或重设归并逻辑误删 admin 新用户/业务数据**。`seedDemoTeam=false` 生产默认；旧五账号集合逻辑不会再在只有 admin 时触发。若需重置 admin 密码/恢复默认库，先用 `logs/backup/management_system-before-v0.21.0.dump` 或新备份（`docker exec postgres pg_dump -Fc` → 容器内 `/tmp` 用 base64 传主机，`docker compose cp` 不支持服务→Windows主机；证据方法见 VERIFICATION §3.1）。
- **Pid/服务**：最终 PID 后端2416/前端1908（19:55:07→19:55:22）。调试中 `一键启动` 不要用 Windows PowerShell 的 `| Out-Host` 管道（可能等子进程继承的 stdout 句柄而挂起；直接 `& '.\一键启动.exe' ...` 在工具里正常；挂起脚本被 job_kill 时其子 java/node 会一起停，需重新启动）。CUA/桌面操作只在需要看 UI 时使用；默认本机服务用普通 API/浏览器即可。
- **验证命令/证据惯例**：node scripts 在 `logs/verification/`（runtime-v021-smoke.mjs、e2e-v021/ui-v021-admin-users.mjs、v021-restart-persistence-check.mjs）。测试文档检查 `node logs\verification\check-doc-links-v0131.mjs`；本轮变更多，收尾已跑并存 `doc-links-v021.log`（见 VERIFICATION §4.4/§6 实际数字）。版本/文档约定：pom/application.yml/Dockerfile/package.json/三处 Vue 同改；README 顶部+更新章节+历史沿革+构建/验证摘要+安装包块+截图；ARCHITECTURE顶部+新§；API_LIST顶部+§+总表行；VERIFICATION先归档旧当前→新当前；INSTALLER顶部/§；HANDOFF；安装包只哈希核对时必须写未实机验收。

## 6. 当前未验证/未完成边界（诚实口径）

- **默认 admin 弱密码 123456** 仅适合可信本机/内网，未实现管理员自助改密/强制改密；页面不能修改/删除 admin 或自己；不要把端口暴露公网。单管理员是初始/清理基线，管理员仍可逐级新增/编辑/删除用户。旧库自动归并仅精确匹配旧五演示账号集合（若有人工自定义账号，不会自动清除，需备份后在 UI 逐个处理）。
- **用户修改/删除**：仅单机模式；用户名/角色/直属上级/归属不可改；密码重置后已发 JWT 到期前仍可能有效（无黑名单/即时吊销）；删除只允许无下级/商品/店铺/发布任务，不提供一键转移；`network_account` 等隐式级联依赖未在真实网络模式验证；网络模式两个新方法400，原网络账号目录“只填用户名”列表保留（不自动登录/不填密码）。
- **微信小店 API**：用户指南按官方文档描述取得 AppID/AppSecret 的路径（微信小店后台→服务市场→经营工具→自研）；本轮未用真实凭据联网验证/未申请权限，实际后台名/流程以微信为准。AppSecret/access_token 加密不回显既有功能未改。系统不签发密钥、不绕审核/IP白名单。
- **mdview**：官网 2.0.45 下载包实际 SHA 与官网公示不一致（页面仍旧v2.0.36标题），NotSigned，仅从官网链接获取并经 Defender 扫描未发现威胁；未运行/未安装，不保证供应链绝对可信；严格场景改用官网 Microsoft Store 签名版/GitHub 官方核对。
- **v0.21.1 安装验收边界**：官方安装包已在本机用短本地路径副本完成真实标准 NSIS `/S` 静默覆盖并重启通过，`.env`/数据库卷/日志保留；但之前交互向导在本机上下文的写入失败未重测，卸载/重装恢复、干净新机、安装版内全部业务 CRUD/说明与 mdview 打开未重跑。不能把 `/S` 静默覆盖通过写成“交互向导/卸载全通过”。其他设备若双击向导受阻，按 INSTALLER §5.4 复制到简单本地短路径并核对哈希后重试，以 `logs\launcher.log` 的 `READY v0.21.1` 和后端健康为准。旁置说明/mdview 不打包 NSIS。
- **未重跑**：v0.20 复制本地浏览器 E2E、v0.19 真实微信窗口媒体 E2E、v0.17 纯文字 UI 回归等；这些旧代码未改，后端92例全通过提供回归。未对 mdview 逐项渲染指南做图/表审美验证（纯Markdown）。未做安装版里 Docker 冷启动/权限测试。
- 旧插件/媒体边界仍如 `WECHAT_KUAISHOU_WINDOW_PLUGIN.md`；默认库现有微信凭据是否真实可用未在本轮验收；不要新写默认库商品以触发外部微信同步。

## 7. 下一轮接手建议

1. 读本文件→VERIFICATION→USER_GUIDE→插件说明；确认 `GET /actuator/info` version=0.21.1、front200。开发实例：若没起服务，源码 `.\一键启动.exe -NoBrowser -NoPause`；安装实例：`E:\ProductWarehouse\ProductWarehouse.exe`，当前为 v0.21.1 且已实测启动（先看 Docker/WSL 是否正常）。默认库基线仍 users=1 admin/products5/shops4；源码开发栈与安装版是不同的数据库端口/容器项目，勿混用。
2. 要看界面/功能：浏览器 <http://127.0.0.1:5173/> → admin / 123456 → 人员管理/店铺管理/商品仓库；不要把测试账号留在默认库。新增测试/清理最好自行创建后删除。
3. 改任何代码：按 §5 版本文档流程；跑全量后端测试（92/26 基线）与前端 build；写操作/E2E 的临时账号或数据库须清理；默认库升级如再涉及数据改动先备份。若改 mdview/说明书，记得三处副本同步并重跑文档链接检查。
4. 剩余可做优化/需求（未要求勿擅动）：管理员改密/强制首次改密/用户转移资产；网络模式用户编辑删除；Element Plus 按需/弹窗懒加载；在正常交互桌面/具备 TEMP 写权限的构建环境完成标准 NSIS 覆盖/卸载验收；mdview 哈希来源再核、固定校验；旧历史文本中标注为当前的不实句子以本文件/当前 VERIFICATION 为准。
