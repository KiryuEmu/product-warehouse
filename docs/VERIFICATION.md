# 产品仓库管理系统 — 验证报告（v0.25.5，2027-01-02）

> **2027-01-02 GitHub 上传完成（当前发布状态；覆盖下文历史“仅本地/未上传/暂停上传”状态）**：按用户要求已将发布源码提交 `main`（`9db754dc1c3ed26d138e955a5a32f4ab0634458f`）与 9 个 annotated tags `v0.22.0`、`v0.23.0`、`v0.24.0`、`v0.24.1`、`v0.25.0`、`v0.25.2`、`v0.25.3`、`v0.25.4`、`v0.25.5` 推送至公开仓库 `KiryuEmu/product-warehouse`。9 个正式 GitHub Release 均已发布，各含 3 项原始资产：安装器、同名 `.exe.sha256`、独立后端 JAR，共 27 项；**GitHub Latest = v0.25.5**。v0.25.1 是未交付的中间实测版，不单独发布。上传只归档已验证的本地构建，不改变各版本的功能/测试/未签名边界；v0.25.5 未重做真实微信重抓、全量101项或本版安装烟测。Release：https://github.com/KiryuEmu/product-warehouse/releases/tag/v0.25.5 。发布记录提交只更新文档，不重建或修改任何发布资产。

**GitHub 发布独立复核（2027-01-02）**：通过代理使用匿名 GitHub REST API 获取公开 Release 列表、`/releases/latest` 与公开网页重定向，并对每个新资产重新从本地计算 SHA-256 后与远端 `digest`、`size` 比对。17 个公开 Release 中，本轮 9 个（v0.22.0、v0.23.0、v0.24.0、v0.24.1、v0.25.0、v0.25.2、v0.25.3、v0.25.4、v0.25.5）全部非草稿、非预发布、各 3 个资产且摘要/字节数/Release 说明匹配，合计 27 项；`/releases/latest` 与 `github.com/KiryuEmu/product-warehouse/releases/latest` 均解析到 `v0.25.5`。证据：`logs/verification/v0255-github-public-audit.json` 与同名 `.log`，上传日志 `logs/github-upload/publish.log`。

## v0.25.5 当前：小程序重复抓取独立快照（日期 / 商品全称 / 同日序号）

### A. 缺陷、行为变化与边界

- **旧行为**：role-aware 小程序抓取（`downloadWithRoles`）复用普通链接的 `downloadInternal(product, requestedMedia)`。小程序没有公开 `sourceUrl`，目录身份只来自短标题和空来源哈希，已抓过的商品再次读取会命中同一 `Goods/<短标题_来源哈希>/` 目录；每次刷新先遍历清理该目录中 `GENERATED_FILE` 匹配的旧素材，再重写同名 `main-*`、`detail-*`、`video-*`。这会把重抓与旧快照的清理/覆盖耦合在一起，也与用户要求的“每次新文件夹留档”相反。本次未取得用户现场失败堆栈，因此根因表述限定为旧目录复用、覆盖清理模型及其可能的 Windows 文件占用/写入失败风险；没有伪称复现出了特定系统错误码。另有明确独立问题：仅30s的前端抓取超时不足以覆盖窗口扫描20s加多张原图/视频下载，重抓更容易触发“抓取失败”；已提高到300s。
- **新行为**：`downloadWithRoles` 改走 `downloadSnapshot`，每次调用都在 `Goods/<LocalDate.now()>/<清理后的商品全称>/` 原子新建目录；同日同名依次 ` (2)`、` (3)`…至9999，不删除、不覆盖旧快照；隔日自动进入新日期目录。每次只把本次成功素材和告警返回，不混合旧批次。普通公开链接抓取仍原位刷新旧目录布局，兼容旧接口、旧预览和旧测试。
- **命名与安全**：使用全部标题而非旧28码点简称；去掉 Windows 非法字符/控制字符，统一空白并去尾点、空格，保留名 `CON/PRN/AUX/NUL/COM1-9/LPT1-9` 前加 `_`，空标题回退到平台名或“商品素材”。NTFS 单段上限255个 UTF-16 code unit，超长标题和 ` (n)` 在限制内截断并保证不劈开代理对。`urlOf` 对日期、商品目录及文件名逐段进行 URL 路径编码；`resolveLocalFile` 只允许 Goods 下两层（旧）或三层（新）相对路径，逐段UTF-8解码后拒空白、`.`、`..`、内嵌 `/` `\\` `NUL`，归一化后仍必须在 Goods 根内且为普通文件。旧已保存的嵌套预览 URL 与旧目录继续可读。
- **范围**：不改变后端 API路径、数据库结构、Flyway V1–V11、权限、发布任务或普通商城采集语义；无新增依赖。前端仅延长窗口抓取超时并更新成功提示。版本统一为 0.25.5。

### B. 本次实际验证

- **后端定向测试（实际运行）**：`mvn -q -Dtest=GoodsMediaSnapshotTest,GoodsMediaDownloadConcurrencyTest test`（JAVA_HOME Java21、MAVEN_OPTS `-Xmx640m`）。Surefire：`GoodsMediaSnapshotTest` **5 tests / 0 failures / 0 errors / 0 skipped**，`GoodsMediaDownloadConcurrencyTest` **4 tests / 0 failures / 0 errors / 0 skipped**，合计 **9 / 9**。覆盖：长全称首次为日期/完整名称，同日重抓为 `(2)` `(3)` 且旧文件内容和修改均不受新抓取影响；8线程并发同标题每份都拿到不同日期目录；非法字符、保留名、超长标题含代理对安全；嵌套 URL 编码解析、旧单层兼容、`..`/内嵌分隔/超深拒绝；普通 `download(product)` 仍刷新原单层目录。测试源码 `backend/src/test/java/com/productwarehouse/GoodsMediaSnapshotTest.java`；报告 `backend/target/surefire-reports/com.productwarehouse.GoodsMediaSnapshotTest.txt`、`...GoodsMediaDownloadConcurrencyTest.txt`；日志 `logs/verification/v0255-backend-targeted-tests.log`。
- **未重跑边界**：同命令指定 `GoodsMediaIntegrationTest` 时，三个 Spring 集成上下文因本机 MySQL 未运行而报连接拒绝，未完成集成测试，不应计作通过；本次未重跑后端全量101例、迁移工具、真实微信窗口重抓、Edge UI E2E 或全新 Win10 安装。v0.25.3/v0.25.4 的历史全量、安全、LAN 结果仍属于当时版本与验证范围。v0.25.5 是实际定向单测证明核心路径，不是宣称全部历史环境测试已重跑。

### C. 本轮构建产物与交付

- **前端**：`pnpm run build` 即 `vue-tsc --noEmit && vite build` 成功（built in 6.21s，只有大于500kB chunk 的非阻断警告）；日志 `logs/verification/v0255-frontend-build.log`。
- **后端**：`mvn -B -DskipTests package` BUILD SUCCESS；`backend/target/product-warehouse-backend-0.25.5.jar` **68,140,871 B**，SHA-256 `e8f301143aa315ee85a12e2400c593a27fc5d39d4f6a3d4517ea2256193ac1ad`。日志 `logs/verification/v0255-backend-package.log`。
- **安装包**：`scripts/build-installer.ps1` 最终 exit0，`dist/installer/ProductWarehouse-Setup-0.25.5.exe` **141,463,459 B**，SHA-256 `ede1fd9797698232b535a8c028ed513a8748f4b612f8f016b3593322433f3269`，同名 `.sha256`、manifest `version=0.25.5`、`builtAtUtc=2027-01-02T00:12:00.3334132Z`。包内仍包含同哈希认证助手。日志 `logs/verification/installer-v0255-build.log`。**仅本机构建和哈希核对，未对 v0.25.5 安装包做安装/升级/启动烟测、未签名；最终包、校验旁文件与独立后端 JAR 已归档至 GitHub Releases v0.25.5。** 上一 v0.25.4 的实机安装与LAN证据保留在下方历史。

## v0.25.4 上一版（历史）：双机局域网协同实测、安装包补齐认证助手

### A. 结论与最终交付

- **验收对象是两套独立安装的 Windows 10 虚拟机，不是本机回环或同进程模拟。** 主机 2027-01-01 在 QEMU 11.2/WHPX 上运行两套各有独立 60 GB 动态盘、独立 MySQL 8.4.11、独立管理 NAT 的 Win10 Pro 22H2 x64 VM：节点 A `MHDL2J`（2 vCPU / 3 GiB，内网 `192.168.250.10`）与节点 B `5TCZYR`（2 vCPU / 2 GiB，内网 `192.168.250.20`），两者通过 QEMU socket 二层网络互通并有普通用户会话。实际虚拟化层为 QEMU/WHPX，不冒充 VMware。主机端口映射不同，故不是同机端口假 LAN。测试范围限隔离私有网段，无公网/任意 NAT 穿透声明。
- **最终安装包** `dist\installer\ProductWarehouse-Setup-0.25.4.exe`：**141,452,294 B**，SHA-256 `6362725c5dc189fb13ff926bc23c5b4c0af7df353109be9a3e9ad72a6cde272c`，manifest `version=0.25.4`、`lanDiscovery` 标注随包认证助手，`builtAtUtc=2027-01-01T13:09:23.8502424Z`。后端 `backend\target\product-warehouse-backend-0.25.4.jar`：**68,139,398 B**，SHA-256 `558b6a1acc7c2f54d18c62483a3ba5cf5001bda3b11f51bdd0d1eff3aca9a98d`。认证助手 `auth-agent\target\pw-auth-agent-0.25.4-shaded.jar`（包内 `pw-auth-agent.jar`）：**12,551,202 B**，SHA-256 `f363e116d8c4be194a5954238044c7412668e961c069e757af1c5e14b2a3ccf6`。安装包未签名，已发布 GitHub Releases。
- **自动化回归**：认证助手 `logs\verification\v0254-auth-agent-test.log` 实际运行 **Tests run: 2, Failures: 0, Errors: 0, Skipped: 0, BUILD SUCCESS**；前端生产构建成功。业务后端 Java/迁移未变，本版**未重跑**后端全部 101 项，101 项仍是 v0.25.3 同业务码的历史结果。最终二进制哈希、manifest、随包内容与真实 VM 内文件一致。

### B. 上线前复现的实际缺陷与修复

1. **安装器漏打 LAN 认证助手，且随包 JRE 缺 HTTPServer 模块。** 两台旧 VM 升级到 v0.25.3 后启用 `APP_NETWORK_ENABLED=true`，后端报认证助手不可用，进程清单无认证助手、无 peer 18443 监听；旧作证日志 `lan-auth-agent.err.log` 显示缺少 `jdk.httpserver`/`HttpsConfigurator` 类，安装根 `app` 只有业务后端。根因在发布链的 `scripts/build-installer.ps1` 从未构建/打包独立 `auth-agent`，且 `jlink` 模块清单缺 `jdk.httpserver`，不是用户环境偶发。
2. **失败防护与运行编排。** `scripts/build-installer.ps1` 现在强制校验 `auth-agent/pom.xml` 与 `backend/pom.xml` 同版本，构建 shaded 认证助手并复制重命名 `pw-auth-agent.jar` 进安装包，jlink 加 `jdk.httpserver`，manifest `lanDiscovery` 写明随包 agent。`auth-agent/pom.xml` 由 1.0.0 升至 0.25.4。`installer/runtime/one-click-start.ps1` 首次配置新增随机 `APP_NETWORK_AGENT_TOKEN`、默认 peer 18443/control 18444/discovery 18445/`APP_NETWORK_ENABLED=false`，既有非空值不覆盖、不轮换密钥；启用时校验 token 足够随机、advertise 为可达非 loopback HTTPS URL，启动随包 agent 并带 Token 调用 loopback `/control/health` 等就绪（最多30秒），分别记录 `auth-agent.out.log`/`auth-agent.err.log`。`installer/runtime/stop-installed.ps1` 同时停止其记录的认证助手。默认关闭 LAN 时无需 agent，不改变单机 MySQL-only 运行。
3. **版本与打包基线。** backend/frontend/auth-agent 对应版本、登录页/布局/安装设置显示、在包 README 统一到 v0.25.4；Flyway 仍至 V11、API 契约及业务功能代码未改。前版候选/调试数据保留在隔离测试目录，最终 VM 验证使用最终哈希上述制品；最终只本地提交。

### C. 真实两节点 LAN、身份、传输与 UI 验收

- **真实升级与运行。** 两台旧 v0.25.3 Win10 安装由普通用户 `pwtest` 经 WinRM（Negotiate）升级到 v0.25.4，安装器 exit0，安装根 `C:\Users\pwtest\AppData\Local\Programs\ProductWarehouse`；升级保留旧 MySQL 数据及 `.env`。启动日志 `E:\DSH WorkState\VMwareWin10Test\logs\v0254-lan-launch-a.txt`/`-b.txt` 记录 `Starting bundled LAN authentication agent (... advertised https://192.168.250.10:18443 ...)` 与 `READY v0.25.4 ... agent 6300`（A）/`agent 7072`（B）；实时进程有独立认证助手 Java、业务后端 Java、MySQL、前端 Node。认证助手实际开启 peer mTLS `0.0.0.0:18443` 与 loopback control `127.0.0.1:18444`，发现 UDP 18445 运行；不是之前手启的独立调试 jar。Windows Defender Firewall 在隔离测试 VM 临时放行专用网络必要端口后清理，未把关闭防火墙作为产品方案。
- **组网、发现与目录。** A 初始化 ROOT `MHDL2J`/「华东一号」，证书指纹与网络ID可见；B 发现 UDP 收到的 ROOT，实际 HTTPS mTLS join 返回 HTTP200、节点 B `5TCZYR` MEMBER、网络名「仓库局域网实测」、`nodeCount=2`、`accountCount=1`、`localLoginEnabled=false`。见 `v0254-join-b-attempt2.txt`（`DISCOVERY_BEFORE_JOIN_HTTP=200`、`JOIN_HTTP=200`；原始 HTTP JSON）。加入后 B 原单机 admin 登录401（不再拥有本地入口）；邀请 A 创建并同步的成员账号 `lanadmin@mhdl2j`，B 该账号真实登录成功并获得网络管理员角色；用户目录经 mTLS 同步，B 收到管理员、普通成员等身份/目录，A 账号目录包含 B 用户及所属组。A 发 MEMBER 邀请、B 确认入网；未用直接改数据库伪装握手。
- **真实下发与收件隔离。** A 新建测试商品「LAN验收·蓝帆帆布包 A7K9」及 2 SKU ¥129.00/¥139.50、店铺「LAN验收·蓝帆杭州抖音店」、真实上传 PNG/JPEG/MP4。A 创建网络传输后原始 JSON：`v0254-fixture-a-result.json`、`v0254-fixture-a-create.txt`；B 收件箱在未确认前为3条隔离记录 PRODUCT/SHOP/MEMBER（`v0254-inbox-b-before3.txt`），没有直接变成本地业务数据。B 逐项确认导入（`v0254-import-b.txt`）：PRODUCT refs id22；SHOP/TARGET/MEMBER 处理成功；重复处理不新增。源商品继续 READY，店铺 owner、导入后的归属与成员关系来自服务端实际数据。
- **最终数据/媒体逐字节验证。** `v0254-final-verify-a.txt` 与 `v0254-final-verify-b.txt`：双方 products total=21；A 源 product id22 保持 READY，B 收到 `id=22, productNo=P20270101-E3ADC029, title=LAN验收·蓝帆帆布包 A7K9, status=DRAFT`；B shops total=4 且 LAN验收·蓝帆杭州抖音店 owner 正确；B inbox=0、outgoing=0，A 原商品（含原20件）保留。下载 B 收到的主图/详情图/视频后与 A 源媒体逐一 SHA-256：main 1969 B `da17a7f6f5d752cb974a8a905862da0ace1fd5e056336265e2e4ae588147af5a`；detail 7884 B `0d2a2549335156055533000ba23fbf5d7997514389adf72f2e1311fbbbfe58046`；video 1,128,375 B `0cd83d944a6ca7822b4a8306cecc60a36e859b041f6702c6a1ad9ead78924451`。这是实际从接收节点获取的媒体字节，不是仅比对文件名/URL。
- **接收节点真实 UI 最终证据。** B 上系统 Edge（普通用户登录）打开真实本地地址 `http://127.0.0.1:5173/products`，用网络管理员 `lanadmin@mhdl2j` 登录后输入「LAN验收」查询，页面标题「商品仓库」、URL `/products`、页脚 Product Warehouse v0.25.4、账号「局域网管理员」、组织「局域网成员」，列表共1个商品行显示草稿、2 SKU、¥129.00–¥139.50、库存编号 `P20270101-E3ADC029`。截图 `docs\screenshots\v0.25.4-vm-receiver-imported-product.png` **108,444 B / SHA-256 `c60f8f3c47182048f0488d4a02f8bdb4c9b991101bf654fb7e14330703ff9b69`**（1440×1100）由 guest Edge DevTools 实际截图后回传；取证输出 `logs\verification\v0254-vm-ui-receiver-product.txt`。图中头像/缩略图为产品现有首字/占位样式，不代表伪造媒体。

### D. 边界与保留

- 真正验证的是两套独立 Win10 Pro VM、隔离二层私有 LAN、独立MySQL、各自安装 v0.25.4、真实mTLS与业务数据库/文件。未在公网、跨NAT/WAN、真实物理机路由器、VMware 或更大规模节点验证；不保证任意网络自动可通或零信任合规。防火墙规则仅限测试隔离VM并清理，产品不自动替用户开放 Windows 防火墙、不修改宿主网络、不绕过UAC。测试凭据与私钥只在隔离VM内，不纳入安装包/文档/提交。
- 历史 v0.25.0–v0.25.3 均为单节点结果：v0.25.2 新建 Win10 QEMU 从零安装通过；v0.25.3 是已有测试VM覆盖升级/JWT/上传安全，不应表述为当时已验证双机 LAN。v0.25.4 才是实际局域网链路端到端通过后的交付版本。本版未重跑后端全量，仅新增认证助手专项/构建与双机真实验收；安装包未签名；本版历史产物已归档至 GitHub Releases，不代表后来新增实测。见下方历史及 [HANDOFF.md](HANDOFF.md) 顶部、[INSTALLER.md](INSTALLER.md)、[USER_GUIDE.md](USER_GUIDE.md)、[LAN_INTERACTION_SYSTEM_DESIGN.md](LAN_INTERACTION_SYSTEM_DESIGN.md)。

## v0.25.3 上一版（历史）：JWT 即时失效、上传内容校验与真实 v0.25.2 → v0.25.3 覆盖升级验收

### A. 结论与最终交付

- **验收对象是真实、可继续使用的旧库与旧安装，不是新建空库。** 在 `E:\DSH WorkState\VMwareWin10Test` 的 Win10 Pro 22H2 x64 测试 VM（QEMU 11.2/WHPX、2 vCPU / 4 GiB RAM、60 GB 动态盘、普通非管理员 `pwtest`）中，先交互启动已安装 v0.25.2，确认 MySQL 8.4.11 在 `127.0.0.1:33306`、Flyway V1–V10 成功、22 张表；基线数据为组织1、用户15、角色4、权限15、角色权限49、商品20、SKU20、店铺3、发布任务2、商品分发8。原始输出 `logs\verification\v0253-vm-pre-upgrade-db.txt`。
- **最终安装包** `dist\installer\ProductWarehouse-Setup-0.25.3.exe`：**132,915,519 B**，SHA-256 `9135398bc4637bc32431ca8d6b41c4c2f3cde15285d17f79f1cb8a674e4512f1`。最终后端 `backend\target\product-warehouse-backend-0.25.3.jar`：**68,139,400 B**，SHA-256 `a3c7da34f3df692cdd2c9c9c4295513a11d2b90da578e23b0c7a19a0edb2a881`。安装包未签名；当时仅本地交付，现已归档到 GitHub Releases。
- **真实覆盖升级通过。** 主机到客户机的复制后 SHA-256 一致。在客户机以 Limited、普通用户交互任务执行新版安装器 `/S`：START `19:59:31.15` → EXITCODE=0 → DONE `19:59:54.44`，**23.29 s**。安装根仍为 `C:\Users\pwtest\AppData\Local\Programs\ProductWarehouse`，`VERSION.txt=0.25.3`，实际安装的 `app\product-warehouse-backend-0.25.3.jar` SHA-256 与最终制品一致。输出 `v0253-vm-upgrade-progress.txt`；随后启动日志 `v0253-vm-upgrade-launch.txt`。
- **升级后首次启动通过。** 启动请求 `20:00:31.869`；随包 MySQL 选 33306、后端 8128、前端 4496、MySQL PID 1460；`20:00:52 [INFO] READY v0.25.3: http://127.0.0.1:5173/`，约 **20 s**，无 Docker/WSL/Redis/管理员，内置 JRE/Node/MySQL 与随包 VC++ 正常。完成证据另见 `logs\verification\v0253-vm-post-upgrade-db.txt`、`v0253-vm-post-security-db.txt`、`v0253-vm-baseline-launch-interactive.txt`。

### B. 上线前的实际缺陷与修复

1. **旧 JWT 在账号安全变更后仍然有效。** 安全实查复现：普通用户改密后旧 token 仍可访问 `/api/auth/me`；管理员重置密码后旧 token 仍可用；管理员停用账号后旧 token 仍可用。修复为 Flyway `backend/src/main/resources/db/migration/mysql/V11__jwt_token_version.sql` 新增 `sys_user.token_version BIGINT NOT NULL DEFAULT 0`；日志/令牌携带代次，密码修改/重置及安全停用递增代次，JWT 过滤器校验用户启用状态和代次匹配，旧令牌立即返回 401；重新启用不复活旧令牌。用户自助改密、管理员改密、微信同步 outbox 后台任务取主体方式也随新语义调整，相关后端全量测试通过；最终源码运行结果为 **Tests run: 101, Failures: 0, Errors: 0, Skipped: 0，BUILD SUCCESS**（`logs\verification\v0253-backend-tests-final5.log`，2027-01-01 19:45:13 +08:00，早于最终打包19:51:45）；迁移工具单测8项全过，V11真实MySQL e2e PASS。
2. **上传校验只依赖扩展名与请求类型。** 实际用文本内容命名为 `.png` 并指定 `image/png` 上传，旧版被当图片保存。修复在 `MediaStorageService`：服务端检查真实内容/文件结构并校验格式，不只信文件名或 Content-Type。真实 guest 后端复测：伪 PNG (`audit-not-an-image.png`) 返回 400「文件内容与扩展名不匹配，请上传真实的图片或视频文件」；真实 1×1 PNG 返回 200 且保存 Content-Type 为 `image/png`。
3. **迁移工具与双列持久化。** `migration-tool` 升 0.25.3，`run-e2e.ps1`/`run-v11-e2e.ps1` 两数据类默认值都能识别，V11 的 token_version 默认 0 与原 V10 package_kind 默认 PRODUCT 均通过真实 MySQL 迁移回归。工具内嵌迁移保持 V1–V9 不硬编码业务表；对当前主仓目标，`--migrations` 应传入含 V1–V11 的 `backend\src\main\resources\db\migration\mysql`。

### C. 真正数据库、API、权限与 UI 验收（均来自 guest 内实际运行中的 v0.25.3）

- **保留旧数据**：升级后 `flyway_schema_history` 最新 rank 11、version 11、`jwt token version`、success=1；rank 10 仍在且成功；`token_version` 类型 bigint、NOT NULL、默认 0；旧 `network_transfer_out.package_kind` 为 varchar(16)、NOT NULL、默认 PRODUCT。22 张表未丢失；组织1、保留用户15、商品20、SKU20、店铺3、发布任务2、商品分发8，与基线相同；安全测试创建的临时用户最终残留0，15个保留用户代次均为0。
- **匿名边界/版本**：guest 后端 `GET /actuator/health` 匿名 200；`GET /actuator/info` 经登录认证返回 version `0.25.3`；`/v3/api-docs`、`/swagger-ui/index.html`、`/swagger-ui.html` 匿名均为 401，未匿名开放接口定义。
- **真实认证与会话失效**（WinRM 在客户机内执行，`v0253-vm-security-runtime.txt` 最后 `RESULT=PASS`；HTTP 服务为内置 MySQL+Jetty 后端，不是 H2 单测冒充）：`admin/123456` 登录200；新建临时主管初始密码登录200且 `/api/auth/me` 200→管理员改密200→**旧JWT me401、旧密码登录401、新密码登录200且新JWT me200**。另一次临时主管：管理员停用200后，安全重置后的旧JWT me401、密码登录403；重新启用200后，停用期间签发/使用的旧JWT仍401；删除临时账号200，清理后残留0。真实响应证明 JWT 紧急吊销/密码重置/禁用即时生效。
- **真实上传安全**：以上两个临时账号相关测试经 admin token 通过真实 multipart 上传。服务端错误提示、HTTP 状态、存储元数据均核对；未创建商品或篡改现有商品/店铺。第一次验证脚本在“禁用后密码登录”处期待401而实际403，检查确为 Spring 返回账号已禁用403，更正验证预期后整轮通过；这不是产品错误，未隐瞒原日志。
- **可访问的真实界面**：guest 上系统 Edge 打开 `http://127.0.0.1:5173/`，`docs\screenshots\v0.25.3-vm-login.png` (1440×1100,639459B,SHA-256 `3242ef3395ebd3a5ef2488c27bb2c19e5ace692e7a0a75cd0d2bcaadcf667623`) 显示版号 v0.25.3、MySQL 8.4；通过页面真实 admin 登录后 `docs\screenshots\v0.25.3-vm-dashboard.png` (1440×1100,354948B,SHA-256 `a7b4b4f3024c13ebcd70f3acfc3349f102ba9bb4d39e74bf952b9b166db05654`) 显示管理员/总部、商品20、店铺3、成功任务2、失败0、最近两条发布/下架任务和 v0.25.3 页脚。图由 guest 浏览器实际渲染后传回；不是旧版截图改字。UI 自动化取证摘要 `v0253-vm-ui-login.txt`、`v0253-vm-ui-dashboard.txt`。

### D. 口径和未覆盖边界

- 本轮兼顾**自动化和真实升级验收**：最终源码后端全量 **101 tests / 0 failure / 0 error / 0 skipped / BUILD SUCCESS**（`v0253-backend-tests-final5.log`），迁移工具 **8 tests / 0失败**（`v0253-migration-unit-tests.log`），V11真实MySQL e2e PASS（`v0253-migration-v11-e2e.log`：19源表/93行/Flyway1–11、新建2表为空、双默认列、幂等、篡改拒绝、恢复、失败回滚）。自动化后未改业务代码再出最终包，最终同一安装包在内置MySQL8.4.11真实VM完成升级、保留数据、登录、改密吊销、禁用、上传安全及UI全链路。
- 继续保留真实边界：实际虚拟化是 QEMU/WHPX 而不是 VMware；本版未重新验证全新空库首装（v0.25.2已验，沿用同一随包运行时/首次安装机制且升级回归通过）；未验证真实外部平台发布、真实微信/快手联网、签名安装包、生产多机并发或灾难恢复。未输出/提交 `.env`、实际密码、JWT 或数据库内容；验证临时账号及本地验证令牌已清理，guest 中仅留一份无害测试上传文件。

## v0.25.2 上一版（历史）：纯净 Windows 10 首次安装验收通过；补齐随包 VC++ 运行库并修正登录页技术栈

### A. 结论与最终交付

- **在新建的干净 Windows 10 虚拟机里，以普通用户从零安装并启动 v0.25.2 成功。** 虚拟磁盘为新建 60 GB 动态盘；客户机是 Windows 10 Pro 22H2（10.0.19045）x64，2 vCPU / 4 GiB RAM，此前没有产品、MySQL 数据目录、独立 VC++ Redistributable 或 Docker/WSL/Redis/PostgreSQL。最终安装、首次初始化、真实 MySQL、登录与浏览器页面均通过，证据见下。
- **验证工具边界（不冒充 VMware）**：用户点名 VMware，已取得 Workstation Pro 17.6.4 的 Windows 安装器并校验哈希/签名，但当前会话是中等权限，VMware 安装器触发 UAC 后无法放行，因此没有声称“在 VMware 中完成”。实际虚拟化层换成同机的 **QEMU 11.2.0 / WHPX**；客户系统仍是微软官方 Windows 10 22H2 x64 安装 ISO（SHA-256 `a6f470ca6d331eb353b815c043e327a347f594f37ff525f17764738fe812852e`）经新版无人值守流程全新部署。中低配目标用 2 vCPU / 4 GiB（非高配、非嵌套虚拟化测试）。
- **最终包**：`dist\installer\ProductWarehouse-Setup-0.25.2.exe`，**132,899,348 B**，SHA-256 `9ecdc144f569fc887ae5f90de8259972c4baea71d03629387669ea3543be814e`；manifest `version=0.25.2`、`stagedPayloadBytes=317,014,649`、`builtAtUtc=2026-12-31T14:51:07.6553731Z`。内置 JAR `backend\target\product-warehouse-backend-0.25.2.jar` **68,138,070 B**，SHA-256 `8a9be90ad66ad8bef22b1f066fb042e56728c7406357fab2b3fabe2d5cc4b76d`。构建 exit0、stderr 空：`logs\verification\v0252-build-installer-v3.out.log`。旧的 `v0252-build-installer-v2.*` 是补第三方声明前的预发布候选，不用于最终验收；`v0250-vm-failed-*` 为本次发现问题的原始失败记录。

### B. 从失败到修复：v0.25.0 → v0.25.2

1. **原 v0.25.0 在干净 Win10 首次启动失败。** 静默安装返回 0，但普通用户启动后 `logs\launcher.log` 报 `MySQL data initialization failed (exit -1073741515). See logs\mysql-init.log.`（`-1073741515` 即 `0xC0000135` 找不到依赖 DLL）；`setup-runtime.log` 当时仍认为随包 JRE、Node、MySQL 已齐。见 `logs\verification\v0250-vm-failed-launcher.log`、`v0250-vm-failed-setup-runtime.log`。根因不是数据库权限或端口，而是随包 `mysqld.exe` 直接依赖 `MSVCP140.dll`、`VCRUNTIME140.dll`、`VCRUNTIME140_1.dll`，开发机已有全局 VC++，全新 Win10 没有。
2. **v0.25.1 中间版本验证修复方向。** `scripts/prepare-mysql-runtime.ps1` 准备好 app-local 微软 VC++ x64 运行库并随 MySQL `runtime\mysql\bin` 部署，不要求另装全局 VC++。中间版已在 VM 实际启动，`READY v0.25.1`、数据库/API 正常（`v0251-vm-first-launch-status.txt`、`v0251-vm-database.txt`、`v0251-vm-api-smoke.txt`）；但真实登录截图发现页脚仍显示 “PostgreSQL 16”，因此没有把它作为交付。
3. **v0.25.2 最终修复。** 登录页技术栈标识改由当前数据库配置决定，MySQL 时显示 `MySQL 8.4`；同步版本号与说明。最终安装的三个 DLL 均为未修改的 Microsoft VC++ **14.50.35719.0**，尺寸/哈希分别是 `msvcp140.dll` 553,552 B `def46aa6a8f72f27bafac0c43334419486a4d1dcdb6c479a8ef7034b3e1fa4cb`、`vcruntime140.dll` 123,472 B `184146852727a9db4eea06178716bec3cdbb1015c911f6b0f915b184ad7775b2`、`vcruntime140_1.dll` 47,264 B `e6bfb3662ab4b1969a73441dbe35c96d51441b6bff8cf1fe7430bd5b246ca605`。另补齐 `installer\README-INSTALL.txt` 与 `installer\THIRD-PARTY-NOTICES.txt` 的 VC++/MySQL/NSIS 与运行库说明，再做最终包（这一步只改变文档与包，不改 JAR 代码）。

### C. 最终包的干净机安装、首次启动与持久证据

- **传输与干净前置状态**：最终包经 WinRM 传入新建 VM，传输 23.29 s，来源/客户机 SHA-256 都是 `9ecdc144…814e`。先在客户机卸掉上一轮候选并清空整个产品目录；最终安装前 `oldInstallDirAfterCleanup=False`、产品卸载项 0、独立 VC++ 安装产品 0、目标 `pwtest` 普通用户、C 盘可用约 37.27 GiB。见 `logs\verification\v0252-vm-preinstall-clean.txt`。
- **安装**：最终包用真实 NSIS `/S`，由 `pwtest` 的交互式计划任务在桌面会话 1 以 **Limited 非管理员** 启动。`START 23:05:33.19 → EXITCODE=0 → DONE 23:05:52.24`，约 **19.05 s**；安装在 `C:\Users\pwtest\AppData\Local\Programs\ProductWarehouse`，`VERSION=0.25.2`，HKCU 卸载项 `DisplayVersion=0.25.2`，路径正确，无错误上下文残留。见 `v0252-vm-install.txt`、`v0252-vm-installed-state.txt`。
- **载荷一致性**：客户机实际安装的 JAR SHA-256 与源 JAR 同为 `8a9be90a…b76d`；安装根 README `c4cee966…` 与最终 `installer\README-INSTALL.txt` 一致，第三方声明 `a2059d76…` 与最终 `installer\THIRD-PARTY-NOTICES.txt` 一致，`VERSION` 为 `0.25.2`。三个 VC DLL 文件版本/产品版本均 `14.50.35719.0`，客户机独立 VC++ 卸载产品仍为 0。见 `v0252-vm-installed-payload.txt`。
- **首次启动（全空数据）**：`launchRequestedAt=23:06:18.14`；launcher 生成 `.env` 与私有密钥、初始化 `data\mysql`；日志确认 `MySQL data directory initialized`、`Starting bundled MySQL 8.4 on 127.0.0.1:33306`、创建 `product_warehouse` 与私密应用账号，随后启动后端与前端；**`23:06:51 READY v0.25.2: http://127.0.0.1:5173/ (backend 5200, frontend 7044, mysql 3584)`**，请求到 READY 约 **32.9 s**。见 `v0252-vm-first-launch-initial.txt`、`v0252-vm-first-launch-status.txt`、`VMwareWin10Test\logs\v0252-final\launcher.log`、`setup-runtime.log`（外置原始日志目录）。
- **最终进程/健康**：客户机内 `GET :8080/actuator/health` → 200 `UP`；`:8080/actuator/info` → 200 `app.version=0.25.2`；`:5173/` → 200、标题“产品仓库”。实际运行 `ProductWarehouse.exe`、`mysqld.exe`、`java.exe`、`node.exe`（产品链路均会话 1）；没有 Docker/WSL/Redis/PostgreSQL 服务参与，没有管理员安装或外网下载依赖。`v0252-vm-first-launch-status.txt`、`v0252-vm-installed-payload.txt`、`v0252-vm-environment.txt`。

### D. 数据、API 与真实浏览器验收（最终包）

- **真实 MySQL 8.4.11：** 客户机内通过应用私密凭据只读核对，端口 33306，`MySQL Community Server - GPL`，字符集 `utf8mb4` / `utf8mb4_0900_as_cs`；`product_warehouse` 共 **22 张表全部 InnoDB**；Flyway V1–V10 全 10 条 `success=1`；种子 `sys_org=1, sys_user=1, sys_role=4, sys_role_permission=49, sys_permission=15`；`product/product_sku/shop/publish_task/product_distribution` 全为 0，未迁开发库数据。见 `v0252-vm-database.txt`（远程终端中文列名显示乱码是 WinRM 控制台编码，非库内数据损坏）。
- **API：** 未授权 `/api/products` → 401；错误密码登录 → 401；新库 `admin/123456` → 200、Bearer token 有效期 28800s；`/api/auth/me` 返回 admin/ADMIN；`/api/dashboard/overview` 返回全 0；`/api/products`、`/api/shops`、`/api/tasks` 均 200 且 `totalElements=0`；`/api/users` 200、仅 admin 1 个 ACTIVE 管理员；health 200 UP。见 `v0252-vm-api-smoke.txt`。
- **真实 UI：** 在客户机用自带 Edge 访问本机安装版服务（不是宿主开发服）。登录页 1440×1100 截图 `docs\screenshots\v0.25.2-vm-login.png` 目视可见卡头 `v0.25.2`、底部 `Vue 3 · Spring Boot 3 · MySQL 8.4`、无旧 PostgreSQL 文案；`v0252-vm-login-ui.txt`。浏览器用真实后端登录换取 token，页面导航 `/dashboard`，待文本与数据卡片渲染稳定后截图 `docs\screenshots\v0.25.2-vm-dashboard.png`：管理员/总部、五项业务计数全 0、权限标签、平台适配器与页脚 `v0.25.2` 均完整；`v0252-vm-dashboard-ui.txt`。

### E. 结论边界与测试口径

- 本轮实测是 **单台干净 Win10 x64 虚拟机的完整首装、首次启动、真实 MySQL、认证/API、真实浏览器**；不是 VMware 验收，不是多机局域网端到端，不是真实外部平台发布，也未对安装包签名。VMware 未安装成功的原因是当前会话无法通过 UAC，未绕过系统授权；这不影响已完成的 QEMU/WHPX 纯净机验收事实与结论范围。
- 后端 **101 tests / 0 失败**（真实 MySQL 8.4.11、Flyway V1–V10）是 v0.25.0 同一业务代码的既有全量结果（见下节历史表 `v025-merged-backend-tests.log`）。v0.25.1/v0.25.2 的差异是版本元数据、安装运行库/打包说明与登录页技术栈文案；v0.25.2 未重新跑一遍 101 后端测试，故不把历史测试写成“v0.25.2 重新全量通过”。最终构建 exit0，本轮新证据是真机安装、真实启动、全库迁移与真实 API/UI。
- 证据文件均在 `logs\verification\`（工作区忽略文件），截图位于 `docs\screenshots\`。v0.25.2 最终验收的关键文件：`v0252-build-installer-v3.out.log`、`v0252-vm-preinstall-clean.txt`、`v0252-vm-install.txt`、`v0252-vm-installed-state.txt`、`v0252-vm-installed-payload.txt`、`v0252-vm-first-launch-initial.txt`、`v0252-vm-first-launch-status.txt`、`v0252-vm-database.txt`、`v0252-vm-api-smoke.txt`、`v0252-vm-login-ui.txt`、`v0252-vm-dashboard-ui.txt`、`v0252-vm-environment.txt`。

## v0.25.0（历史）：原生 MySQL 8.4 + 去 Docker/WSL/Redis + 受控局域网共享

### A. 目标与实现

- 用户反馈 Docker/WSL 首次启动卡住且多次重启无效，要求降低 WSL 2 / Docker Desktop 依赖，采用更简单快速的设计，数据库专用 MySQL。最终安装版携带 jlink Java 21、Node.js 与官方 MySQL 8.4.11；安装/启动不请求管理员，不使用 Docker、WSL、Redis、PSQL、外网下载或外部 JDK/Node。
- `scripts/prepare-mysql-runtime.ps1` 准备可离线使用的 MySQL 运行时；源码与安装 `one-click-start.ps1` MySQL-first。首次启动生成随机应用/数据库凭据与密钥，初始化安装根 `data\mysql`，MySQL 仅绑定 127.0.0.1；自动从可用回环端口选择 MySQL/后端/前端，并同步 DB_URL、CORS、VITE_PROXY_TARGET。升级旧环境先备份 `.env` 到 `data\backup\env-pre-mysql-<时间>.bak`，旧 PostgreSQL 文件/卷不自动删除、业务数据不自动迁移。
- 后端数据库驱动、方言、MySQL Flyway V1–V10 与测试对齐；业务新增默认关闭的局域网发现与受控共享，V10 创建六个 `network_*` 表，已有单元/集成测试覆盖。
- 注意：源码/安装的 `one-click-start.ps1` 与 `ProductWarehouse.nsi` 必须保留 UTF-8 BOM，否则 Windows PowerShell 5.1 解析中文失败；这是本次重新打包时再次遇到的构建陷阱。

### B. 自动化与构建证据

| 项目 | 结果 | 证据 |
| --- | --- | --- |
| 后端全量 | **101 tests / 0 failure / 0 error / 0 skipped，BUILD SUCCESS**；连接真实沙箱 MySQL 8.4.11，Flyway V1–V10 | `logs\verification\v025-merged-backend-tests.log` |
| 后端 JAR | `backend\target\product-warehouse-backend-0.25.0.jar` **68,138,071 B**，SHA-256 `cfa80c98afa0182461efa6fa0a4ca14e2eeb30ac80f7c0e48a166a1003150a7` | `v025-backend-package.log` |
| 前端 | 生产构建 exit0；入口 `index-DFUWfK07.js` 1,132,471 B | `v025-merged-frontend-build.log`、`v025-merged-backend-tests.log` |
| 最终安装包 | **132,767,691 B**，SHA-256 `689764bbd534f20d07942fb3b06acdf95a69173cb392bd36dbfd9f594798a546`；manifest stagedPayloadBytes **316,289,252**，builtAtUtc `2026-12-31T12:39:11.9126299Z`；包含新原生 MySQL 运行时、新 README | `v025-installer-final-build.log`、`dist\installer\ProductWarehouse-Setup-manifest.json` |
| 原生运行沙箱 | 从合并源码/构建前端/原生 MySQL staging 独立目录启动成功，`READY v0.25.0`（端口5174/8081/33307），health UP、info 0.25.0、前端200、未登录网络接口401；停服 exit0、数据保留 | `v025-merged-sandbox-stop.log` 与沙箱 logs |

### C. 真实安装、首次初始化与验证边界

- 本机旧安装 `E:\ProductWarehouse`（v0.24.1 + 旧PG/Redis）先用最终自产安装包副本短路径覆盖测试。**最终包验证**：先停止已运行的新版，再以同哈希短路径 `E:\PWSetup-v025-final.exe /S /D=E:\ProductWarehouse` 覆盖，**exit0，20.59s**；安装根 VERSION=0.25.0，app 仅新 JAR（哈希与源一致），README/启动/停止/准备脚本与源匹配；`.env` SHA-256 保持 `07adbc5e3bae7532770599095e21daa343c60811c0daa03d0183e78cbd37abc3`，测试副本已删。
- 旧 v0.24.1 首次升级启动日志：迁移前 `.env` 备份到 `data\backup\env-pre-mysql-20261231-203426.bak`；报告自动回退端口 **MySQL33306→33308**，随后初始化 `data\mysql`、创建 `product_warehouse`/`pw_admin`，启动内置 MySQL、后端、前端；最终启动 `READY v0.25.0: http://127.0.0.1:5173/`（backend2140/frontend8316/mysql28364）。实测 health=200 `{"status":"UP"}`、info=200 `app.version=0.25.0`、frontend=200 标题“产品仓库”；MySQL8.4.11，`flyway_schema_history` 最新 version10/network sharing/success1，表 network_* 六张，sys_user1/product0/shop0；`POST /api/auth/login` admin/123456 成功返回 data.accessToken/user。无 Docker/WSL/Redis 进程参与新运行版。
- **已验证范围**：本机最终包真实覆盖安装、旧 `.env` 备份、首次原生 MySQL 初始化、端口回退、真实登录、停启与持久化；**未验证** 全新干净 Windows 无任何运行库/防火墙场景、真实多机局域网、签名安装包；不能用本机通过宣称所有现场均通过。旧 PostgreSQL 数据仍保留、未自动迁入新 MySQL。
- 源码改动与安装包均仅本地提交，按用户“暂停上传”要求不 push、不创建 GitHub Release。文档：README/HANDOFF/INSTALLER/VERIFICATION/USER_GUIDE/PRODUCT_SUMMARY 与安装根 README 均以 v0.25.0 顶部为准，下方 v0.24.1 及更早是历史验证记录。

### D. PostgreSQL→MySQL 数据迁移工具（独立于运行时）

- `migration-tool/` 是 Java 21 fat jar，不需要目标机运行 Docker/WSL/Maven。流程：只读 PG REPEATABLE READ 快照 → 在临时 MySQL staging 执行 Flyway → JSONL 逻辑备份/清单 → 类型与约束映射、批量复制 → 行数、规范化内容 SHA-256、AUTO_INCREMENT、外键、Flyway 校验 → `RENAME TABLE` 原子切换；失败删 staging、原目标未动，`--replace-target` 才允许替换非一致目标。
- **最终工具（含 V10）**：8 JUnit 全过，fat jar **7,204,089 B，SHA-256 `15b4b304c9cdf20e3034f1b8dbdadb58cd397112f2616625460f61ca74d11f08`**。支持 V10 目标独有官方表（`network_shared_member`、`network_shop_import`）与带默认值的 `network_transfer_out.package_kind`：新增表不复制但必须为空，非空明确拒绝；新增列由 MySQL 默认值填 `PRODUCT` 并记录报告；新增 NOT NULL 无默认值列仍拒绝。
- **主分支合入后最终 V10 实跑**（证据 `logs\verification\v025-migration-v10-e2e-main.log`、`v10-e2e\20261231-124658\`）：旧PG克隆+93行夹具，主仓 V1–V10 全部成功；`01-fresh` SUCCESS（19源表/93行，目标22表=19+2新增+flyway，28外键/0孤儿，2新增表均0行，package_kind=PRODUCT）；`02-idempotent` ALREADY_MIGRATED；`03-refuse-nonempty-extra-table` exit1且目标不改；`04-replace-target` SUCCESS；`05-rollback` 大小写唯一键冲突 exit1且保留原目标。代理 V1–V9 回归也PASS；**未在真实生产体量或完整生产旧库副本上演练**，正式升级前应以备份副本预演。
- 限制：不自动改写业务数据/大小写冲突，旧PG额外表/列或主键不一致拒绝；逻辑备份不是自动回灌脚本；回滚依赖保留旧安装和旧PG；切换后新写 MySQL 数据不会回旧库；大数据量性能未验证。细节、命令、限制见 [migration-tool/README.md](../migration-tool/README.md)。

## v0.24.1（历史）：旧服务未退出导致覆盖升级出现双 JAR 的热修（已发布 GitHub Releases）

### A. 用户现象、根因与修复

- 用户反馈在 Windows 新机首次启动卡在 `Checking Windows virtualization/WSL and Docker runtime (first-run preparation)...`，之后闪退；日志多次显示 `Plan: RestartRequired; actions: none`，重启后仍失败。该机实际 `logs\setup-runtime.log` 与 `logs\launcher.log` 未取得，不能断言其全部根因；本地针对同一类启动/升级链路复现并修复了可确定的缺陷。
- **本地复现根因**：旧后端以管理员身份运行，普通权限的停止逻辑 `taskkill /T /F` 报“拒绝访问”，旧代码却仍记录“Stopped backend”、删除 PID 文件并返回成功；NSIS 继续覆盖 `app`，留下 `product-warehouse-backend-0.24.0.jar` 和 `...0.24.1.jar`；下一次启动检测到 2 个 JAR，后端立即退出，图形启动器在等待 Docker 后未处理该退出。另一个触发因素是旧 v0.24.0 启动器卡在等待 Docker 过程中没有可见进展，容易误以为无响应。
- `installer/runtime/stop-installed.ps1`（新）：只读查询真实进程、实际端口与 PID；同权限停止，失败时请求 UAC 高权停止；只有确认进程退出与端口释放才返回 0，不能确认停止返回 2，取消提权/失败不删除原文件；不清数据、`.env`、数据库卷。
- `installer/ProductWarehouse.nsi`：覆盖前用 native `nsExec` 调用该 helper；非零立即 `Abort` 安装，不删除可工作的旧后端/前端，不再产生半升级双 JAR；不修改业务数据。
- `installer/runtime/one-click-start.ps1`：Stop 同样进行真实退出检查与 UAC 重试；升级中止时旧 PID 记录保留，避免下次误报“未运行”；启动日志在控制台也输出；等待 Docker 期间向日志输出心跳；新增 `scripts/test-runtime-stop.ps1`。
- 版本：`backend/pom.xml`、`application.yml`、`frontend/package.json`、`LoginView.vue`、`MainLayout.vue`、`SetupView.vue`、`scripts/build-installer.ps1` 统一 0.24.1。业务 Java、API（64）、数据库迁移（V1–V9）未改。源码与安装运行仍 PowerShell 5.1；两份 one-click 脚本保持 UTF-8 BOM。

### B. 自动化测试与最终构建

| 项目 | 结果 | 证据 |
| --- | --- | --- |
| 后端全量测试 | **92 tests，0 failures/errors/skipped，BUILD SUCCESS**（低内存主机限制 Maven/fork 堆） | `logs\verification\backend-v0241-test.log` |
| 后端最终打包 | `product-warehouse-backend-0.24.1.jar` **69,293,838 B**，SHA-256 `cb7b62b4fe0cd36c6be70401478a3aa74fc1caaa7afe23db0027fcb2505ccf69`，exit0 | `logs\verification\backend-v0241-package.log` |
| 前端生产构建 | exit0，1759 modules，6.86s；保留既有大 chunk 警告 | `logs\verification\frontend-v0241-build.log` |
| 最终脚本回归 | runtime-config **65 assertions**、runtime-setup **30**、docker-config **13**、runtime-stop **5** 全 exit0；PS5.1 语法检查 `one-click-start.ps1` 与 `stop-installed.ps1` 0 errors | `logs\verification\v0241-final-test-*.log` |
| 最终安装包 | exit0；`dist\installer\ProductWarehouse-Setup-0.24.1.exe` **118,820,876 B**，SHA-256 `a9c0f7945b3e30ffeaa8c32ce0badee8ffa3f50a66099d8e33972fdcad48a55e`；`.sha256` 与 manifest 一致（version 0.24.1，stagedPayloadBytes 226,497,127，builtAtUtc `2026-12-31T09:34:28.3905525Z`） | `logs\verification\v0241-installer-final.log`、manifest |

### C. 真实权限边界与最终安装验证

1. **拒绝访问→UAC→真实停止**：本机先启动旧 v0.24.1 的普通实例，再用分离的管理员上下文启动实例（旧 PID 19920/29428 为高权进程）；普通权限 `ProductWarehouse.exe -Stop -NoPause` 观测到 `taskkill` 拒绝访问，随后日志 `Requesting administrator permission...`，最终 `Stopped frontend process 29428`、`Stopped backend process 19920`、停止成功。高权实例上的新安装亦真实走提权停止并 exit0。
2. **覆盖升级最终制品**：最终包以同哈希短路径副本 `E:\PWSetup-v0241-final.exe` `/S /D=E:\ProductWarehouse` 覆盖正以普通权限运行的 v0.24.1（旧后台 27692、前端 25028）。**exit0，26.55s**；`setup-runtime.log` 17:34:55 mode=ensure/admin=False → 17:35:01 Plan Ready/actions none/Host runtime ready；安装后 `VERSION=0.24.1`，`app` 仅 `product-warehouse-backend-0.24.1.jar`（长度及 SHA-256 与源一致）。短路径副本已删除。
3. **最终启动与完整性**：从最终安装根官方 `ProductWarehouse.exe -NoBrowser` 启动：`17:35:12 Checking ...` → `17:35:16 Host runtime preparation reports Docker and Compose v2 ready.` → `17:35:28 READY v0.24.1: http://127.0.0.1:5173/ (backend 14152, frontend 23348)`。HTTP `8080/actuator/health`=200 `{"status":"UP"}`、`/actuator/info`=200 `app.version=0.24.1`、前端200且标题“产品仓库”。安装根 `one-click-start.ps1`、`setup-runtime.ps1`、`stop-installed.ps1`、`runtime-config.ps1`、`README-INSTALL.txt`、唯一 JAR 与交付源 SHA-256 全部一致；PostgreSQL/Redis 保留健康。**最终安装版当前本地保持运行。**
4. **边界**：本机原已有健康 WSL/Docker；没有用户那台机的日志/远程复测，不能保证所有现场均仅此根因。已实测的是本地旧进程以管理员运行时的拒绝访问、UAC 停止及真实覆盖；未在本次实际执行卸载、全新机 DISM/WSL/Docker 下载安装或 Windows 重启。新机若仍异常，请先保留安装根 `logs\launcher.log`、`logs\setup-runtime.log`、`logs\backend.out.log`、`logs\backend.err.log`，不要先删除 `.env`、数据或数据库卷。
5. **文档与 Git**：README、HANDOFF、INSTALLER、PRODUCT_SUMMARY、GITHUB_RELEASES、USER_GUIDE 与说明副本顶部已更新 v0.24.1；按用户此前“暂停上传”要求，本轮仅本地提交，不推送 GitHub、不创建 Release。以下 v0.24.0 条目为历史验证记录。

## v0.24.0 历史：首次安装自动准备修复与 Docker Desktop CLI 配置（已发布 GitHub Releases）

### A. 用户问题、改动与边界

- 用户截图 m03669/m03670：Windows 机器安装 v0.23.0 时提示“程序文件已安装，但运行环境准备未完成（退出码1）”，要求自动完成环境配置并设置 Docker Desktop CLI。未取得用户该机 `logs\setup-runtime.log`，不把猜测当作该机实测根因；本轮修复 v0.23.0 在“安装 WSL/功能后需要重启”和“CLI 未进入 PATH/已有 Desktop CLI 缺失”两条链路上的可复现缺口。
- `installer/runtime/setup-runtime.ps1`：WSL 安装/更新/启用功能需要重启时保存并返回待重启状态，不再继续等待未完成的 Docker 或报普通失败；`-EnsureReady` 可以从前次进度续接。`-CheckOnly` 仍只读；真实失败保持退出码1，UAC 取消5，待重启3010。安装器/图形启动器会显示需重启并保留续接状态。
- `scripts/runtime-config.ps1` + `installer/runtime/setup-runtime.ps1`：发现 Docker Desktop 后解析 per-user/all-users/自定义目录的 `docker.exe` 与 CLI 插件，尊重已有 `DOCKER_CLI_PATH` / `DOCKER_CLI_PLUGINS_EXTRA_DIRS`；把 CLI 加入当前用户环境变量及当前进程，必要时在许可已接受时修复/重装已有 Desktop；不覆盖健康自定义引擎，不伪造替代 docker 命令。两份 `one-click-start.ps1` 在安装/启动阶段等待 Desktop 就绪、调用 CLI 修复并保留续接。
- 业务 Java/前端功能、API（64）与数据库迁移（V1–V9）未改；仅版本、启动/准备脚本、测试和文档。源码/安装运行仍是 Windows PowerShell 5.1；脚本自身不改固件虚拟化。真实新机 UAC、DISM、Docker 下载/安装与重启后的系统环境未在本机复现，自动测试仅验证决策/编排与 CLI 发现，不宣称每台新机均实机通过。

### B. 自动化测试与构建（最终通过）

| 项目 | 结果 | 证据 |
| --- | --- | --- |
| 后端全量 `mvn -B test` | **92 tests / 26 类，0 failures/errors/skipped，BUILD SUCCESS，52.771s**。为低内存主机限制 Maven/fork 堆后成功；先前 fork 崩于 `insufficient memory ... Native memory allocation (malloc) failed` 属验证环境 OOM，不是业务失败。 | `logs\verification\backend-v024-test.log` |
| 后端打包 | `backend\target\product-warehouse-backend-0.24.0.jar` **69,293,839 B**，SHA-256 `e03463d7a74aeb9e2d4dff7325e134fd7b8fd5a8308a61d22f6c65030a787610`；exit0 | `logs\verification\backend-v024-package.log` |
| 前端 `pnpm.cmd run build` | exit0，**1759 modules transformed，built in 8.20s**，仅既有大 chunk 提示 | `logs\verification\frontend-v024-build.log` |
| `scripts\test-runtime-config.ps1` | **PASS: 65 assertions**，exit0（既有随机密钥/端口/CORS 等） | `logs\verification\v024-test-runtime-config.ps1.log` |
| `scripts\test-runtime-setup.ps1` | **Runtime setup tests passed: 27**，exit0。新增断言覆盖：WSL 安装后需重启→3010且不误报失败；已就绪 Desktop 安装后连接 CLI 环境；all-users/自定义 Desktop 发现；显式 CLI 优先级；缺失/修复回退；不可用自定义引擎 exit1且不改宿主；重启续接与 UAC 取消。 | `logs\verification\v024-test-runtime-setup.ps1.log` |
| `scripts\test-runtime-docker-config.ps1` | **Runtime Docker CLI discovery tests passed: 13**，exit0。PATH 去重/大小写/空项/引号、per-user、Desktop 私有资源目录、插件扩展保留、显式 CLI 权威。 | `logs\verification\v024-test-runtime-docker-config.ps1.log` |
| 安装包构建 | exit0；`dist\installer\ProductWarehouse-Setup-0.24.0.exe` **118,812,645 B**；SHA-256 `ee3bd83cc17a7880cb29397e321b6f83aa28ecd6d02701ec4cd7150d6018c8ec`；`.sha256`/manifest一致；manifest version0.24.0、stagedPayloadBytes226,481,525、builtAtUtc `2026-12-31T08:48:54.2409431Z`；退出码表 ready0/restartRequired3010/failed1/elevationCancelled5 | manifest、`.sha256`、7z 包内容核对 |

### C. 安装包内容与本机覆盖实测

1. **打包内容**：用 7-Zip 解出安装包 221 文件；其中 `scripts\setup-runtime.ps1`、`scripts\one-click-start.ps1`、`scripts\runtime-config.ps1`、`README-INSTALL.txt`、`app\product-warehouse-backend-0.24.0.jar` 的 SHA-256 分别与刚通过测试的交付源文件相同；嵌入 `frontend\dist` 的 30 个文件与 `frontend\dist` 哈希零差异，编译 JS 中 `v0.24.0` 4 处、`v0.23.0` 0处。旧 0.23.0 JAR 不在包中，自带 Node/JRE 与官方启动器仍在。
2. **标准 NSIS 静默覆盖**：2026-12-31 16:50 从同哈希短路径副本 `E:\PWSetup-v024-test.exe` 执行 `/S /D=E:\ProductWarehouse`，退出码 **0，约20.5秒**（原安装目录是已停止的 v0.23.0，之前保留的真实健康 Docker 自定义引擎仍运行）。测试副本已删除。安装阶段新 `setup-runtime.ps1` 日志：`16:50:13 mode=ensure, admin=False` → `16:50:18 Plan: Ready; actions: none` → `Host runtime is ready. No change needed.`；注册表 HKCU `Version=0.24.0`、`HostRuntimeReady=1`、`HostRuntimePendingRestart=0`、`HostRuntimePreparedVersion=0.24.0`。
3. **保留与启动**：安装根 `.env` 升级前后 SHA-256 均 `b070ec35c0642095cf72e10eb2a8f1d04057966ab34fd287050fd7aff461a2d8`；PostgreSQL/Redis 仍 running healthy，原有专属卷保留。安装后 `VERSION=0.24.0`、`app` 中唯一新 JAR。执行安装根官方 `ProductWarehouse.exe` 后 `launcher.log`：`16:50:29 Checking ...` → `16:50:33 Host runtime preparation reports Docker and Compose v2 ready.` → **`16:50:44 READY v0.24.0: http://127.0.0.1:5173/ (backend 11484, frontend 19404)`**；进程来自安装根 `runtime\jre\bin\java.exe` / `runtime\node\node.exe`；HTTP health=200 `{"status":"UP"}`，info=200 `app.version=0.24.0`，前端=200 标题产品仓库；安装目录脚本/README 哈希与源一致。安装版当前本地保持运行。
4. **边界**：本机原本已有健康 WSL/自定义 Docker，实测的是“已就绪宿主上的安装/CLI 集成与启动”；没有删除系统功能、没有在本次全新 Windows 上运行真实 UAC/DISM/WSL 下载/Docker Desktop 安装/实际重启，也没有用户机的日志/远程操作。用户目标机仍报错时，需保存并查看安装根 `logs\setup-runtime.log`（新版含每个步骤/阻塞原因与 CLI 发现结果），在管理员 PowerShell 运行 `scripts\setup-runtime.ps1 -CheckOnly`，不要先删除 `.env`/数据卷。
5. **文档与 Git**：三份用户说明同步 **28,755 B，SHA-256 `1cc7fb7508a6ddbbae32fc093fa46cae6f6e9ad5614e330d957eaf2001715100`**；README、HANDOFF、INSTALLER、PRODUCT_SUMMARY、GITHUB_RELEASES 顶部已更新 v0.24.0；仅本地提交，不推送 GitHub、不创建 Release。

## 历史记录：v0.23.0 数据库自动配置与端口自动选择

### A. 变更与边界

- 目标：首次启动自动生成数据库/Redis/签名密钥；遇到端口占用、无效配置或角色冲突时自动选择可用端口，并同步本机数据库连接、跨域来源和前端代理；复用本项目已有数据库/Redis 容器与数据卷。
- `scripts/runtime-config.ps1` 提供端口规划/故障分类/原子 `.env` 修改/回环 JDBC、CORS、Vite 代理同步/首次环境生成；`scripts/one-click-start.ps1` 与 `installer/runtime/one-click-start.ps1` 接线并读取实际端口；安装版用 `FRONTEND_PORT`，源码版用 `DEV_FRONTEND_PORT`。源码/安装版脚本对同一场景按相同规则工作，不能把源码 `.env` 遗留的 `FRONTEND_PORT=8088` 当作源码实际前端端口。
- 首次生成函数仅在 `.env` 不存在时创建：模板注释保留，独立随机值写入 PostgreSQL/DB（同一值）、Redis、JWT、微信凭据；已有文件不轮换，不记录密钥到日志。
- API 仍 64，数据库迁移仍 V1–V9，业务 Java/前端业务代码未改；版本字段统一 0.23.0。源码/安装运行时仍依赖 Windows + PowerShell 5.1 + Docker Engine/Compose；脚本自身不安装 Docker。
- 文档：`README.md` 与 `docs/HANDOFF.md` 当前节、`docs/USER_GUIDE.md`、根 `使用说明.md`、`dist\installer\产品仓库管理系统使用说明.md`、`installer/README-INSTALL.txt` 已写 v0.23.0；三份用户说明同步 **27,443 B，SHA-256 `65b47fcc2ed9010eaed2bf22da97077dbb7560efb84c882510c4545c1f64302b`**。

### B. 自动化与构建

| 项目 | 结果 | 证据 |
| --- | --- | --- |
| 后端全量 `mvn -B test` | **92 tests / 26 类，0 failures / 0 errors / 0 skipped，BUILD SUCCESS，01:12** | `logs\verification\backend-v023-test.log` |
| 前端 `pnpm.cmd run build` | exit 0；1759 modules transformed，built in 14.05s；仅既有 chunk 提示 | `logs\verification\frontend-v023-build.log` |
| `powershell.exe -NoLogo -NoProfile -ExecutionPolicy Bypass -File scripts\test-runtime-config.ps1` | **PASS: 65 assertions，exit 0**：随机格式/DB 两处一致/各密钥独立、模板注释与无BOM、已有 .env 哈希不变、端口占用/自有端口/冲突/外部 JDBC/外部 CORS保留/代理等 | `logs\verification\runtime-config-v023-test.log` |
| 后端包 `mvn -B -DskipTests package` | `backend\target\product-warehouse-backend-0.23.0.jar` **69,293,839 B，SHA-256 `73aafa4024c10dbf0a8fa22448be742223c253ab7de2b0ea8f7727b56ef070cf`** | 产物哈希；安装副本哈希一致 |
| 安装包构建 | exit 0；`dist\installer\ProductWarehouse-Setup-0.23.0.exe` **118,808,419 B，SHA-256 `270c1d54cb6ae37fc5e19d140475c48e4a85fd46a2a09c1d06683c18ac365c70`**；`.sha256`/manifest一致；builtAtUtc `2026-12-31T08:18:53.7974726Z`，stagedPayloadBytes **226,459,557**，firstInstallBootstrap `scripts/setup-runtime.ps1` | `logs\verification\installer-v023-build.log`、`ProductWarehouse-Setup-manifest.json` |

### C. 源码真机启动（与安装版并存）

- 当时安装版 v0.22.0 仍占 8080/5173；从迁入后的源码目录用 `一键启动.exe -NoBrowser -NoPause` 启动 v0.23.0，日志 `16:07:49 WARN 端口8080上已有其他服务 VersionMismatch, 将自动选择空闲后端端口`；`16:07:53 自动配置已更新：PostgreSQL15432→15432，Redis16379→16379，后端8080→8081，前端5173→5174；原密钥与数据卷不变。`
- `16:08:23 后端已就绪 http://127.0.0.1:8081 (v0.23.0)`；`16:08:26 前端已就绪 http://127.0.0.1:5174/`、`启动成功（用时31秒）`。源码 `.env` 保留原密钥，现 `SERVER_PORT=8081`、`DEV_FRONTEND_PORT=5174`、CORS/proxy同步，`POSTGRES_PORT=15432`、`REDIS_PORT=16379`。随后 `-Stop` 仅停源码 Java/Vite（`runtime-v023-stop.log`），旧 v0.22.0 安装版未受影响。证据 `runtime-v023-autoport-start.log`、`logs\one-click\launcher.log`。
- 首次生成由函数测试覆盖；未删除当前真实 `.env` 来人工验证（避免破坏现有密钥/配置）。真实运行验证的是已有 .env 保存、端口占用重选与密钥不轮换。

### D. 安装包真机升级与端口回退

1. **标准 NSIS 覆盖成功**：复制原安装包为短路径 `E:\PWSetup-v023-test.exe`（SHA-256与原包一致），以 `/S /D=E:\ProductWarehouse` 安装到已停机的 v0.22.0，**exit0，约21.5s**。安装器停旧进程（`16:19:16 [INFO] Stopped frontend process 10676`、`Stopped backend process 14144`、`Backend and frontend stopped. PostgreSQL/Redis were left running...`）。升级后 `VERSION=0.23.0`，`app` 中唯一 `product-warehouse-backend-0.23.0.jar`，安装版 `one-click-start.ps1`/`runtime-config.ps1`/`setup-runtime.ps1`/README/JAR 均与交付源哈希一致；临时短路径副本已删除。安装包首次构建曾出现 NSIS `deflateToFile fwrite(65536) failed`，删除未完成 exe 后同一 stage 重试 exit0（最终构建日志覆盖为成功记录）。
2. **配置与数据库保留**：升级前后安装根 `.env` 均 **1,569 B，SHA-256 `b070ec35c0642095cf72e10eb2a8f1d04057966ab34fd287050fd7aff461a2d8`**；`product-warehouse-installed-postgres-1`（ID a7fbb672…75da、created 2026-12-30T11:42:21Z）和 `product-warehouse-installed-redis-1`（ID fa6ca6d8…f4db、同刻创建）升级后仍 running/healthy、ID与创建时间未变；实际 SQL 只读探测 `pw_admin/management_system`：public 表20、成功迁移9。
3. **安装版真实回退**：用回环监听器临时占用 8080/5173，再启动安装版。安装根 `logs\launcher.log`：`16:20:04 Runtime configuration updated: PostgreSQL 25432->25432, Redis 26379->26379, backend 8080->8081, frontend 5173->5174. Existing secrets and data volumes are preserved.`；`16:20:20 READY v0.23.0: http://127.0.0.1:5174/ (backend 23312, frontend 21000)`。随即 `health(8081)=200 {"status":"UP"}`、`info(8081)=200 app.version=0.23.0`、前端5174=200。调用安装版脚本 `-Stop -NoPause` 按实际端口停止两个进程。
4. **恢复原首选端口并保持交付状态**：将安装根 `.env` 字节恢复为升级前原件（hash再次一致），关闭测试监听器后正常启动：`16:20:30 Starting private PostgreSQL/Redis...`、`16:20:43 READY v0.23.0: http://127.0.0.1:5173/ (backend 29320, frontend 9656)`。最终 `health(8080)=200 {"status":"UP"}`、`info(8080)=200 app.version=0.23.0`、前端根200标题产品仓库；Java来自 `E:\ProductWarehouse\runtime\jre\bin\java.exe`、Node来自 `runtime\node\node.exe`。安装版保持运行在5173/8080，源码一键栈已停止，开发Docker栈保留。
5. 结构化证据 `logs\verification\v023-autoconfig-evidence.json`。未重跑完整业务 E2E、真实采集或卸载/重装；沿用 v0.21.0/v0.21.1 业务基线证据。本轮仅本地提交，不推送到 GitHub。

## 历史记录：v0.22.0 首次安装运行环境自动准备

### A. 范围与交付

- 目标：初次安装向导在安装程序文件后自动检查/准备虚拟机相关 Windows 功能、WSL 2、Docker Desktop（或复用已有兼容引擎）；安装失败/取消/需重启能在向导和后续启动中流转。
- 业务代码、API（仍 64）、数据库迁移（仍 V1–V9）未改；只新增运行环境准备脚本、接入 NSIS/源码启动器并为源码开发和 installer 构建脚本补充随包文件。
- 源码/配置版本统一 **0.22.0**：`backend/pom.xml`、`application.yml app.version`、`backend/Dockerfile` jar 名、`frontend/package.json`、`MainLayout.vue`、`LoginView.vue`、`SetupView.vue`。`docs/USER_GUIDE.md`、根 `使用说明.md`、`dist/installer/产品仓库管理系统使用说明.md` 三份同步（26,535B，SHA-256 `ecb0784263e9e23a70fbab73e43efca07131dc91e5ad27049197726c1b96e9bc`）。
- `installer/ProductWarehouse.nsi` 保持 UTF-8 BOM（否则 NSIS 报 Bad text encoding）；`setup-runtime.ps1` 与测试脚本纳入源码/纳入安装包。

### B. 自动化与静态验证

| 项目 | 结果 | 证据 |
| --- | --- | --- |
| 新增准备逻辑测试 `powershell.exe -NoLogo -NoProfile -ExecutionPolicy Bypass -File scripts\test-runtime-setup.ps1` | **23 PASS，exit 0**。覆盖已就绪复用、缺 Compose、固件虚拟化关闭、缺功能/缺 WSL 的准备动作与提权判定、仅启动已安装 Docker Desktop、已有自定义引擎不可用时不覆盖、许可未确认/跳过安装、未知功能状态、UAC取消返回5、worker重启返回3010、主流程/失败返回码等 | 脚本自身 PASS 输出；可用同一命令复跑 |
| 真机只读检查 `setup-runtime.ps1 -CheckOnly -LogPath logs\verification\setup-runtime-v022-check.log` | exit 0；本机 admin=False、Windows 功能可用、固件虚拟化/虚拟化已启用、WSL 3.0.5.0、自定义 Docker `D:\dev-tools\bin\docker.cmd` 29.1.3、Compose 2.40.3、Plan Ready/actions none | `logs/verification/setup-runtime-v022-check.log`、同名 `.json` |
| 真机准备 `-EnsureReady -AcceptDockerLicense -Quiet -LogPath ...ensure.log` | exit 0；`Plan: Ready; actions: none`，`Host runtime is ready. No change needed.`，不改动宿主 | `logs/verification/setup-runtime-v022-ensure.log` |
| 后端全量 `mvn -B test`（MAVEN_OPTS -Xms64m -Xmx640m） | **92 tests / 26 类，0 failures / 0 errors / 0 skipped，BUILD SUCCESS**，总 03:09 min | `logs/verification/backend-v022-test.log` |
| 后端打包 `mvn -B -DskipTests package` | exit 0；`product-warehouse-backend-0.22.0.jar` 69,293,838 B，SHA-256 `fb6fcb84f2be8983b09b5bf3da49ac5f98d3c2ad16845cc3fe21c22a58bf9ab0` | `logs/verification/backend-v022-package.log` |
| 前端生产构建 `pnpm.cmd run build` | exit 0，built in 29.06s；仅既有大 chunk 提示 | `logs/verification/frontend-v022-build.log` |
| 自制安装包构建 | exit 0；`dist/installer/ProductWarehouse-Setup-0.22.0.exe` **118,816,978 B**，SHA-256 `dd461d5399c476ff3ee090ce0f2ba905091d0386e594ef37ca62e6425300720b`；`.sha256` 与 manifest 的 hash/bytes/version 一致；manifest stagedPayloadBytes 226,442,890，builtAtUtc 2026-12-31T07:51:09Z，firstInstallBootstrap=`scripts/setup-runtime.ps1` | `logs/verification/installer-v022-build.log`、manifest |

### C. 实际安装副本验证（已就绪宿主）

- 2026-12-31 用原 `ProductWarehouse-Setup-0.22.0.exe` 的短路径副本 `E:\PWSetup-v022-test.exe`（哈希核对未变）执行标准 NSIS `/S` 覆盖已停机的 `E:\ProductWarehouse`（原 v0.21.1），退出码 **0**；安装后 `VERSION=0.22.0`，HKCU `Version=0.22.0`。测试副本已删除，交付包未改。
- 安装阶段实际运行新脚本：`E:\ProductWarehouse\logs\setup-runtime.log`：`15:52:11 [INFO] Product Warehouse host setup starting: mode=ensure, admin=False.` → `15:52:25 Plan: Ready; actions: none` → `15:52:25 Host runtime is ready. No change needed.`。注册表 `HostRuntimeReady=1`、`HostRuntimePendingRestart=0`、`HostRuntimePreparedVersion=0.22.0`；安装文件 README 与 setup 脚本哈希与源码一致，`app` 中为唯一新 0.22.0 JAR。
- `.env` 仍 1,569 B，SHA-256 `b070ec35c0642095cf72e10eb2a8f1d04057966ab34fd287050fd7aff461a2d8` 与安装前一致；`product-warehouse-installed` 的 PostgreSQL/Redis 数据卷保留。没有重新创建/清空业务库。
- 用桌面快捷方式启动，根 `logs/launcher.log`：`15:52:45 Starting private ...` → `15:52:45 Checking Windows virtualization/WSL and Docker runtime (first-run preparation)...` → `15:52:52 Host runtime preparation reports Docker and Compose v2 ready.` → **`15:53:13 [INFO] READY v0.22.0: http://127.0.0.1:5173/ (backend 14144, frontend 10676)`**。前端 HTTP 200 且标题产品仓库；`/actuator/health` HTTP 200 UP；`/actuator/info` HTTP 200 `app.version=0.22.0`。后台 Java/Node 来自安装根自带 runtime。安装版保持运行供使用，开发栈8088未动。
- 结构化证据：`logs/verification/v022-runtime-bootstrap-evidence.json`。

### D. 验收边界

1. **已真实通过**：本机已就绪宿主的检测、直接复用、NSIS 覆盖及安装阶段自动调用、启动器前置检查、注册表状态、实际 v0.22.0 启动与 HTTP 健康；自动测试覆盖各决策/回执分支。
2. **尚未真机完整走通**：真正空白 Windows 上的 UAC 实点授权、DISM 启用功能、下载/更新 WSL、Docker Desktop 大文件下载、签名验证后的静默安装及重启续接。它们已实现并作 mock/编排/编译验证，但不能写成已在全新机实测通过；BIOS/UEFI 虚拟化关闭或网络不可用时会按日志给出阻塞/错误。
3. 未做卸载/重装恢复、未重跑业务 E2E/真实采集；沿用 v0.21.0 基线证据。GitHub 上传已按用户要求暂停，仅本地提交。下方为保留的 v0.21.1 历史报告正文。

---

# 历史报告：产品仓库管理系统 — v0.21.1（2026-12-30）

> 以下是 v0.21.1 桌面启动热修的历史验证记录。v0.21.0 的功能/浏览器验收原文已归档到 [VERIFICATION_v0.21.0.md](VERIFICATION_v0.21.0.md)，仅追溯时阅读。

## 1. 目标、根因与修复

- **问题**：Windows 安装版双击桌面/开始菜单快捷方式无界面。v0.21.0 图形启动器 `launcher/OneClickLauncher.cs` 用 `/target:winexe` 编译；直接启动没有控制台，入口无保护设置 `Console.Title` 会抛 `IOException`，导致后续启动逻辑没有执行。开发机从带控制台的 shell 运行不能复现真实快捷方式路径。
- **修复**：仅在启动器入口将装饰性的 `Console.Title = ...` 放入 `try { ... } catch (IOException) { } catch (PlatformNotSupportedException) { }`；设置标题失败时静默跳过，其余单实例/停止/启动逻辑未改。
- **版本与范围**：`backend/pom.xml`、`application.yml` 的 `app.version`、`backend/Dockerfile` jar 名、`frontend/package.json`、三处页面/布局版本显示统一到 **0.21.1**；构建脚本、业务源码/测试和数据库脚本未改。说明文档同步补充热修与安装版使用入口。

## 2. 自动化验证

| 检查 | 结果 | 原始记录 |
| --- | --- | --- |
| 后端测试，内存限制下 `mvn -B test` | **92 tests / 26 类，0 failures / 0 errors / 0 skipped；BUILD SUCCESS，Total time 00:48.685s** | [backend-v0211-test.log](../logs/verification/backend-v0211-test.log) |
| 后端可执行 JAR | `product-warehouse-backend-0.21.1.jar`，**69,293,839 字节**；SHA-256 `fdc15daebb36c04801a800b1f0a58b6d7feb1712b228b864488264e410691cee` | [backend-v0211-package.log](../logs/verification/backend-v0211-package.log) |
| 前端生产构建 | **1759 modules，built in 6.87s**；仅有既有 chunk >500kB 提示 | [frontend-v0211-build.log](../logs/verification/frontend-v0211-build.log) |
| 安装包构建 | exit 0；exe/.sha256/manifest 三方一致，PE ProductName `产品仓库管理系统`、ProductVersion/FileVersion `0.21.1` | [installer-v0211-build.log](../logs/verification/installer-v0211-build.log) |

本轮未修改业务逻辑，因此沿用 v0.21.0 的 92 个后端测试/浏览器 E2E/冒烟证据作回归；本轮未重跑旧真实微信窗口媒体采集或 mdview 指南渲染审美验收。

## 3. 构建产物与哈希

| 产物 | 大小 / 校验 |
| --- | --- |
| `backend/target/product-warehouse-backend-0.21.1.jar` | 69,293,839 B；SHA-256 `fdc15daebb36c04801a800b1f0a58b6d7feb1712b228b864488264e410691cee` |
| `dist/installer/ProductWarehouse-Setup-0.21.1.exe` | **118,802,578 B（约 113.3 MiB）**；SHA-256 `185b370693da272acde79ebaf143138b7d18956622c3e10d389c41a94cb621bb` |
| `ProductWarehouse-Setup-0.21.1.exe.sha256` / `ProductWarehouse-Setup-manifest.json` | `.sha256` 与实测哈希一致；manifest version `0.21.1`、bytes `118802578`、stagedPayloadBytes `226413324`、builtAtUtc `2026-12-30T11:54:13Z`，与实测 exe 哈希/大小一致 |
| 图形启动器（安装根 `ProductWarehouse.exe`） | 安装包携带的当前 `launcher/OneClickLauncher.cs` 编译产物，**25,600 B**；SHA-256 `772cff26294cb5ef3966cdb5dd892b73677d2f2b0e8dfd53c9be8b17be71f187` |

安装包未进行代码签名。旧版本安装包（0.20.0 及更早）原样保留作历史，不重写其归档记录。

## 4. 实装运行验证

### 4.1 真实覆盖安装与之前排障（必须如实说明）

在本机原安装目录 **`E:\ProductWarehouse`**（原 v0.21.0）更新为 v0.21.1 后实测。最初的静默尝试、图形向导从较深原路径启动时曾遇到“无法打开要写入的文件”或 TEMP 写入错误；当时手工把同次构建产物覆盖到原目录，先恢复了桌面启动。该手工阶段的结构化证据保留在 [v0211-installed-runtime-evidence.json](../logs/verification/v0211-installed-runtime-evidence.json)，不能单独当作标准安装器通过。

**后续已打通并实测标准 NSIS 安装包。** 2026-12-30 把原始 `ProductWarehouse-Setup-0.21.1.exe`（原哈希 `185b…21bb` 不变）复制到短 ASCII 本地路径 `E:\PWSetup-v0211-test.exe`，从新旧前后端已停止状态执行 `Start-Process E:\PWSetup-v0211-test.exe -ArgumentList '/S' -PassThru`，安装器退出码 **0**。`E:\ProductWarehouse\logs\launcher.log` 记录安装器于 20:46:53 停止旧前端、20:46:54 停止旧后端，随后实际替换程序文件；安装后注册表 `HKCU:\Software\ProductWarehouse` 的 Version、卸载项 DisplayVersion 均为 `0.21.1`，桌面/开始菜单快捷方式指向安装根 `ProductWarehouse.exe`，停止快捷方式带 `-Stop`。安装根现为 **NSIS 安装的官方 v0.21.1 启动器**（25,600 B，SHA-256 `772cff…f187`）、v0.21.1 JAR、新的 30 个前端文件与新脚本；`app`、`frontend`、`runtime`、`server`、`scripts` 均已由安装器覆盖。测试复制件已删除，原交付 exe 未改。

这次成功的是**短本地路径上的标准 NSIS `/S` 静默覆盖安装**；之前图形向导写入失败的记录仍保留为环境排障事实，不能反过来声称交互向导已通过，也不能无依据把失败归因于某一项环境因素。其他设备优先使用原包直接运行 v0.21.1；若双击或向导受阻，可按 [INSTALLER.md](INSTALLER.md) §5.4 将原包复制到简单的本地短路径并核对哈希后重试。

### 4.2 保留项与真实启动结果

- NSIS 只停止/替换 Java、Node 与程序文件，不重写用户配置或数据库卷。安装后 `.env` 仍为 **1,569 B**、SHA-256 `b070ec35c0642095cf72e10eb2a8f1d04057966ab34fd287050fd7aff461a2d8`，修改时间仍为 19:42:19；`README-INSTALL.txt` 为当前构建版本；`runtime` **176 文件 / 155,066,200 字节**。安装版容器项目 `product-warehouse-installed` 的 PostgreSQL（25432）与 Redis（26379）检查时均 healthy，挂载卷 `product-warehouse-installed_pgdata`；数据库可查询，Flyway 最大成功版本 9，当时 `sys_user=1`，业务表为空（`product/shop/publish_task/product_distribution/network_account=0`）。不要与源码开发 Docker 栈（8088 前端，`ms-*` 容器）混淆。
- **真实重启**：标准安装完成后前后端已停止；2026-12-30 20:47:34 以 `Start-Process "$env:USERPROFILE\Desktop\产品仓库.lnk"` 走桌面快捷方式，安装根启动器 PID 8556 成功拉起服务后按设计退出。`E:\ProductWarehouse\logs\launcher.log` 新记录：`2026-12-30 20:47:36 [INFO] Starting private PostgreSQL/Redis stack 'product-warehouse-installed'...`、`20:47:37 ... Starting backend product-warehouse-backend-0.21.1.jar with bundled JRE...`、`20:47:37 ... Starting frontend gateway with bundled Node on port 5173...`、**`20:47:46 [INFO] READY v0.21.1: http://127.0.0.1:5173/ (backend 16528, frontend 14968)`**。后台实际进程是 `E:\ProductWarehouse\runtime\jre\bin\java.exe` 与 `E:\ProductWarehouse\runtime\node\node.exe`，非系统 Java/Node。
- **前端**：GET <http://127.0.0.1:5173/> → HTTP **200**，标题产品仓库，入口 `/assets/index-CYvWrBux.js`；Chrome 页面为「工作概览 · 产品仓库」，当前管理员 admin，侧栏版本显示 **v0.21.1**。此前 20:05 的手工覆盖启动阶段也实际截过登录页 v0.21.1：[v0.21.1-installed-desktop-login.png](screenshots/v0.21.1-installed-desktop-login.png)。
- **后端**：GET <http://127.0.0.1:8080/actuator/health> → HTTP **200**、`{"status":"UP"}`；GET <http://127.0.0.1:8080/actuator/info> → HTTP **200**、`app.version=0.21.1`。未带凭据的 `/api/products` → HTTP **401**（符合鉴权预期，不是把 401 当通过业务功能）。
- 标准 NSIS 实装结构化证据：[v0211-nsis-install-evidence.json](../logs/verification/v0211-nsis-install-evidence.json)，真实重启后的截图：[v0211-nsis-installed-dashboard.webp](../logs/verification/v0211-nsis-installed-dashboard.webp)。较早的手工等价更新证据仍保留于 [v0211-installed-runtime-evidence.json](../logs/verification/v0211-installed-runtime-evidence.json)。
- 后续若安装版服务未运行：运行 `E:\ProductWarehouse\ProductWarehouse.exe`（同桌面快捷方式目标）等待就绪后打开 <http://127.0.0.1:5173/>。它读取的是安装目录，不是源码树。

## 5. 交付与使用口径

- 主安装包：`dist/installer/ProductWarehouse-Setup-0.21.1.exe` 及同名 `.sha256`、当前 manifest；说明文档三处同步：`docs/USER_GUIDE.md`、根 `使用说明.md`、`dist/installer/产品仓库管理系统使用说明.md`。
- 分发归档：见 `dist/ProductWarehouse-v0.21.1-Bundle.zip` 与其 `.sha256`（包含同次安装包、使用说明、mdview、校验/来源说明与打包说明）；包内 `SHA256SUMS.txt` 用于逐项核对。旧的 v0.21.0 Bundle 保留。
- 默认账号/人员管理/商品/分享导入等使用说明见 [USER_GUIDE.md](USER_GUIDE.md) 与 [PRODUCT_SUMMARY.md](PRODUCT_SUMMARY.md)。初始 `admin / 123456` 仅限可信本机/内网；当前页面不提供管理员自身修改/删除，正式对外使用前请按运维流程重置默认密码并限制访问。

## 6. 结论与边界

1. **本次目标已解决**：v0.21.1 修复无控制台启动器的异常；更进一步，官方 v0.21.1 安装包已从本机短本地路径完成标准 NSIS 静默覆盖，旧后端/前端被停止并替换，随后从桌面快捷方式在无控制台真实启动自带 JRE/Node，健康 UP、版本 0.21.1、Chrome 界面可见；`.env`、数据库卷/日志/配置保留。
2. **验收仍有边界**：本次通过的是标准 NSIS `/S` 静默覆盖；之前交互向导在本机上下文的写入失败未再次验证，也未完成卸载/重装、干净新机、安装版内全部业务交互回归。其他设备按 USER_GUIDE 安装并核对哈希；若向导仍受阻，可按 INSTALLER §5.4 在简单本地短路径重试，并以 `logs\launcher.log` 的 `READY v0.21.1`、`actuator/health=UP` 与界面为准，不能只看启动器窗口是否停留。
3. **未改变业务基线**：单管理员初始/清理数据、用户逐级新增/修改/重置/删除、无演示快捷登录、微信快手采集、本地副本、发布任务等仍以 v0.21.0 验证和用户指南为准；本轮没有触碰网络模式账号限制、微信真实 API 验证或 mdview 供应链边界。
