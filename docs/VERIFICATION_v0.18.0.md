# v0.18.0 验证记录 — 微信快手小程序窗口读取插件（Windows 桌面）

> 当前生效版本：**v0.18.0**（2026-12-26）。上一版 [v0.17.1](VERIFICATION_v0.17.1.md)、[v0.17.0](VERIFICATION_v0.17.0.md) 及更早报告保留。本报告只记录实际执行的检查；未验证的真实平台能力单列在 §5。

## 1. 结论摘要

| 项目 | 最终结果 |
| --- | --- |
| 真实可行性 | **可行（有边界）**：微信「文件传输助手」中的真实快手商品卡片打开后，微信 WMPF（`WeChatAppEx`）的「快手短视频」窗口暴露 UIA 文本树，实测读到 **77 条文本节点**，含标题、券后参考价 ¥7.58 起、店铺、已售、好评率、4款可选、10 张轮播、卖点、发货与商品参数 |
| 后端全量测试 | `mvn -B test` **BUILD SUCCESS**；**83 tests / 22 类，0 failures / 0 errors / 0 skipped**，57.162 s（新增窗口解析 5 例 + 默认关闭 1 例） |
| 最终后端产物 | `backend/target/product-warehouse-backend-0.18.0.jar`，69,266,060 字节，2026-12-26 18:38:37，SHA-256 `18fbd6bd6d2d6e8c750a68313b9f3bb3a9999b5857c72e031b243a6b52da2b64` |
| 最终前端生产构建 | exit 0；**1759 modules，built in 7.47 s**，仅既有 chunk 体积提示 |
| 真实窗口 UI E2E | 默认实例 v0.18.0 + 已打开的真实微信 WMPF 窗口：**4 / 4 checks，browserErrors=0**；带进新建表单、未保存/发布 |
| 旧功能回归 | v0.17.1 纯文字 UI E2E 复跑 **4 / 4**；全部后端单测含分享导入、商品、微信、搜索等通过 |
| 默认一键启动 | v0.18.0 于 18:38:48 启动、18:39:02 前端就绪，**13 秒成功**；后端 PID 19548、前端 PID 18980；health UP、`app.version=0.18.0`、前端 200 |
| 运行时只读 smoke | `runtime-v018-smoke.json` **11 项全通过**（health/版本/前端/登录/商品店铺只读/纯文字 RESOLVED 且无口令/私有卡片拒绝/普通文本不误报） |
| 安装包 | 重建 exit 0：`ProductWarehouse-Setup-0.18.0.exe` **118,773,042 字节**，SHA-256 `9445bfb54e1fc01ab7e27320608cf823093ef23b69096bc38e58d62fa9ea10ca`；manifest/.sha256 一致；助手已由构建脚本打入并断言存在；**未重复整轮安装交互验收** |
| 验收边界 | 仅同一台 Windows 电脑、后端与已登录微信同机、用户手动在 WMS 触发、已打开快手「快手短视频」小程序商品详情窗口；仅读 UIA 可见文本，不调用快手接口、不读聊天记录/剪贴板/数据库、不发送输入、不下载图片/视频/SKU 明细 |

## 2. 目标与交付

用户要求“制作最开始说的插件，通过微信文件传输助手的测试快手商品测试可行性”。原目标是从微信里打开快手商品小程序链接时读取仓库所需商品信息。本轮实际验证路径：

1. 微信桌面版「文件传输助手」中已有一张真实快手商品卡片（时间 18:27，带标题前缀与快手短视频小程序标识）。
2. 点击卡片 → 微信启动独立 WMPF 窗口 `WeChatAppEx` 标题「快手短视频」，加载「商品详情」页面。
3. 新增的 WMS 插件按钮读取当前窗口可见文本 → 后端解析 → 展示结果卡 → 人工核对后应用到新建商品表单。
4. 没有把“能读当前窗口”夸大成“自动监听任意微信消息/远程抓取/官方 API”。真实测到的字段和缺失字段分别记录。

## 3. 实现清单

### 3.1 后端

- `shareimport/api/ShareImportController.java`：新增 `POST /api/share-import/window/kuaishou`，`@PreAuthorize("hasAuthority('product:write')")`，无请求体；返回 `ApiResponse<ShareImportResponse>`。
- 新增 `shareimport/service/WechatKuaishouWindowCaptureService.java`：读取 `app.wechat-capture` 配置；仅 Windows；定位助手（配置路径，或 `工作目录/tools/wechat-kuaishou-reader/read-kuaishou-window.ps1` / `../tools/...`）；启动 PowerShell；默认 20s 超时；临时 JSON 与进程日志写到系统临时目录并在 finally 清理；解析 JSON 的 `ok/code/texts`；异常不返回/记录原始文本；日志只记录文本数/耗时/错误类/退出码。
- 新增 `shareimport/service/KuaishouWindowCaptureParser.java`：纯本地解析 77 条文本；页面必须含「商品详情」及购买区域；标题取商品评价/店铺体验前满足过滤的最长中文片段；解析券后/到手/活动/秒杀等价格类型、已优惠、已售、近30天好评率、人逛过、店铺销量、N款可选、N 张轮播、服务保障、发货时效/发货地/包邮/货期、店铺名/体验/粉丝销量/客服、卖家卖点、最后一段「商品详情」后的成对商品参数；缺字段不造，输出 `warnings`。
- 返回 `HotLinkProduct`：`provider=微信小程序窗口读取`、`dataSource=微信小程序窗口读取（快手短视频，本地 UI Automation）`、`platform=KUAISHOU`/`label=快手小店`；`price=7.58`（参考价/券后价）、`shopName=锤子龘犇`、`description`=卖家卖点、`attributes` 20 项（含嵌套 `商品参数`）；`sourceUrl/externalId=""`、`mainImageUrl=null`、所有媒体/素材/Goods 列表为空。
- `shareimport/dto/ShareImportStatus.java`：新增 `CAPTURE_DISABLED`、`CAPTURE_WINDOW_NOT_FOUND`、`CAPTURE_PAGE_NOT_RECOGNIZED`、`CAPTURE_FAILED`。
- `config/AppProperties.java` + `application.yml`：新增 `app.wechat-capture` 配置组：`enabled`（默认 false）、`powershell-path`、`script-path`、`window-title=快手短视频`、`process-name=WeChatAppEx`、`timeout-seconds=20`、`max-text-nodes=5000`。根 `.env.example` 有注释并示例设为 true；本地根 `.env` 设为 `APP_WECHAT_CAPTURE_ENABLED=true`；`.env.example` 提示共享/无头服务器关闭。
- 版本号：`backend/pom.xml`、`app.version`、Dockerfile COPY jar 名改为 0.18.0；无数据库迁移（仍 V1–V9）、无新外部网络配置、无第三方依赖。

### 3.2 Windows 助手与安装

- 新增 `tools/wechat-kuaishou-reader/read-kuaishou-window.ps1`：纯 ASCII、UTF-8 无 BOM；使用 .NET `UIAutomationClient`/`UIAutomationTypes`；找 `WeChatAppEx` 的顶层窗口，标题匹配参数，边界有效；优先非离屏、面积最大；收集后代所有 `ControlType.Text` 的 `.Current.Name`；UTF-8 无 BOM JSON 写出 `ok/code/windowTitle/processName/processId/width/height/capturedAt/textCount/nodeCount/texts[]`；找不到返回 `WINDOW_NOT_FOUND`。**只读 UIA，不发送键盘/鼠标输入、不截图、不读剪贴板/微信数据库、不联网。**
- `scripts/build-installer.ps1`：复制 `tools\wechat-kuaishou-reader\read-kuaishou-window.ps1` 到 `stage\app\tools\wechat-kuaishou-reader\`，并在复制前 `Assert-File`。
- `installer/runtime/one-click-start.ps1`：安装版首次生成 `.env` 的列表新增 `APP_WECHAT_CAPTURE_ENABLED=true`。

### 3.3 前端

- `frontend/src/api/types.ts`：`ShareImportStatus` 加 4 个 `CAPTURE_*` 状态。
- `frontend/src/api/media.ts`：新增 `captureKuaishouFromWechatWindow()` → `POST /share-import/window/kuaishou`，超时 30s。
- `frontend/src/components/WechatShareImportDialog.vue`：弹窗顶部说明更新；新增“方式二 · 读取微信里已打开的快手商品小程序”卡片与「读取已打开的快手商品」按钮（`capturing` 与文字读取互斥、关闭/清空禁用保护）；状态标题/操作指引增加 4 个捕获状态；成功结果卡 `windowCapture` 分支显示“已读取小程序窗口”、来源平台“快手小店（微信小程序窗口读取）”、页面轮播数量“N 张，未抓取文件”、页面数据“已售332件 · 好评率 100%”、方式说明/免责声明/编辑态禁用；新增绿色卡片样式与移动端换行。
- `frontend/src/views/ProductsView.vue`：`applyOfficialLink` 识别 `dataSource` 含“小程序窗口”的候选，与纯文字结果一样视为本地文本草稿：新建带入字段并提示补全，编辑态禁止应用；成功 toast 区分窗口结果。
- `frontend/src/data/apiList.ts`：`/api/share-import/resolve` 描述更新纯文字；新增 `/api/share-import/window/kuaishou` 条目（权限、说明、响应字段、失败状态），页面接口计数自动变为 61。版本显示（MainLayout/LoginView/SetupView/package.json）统一为 0.18.0。

## 4. 测试与验收证据

### 4.1 真实微信「文件传输助手」可行性实验

- 桌面 CUA 读取到微信窗口当前会话为「文件传输助手」，18:27 收到一张来自「快手短视频」小程序卡片的商品卡片；卡片标题含“冬季时尚老人加绒奶奶加厚保暖女士针织毛线帽妈妈中老年帽子 ￥7.58…”，缩略图为红色针织帽。
- 通过窗口点击卡片后，出现 `WeChatAppEx` 所属的独立窗口，标题「快手短视频」，窗口尺寸约 523×980；加载完成后（小程序日志 `pages/detail/index onReady`）页面显示「商品详情」、电商服务说明、1/10 轮播、4款可选、券后 ¥7.58 起、已优惠2元、已售332件、标题、卖点、店铺与购物按钮。
- 首次未激活窗口时 CUA 的 UIA 树是空的；激活后 UIA 树返回完整 `Document/RootWebArea` 和 77 个 Text 节点。随后专门验证：**即使焦点回到微信主窗口（小程序窗口非前台），直接运行的 PowerShell UIA 助手仍读到 77 条文本**；UI E2E 由 headless Edge 调用也成功。**没有把“激活后能读”误当成“未加载完也能读”；插件只要求窗口已加载并保持打开，不要求位于前台。**
- 截图证据：`docs/screenshots/v0.18.0-wechat-file-transfer-assistant.png`（文件传输助手与卡片）、`v0.18.0-wechat-ks-miniprogram.png`（打开后的快手商品详情窗口）。
- 原始 UIA 文本证据：`logs/verification/ks-window-capture-uia-live.json`（`ok=true`, `windowTitle=快手短视频`, `processName=WeChatAppEx`, `textCount=77`, `nodeCount=77`，约 830 ms）。
- 解析出的字段（真实样例）：标题同上；店铺 `锤子龘犇`；`price=7.58`、`价格类型=券后价`、`已优惠=2元`、`已售=已售332件`、`近30天好评率=100%`、`浏览热度=2.7万+人逛过`、`店铺销量=50万+`、`可选款式=4款可选`、`页面图片数=10`、`服务保障=破损包退；7天无理由退货；晚发立赔；资质保障`、`发货时效=预计36小时内发货 12月29日送达`、`发货地=浙江省金华市发出`、`运费=包邮`、`货期状态=现货`、`店铺体验=优秀`、`店铺粉丝与总销量=粉丝数 1.0万·总销量 50.1万`、`客服表现=平均45秒回复`、`商品参数={主材质:醋酯纤维,帽顶款式:圆顶,帽檐款式:短檐,适用人群:通用,款式细节:磨边}`、`卖点=加绒加厚柔软包裹；冬季锁温神器`。
- **未读取/不补造**：商品编号、公开链接、图片/视频 URL 或二进制、具体 SKU 规格/条码/库存/各款价格、品牌、标准类目、平台规格。页面轮播显示 10 张只是页面文字，未下载任何文件，`goodsFolder=null`、`assets=[]`，不生成 Goods 素材。

### 4.2 后端测试与构建

- `mvn -B test`（`JAVA_HOME=E:\JDK\Java 21`，`MAVEN_OPTS=-Xms128m -Xmx1024m`），日志 [backend-ks-window-capture-test.log](../logs/verification/backend-ks-window-capture-test.log)：**83 tests / 22 类，0 failures / 0 errors / 0 skipped，BUILD SUCCESS，57.162 s**。
- 新增 `KuaishouWindowCaptureParserTest` 5 例：真实 77 条文本夹具的标题/菜价/店铺/20 个属性/warnings/空素材；非商品文本与只有标题/价格不构成商品；千分位人民币 1,299.00 与 ￥/¥ 变体；缺价时 price null 并警告；买家评价不被当作标题。
- 新增 `WechatKuaishouWindowCaptureServiceTest` 1 例：默认配置 disabled，返回 `CAPTURE_DISABLED`、`product=null`、nextAction=`USE_PASTE_OR_MANUAL_INPUT`，不启动助手。
- 真实夹具 `backend/src/test/resources/shareimport/kuaishou-window-live.json` 来自 `ks-window-capture-uia-live.json` 的 77 条文本，无聊天内容/口令。
- 聚焦复跑 `mvn -B -Dtest=KuaishouWindowCaptureParserTest,WechatKuaishouWindowCaptureServiceTest test` 通过 6/6（最终加店铺属性断言后的日志 `ks-window-capture-focused.log`）；全量在加断言前同一生产源码上 83/83 通过。
- 最终打包 `mvn -B -DskipTests package` 18:38:37 成功，日志 [backend-v018-package.log](../logs/verification/backend-v018-package.log)；jar 69,266,060 B，SHA-256 `18fbd6bd6d2d6e8c750a68313b9f3bb3a9999b5857c72e031b243a6b52da2b64`。

### 4.3 前端构建

- `pnpm run build`（`frontend`）exit 0：`✓ 1759 modules transformed.`、`✓ built in 7.47s`，仅原有主 chunk 体积提示。日志 [frontend-ks-window-capture-build.log](../logs/verification/frontend-ks-window-capture-build.log)；产物 `frontend/dist/`。

### 4.4 后端真实接口调用（默认 v0.18.0 实例）

- 后端已在 8080 运行 v0.18.0，微信 WMPF 窗口保持打开。通过 `logs/verification/ks-window-capture-live-api.mjs` 先管理员登录再 `POST /api/share-import/window/kuaishou`（`{}`）。
- 结果 [ks-window-capture-live-api.json](../logs/verification/ks-window-capture-live-api.json)：HTTP 200，`code=0`，`success=true`，`status=RESOLVED`，`platform=KUAISHOU`，`nextAction=REVIEW_AND_SAVE`，耗时 **708 ms**；`product.title` 正确、`price=7.58`、`shopName=锤子龘犇`、`attributes` 20 项、`warnings` 5 条、`sourceUrl`/`externalId` 空、`mainImageUrl=null`、`detailImages`/`videoUrls`/`assets`/`downloadWarnings` 均空。
- 同时以同一服务端配置测试 `/api/share-import/resolve` 的旧纯文字/私有卡片路径：`runtime-v018-smoke.json` 11 项全通过（`status=RESOLVED`、`price=7.58`、`rawLeaked=false`；私有卡片 `NEEDS_PUBLIC_LINK` 且无商品；普通提到快手不误报）。

### 4.5 真实窗口 UI E2E（通过）

- 环境：默认运行实例 `http://127.0.0.1:5173`（Vite 前端、后端 v0.18.0、默认库），真实微信文件传输助手已收到的快手卡片经点击打开的 WMPF 窗口保持打开；测试浏览器为临时独立 profile 的 Edge headless（`--headless=new`，端口 9365），不接触用户 Chrome/日常配置。脚本通过 CDP 登录 admin 后只在 UI 操作；没有点击保存/发布。
- 脚本 `logs/verification/e2e-v018/ui-v018-ks-window.mjs`；结构化证据 `logs/verification/e2e-v018/ui-v018-ks-window-result.json`；日志 `logs/verification/ui-v018-ks-window.log`；**checks=4 passed=4 browserErrors=0，退出码 0**。
- 检查：

| # | 检查 | 结果 |
| --- | --- | --- |
| 1 | 弹窗新增「方式二 · 读取微信里已打开的快手商品小程序」与「读取已打开的快手商品」按钮；显示「文件传输助手」「仅 Windows 桌面」「不读取聊天记录 / 剪贴板」「不访问外网」 | PASS |
| 2 | 点击读取后真实接口返回成功：结果卡“已读取小程序窗口”、来源平台“快手小店（微信小程序窗口读取）”、标题正确、参考价 ¥7.58、店铺锤子龘犇、“页面轮播 10 张，未抓取文件”、“已售332件 · 好评率 100%”、卖点两行、警告含“未调用快手官方接口”“券后价”“未读取具体规格、条码、价格或库存”；结果容器 images=0；应用按钮可用 | PASS |
| 3 | 点击「应用到新建商品表单」后：标题/上架名称均为真实标题；价格输入 7.58；描述含“加绒加厚柔软包裹 / 冬季锁温神器”；扩展属性 JSON 含分享来源/已售332件/近30天好评率/锤子龘犇/主材质/醋酯纤维/可选款式/商品参数/页面图片数；无 Goods 文件字段；仅 1 个可见新建商品对话框（dialogCount=1）；未保存或发布 | PASS |
| 4 | 浏览器控制台无运行时错误（browserErrors=[]） | PASS |

- 截图：`docs/screenshots/v0.18.0-ks-window-result.png`、`v0.18.0-ks-window-form.png`。测试后点击「取消」关闭新建表单；未创建商品记录。

### 4.6 旧功能回归

- 复跑 v0.17.1 `logs/verification/e2e-v017/ui-v0171-plaintext.mjs`（Edge headless 端口 9364）对当前 v0.18.0 默认实例：**4 / 4 checks，browserErrors=0**。纯文字结果卡仍识别“已识别分享文案 / 纯文字本地解析 / ¥7.58 / 已售300+ · 100%好评 / 0 张图片 · 0 个视频 / 不显示口令”，并能带入新建表单。日志 `logs/verification/ui-v0171-plaintext.log`。
- 该复跑重写了 `docs/screenshots/v0.17.1-ks-plaintext-result.png` / `-form.png`，是 v0.18.0 界面下的纯文字回归截图；旧版视觉仍可从归档报告说明推断。

### 4.7 默认运行实例 smoke

- `.\一键启动.exe -NoBrowser -NoPause`：18:38:48 启动，v0.18.0，13 秒成功；后端 18:38:51 启动（PID 19548，`E:\JDK\Java 21\bin\java.exe`），前端 18:38:51 启动、18:39:02 就绪（PID 18980）。当前 8080/PID 19548、5173/PID 18980 仍监听。日志 `logs/one-click/launcher.log`、`backend.out.log`、`frontend.out.log`。
- [runtime-v018-smoke.json](../logs/verification/runtime-v018-smoke.json)（脚本 [runtime-v018-smoke.mjs](../logs/verification/runtime-v018-smoke.mjs)）`allPassed=true`，11 项：health UP、version 0.18.0、frontend 200/<title>产品仓库、admin 登录、`/api/products` 与 `/api/shops` code 0、portals 三项、纯文字 RESOLVED 且无口令、私有卡片 NEEDS_PUBLIC_LINK 无商品、普通提及不误报。
- 重启时旧 v0.17.1 服务已用 `一键启动.exe -Stop -NoPause` 停止（exit 0，旧 PID 28008/6244）；未改动默认库业务数据。验证只使用管理员登录、只读查询、window/resolve 读接口与 UI 表单草稿。

### 4.8 Windows 安装包重建

- 在 v0.18.0 后端/前端完成后运行 `powershell.exe -NoLogo -NoProfile -ExecutionPolicy Bypass -File .\scripts\build-installer.ps1`，exit 0；日志 [installer-v018-build.log](../logs/verification/installer-v018-build.log) 含 NSIS 完成摘要。构建脚本更新为复制并断言窗口助手文件存在；安装版运行时 `.env` 模板新增 `APP_WECHAT_CAPTURE_ENABLED=true`。
- `dist/installer/ProductWarehouse-Setup-0.18.0.exe` **118,773,042 字节**（113.3 MiB），SHA-256 `9445bfb54e1fc01ab7e27320608cf823093ef23b69096bc38e58d62fa9ea10ca`；`.sha256` 一致；manifest：version 0.18.0、bytes 118773042、sha256 同上、stagedPayloadBytes 226,375,597、builtAtUtc 2026-12-26T10:44:45.0668790Z；`Get-FileHash` 复核一致；EXE FileVersion/ProductVersion=0.18.0，ProductName=产品仓库管理系统。
- **未做**：v0.18.0 未重跑静默安装/覆盖安装/卸载/保留数据/清理实机流程，也未在安装副本内实际点击调用 UIA 助手；这些边界属于 v0.17.0 的完整安装记录（见归档报告与 [INSTALLER.md](INSTALLER.md)）或需在目标机再冒烟。安装版依赖 Docker/Compose v2 不变，且窗口插件依赖目标机 Windows 微信。

## 5. 未验证范围与已知边界

1. **不是自动监听/远程采集**：必须用户先在微信点击卡片打开快手小程序并保持窗口打开，然后在 WMS 点击读取。不监听文件传输助手新消息、不读微信聊天数据库、不读剪贴板、不模拟输入、不自动打开卡片/点击购买。
2. **同机 Windows 桌面限制**：后端运行在 Linux/Docker/远程服务器或与微信不在一台机器时，返回 `CAPTURE_DISABLED` 或 `CAPTURE_FAILED`；不读取 LAN 客户端电脑上的微信。
3. **依赖 WMPF/UI Automation**：在本次机器当前 Windows 微信版本、当前网络和页面版本上验证。其他微信版本、系统语言、缩放/多屏、窗口最小化/关闭、页面未加载完、小程序改版都可能读不到或字段变化（`WINDOW_NOT_FOUND`/`PAGE_NOT_RECOGNIZED`/字段缺失）。未做跨版本/跨机器兼容性矩阵。
4. **数据非官方**：标题/店铺/价格/销量/好评等来自窗口可见文案，未经快手官方接口复核；`券后价`、已优惠、销量、好评率仅为页面自述，实际以小程序下单页为准。只对「快手短视频」窗口、当前商品详情设计，不能读取首页、直播、店铺列表、售后/规格选择弹层等；未验证任意其它小程序或卡片。
5. **缺失字段**：不获取商品编号、公开链接、图片/视频文件或 URL、Goods 素材、具体 SKU 规格/条码/库存/各款价格、品牌、标准类目、平台规格；`4款可选` 仅属性，不生成 4 条 SKU。没有官方 ID 去重；需人工在表单补全并手动保存，不自动保存或发布。
6. **安装版未实际验收**：只构建/哈希/manifest 核对与助手打包断言；未在干净机器/第二台机器上重复安装验收；未验证安装副本内 UIA 助手实际运行。旧版真实安装验收记录属于 v0.17.0。
7. **安全/隐私**：helper 只读窗口 UIA Text；不读取微信账号密码、Cookie、聊天数据库或剪贴板；不写响应原文。启用开关默认关闭，共享/多用户后端建议保持关闭。该插件不是快手开放平台的替代，也不声称对所有快手商品长期可用。

## 6. 证据、归档与清理

- 归档：[VERIFICATION_v0.17.1.md](VERIFICATION_v0.17.1.md)、[VERIFICATION_v0.17.0.md](VERIFICATION_v0.17.0.md) 及更早历史报告保留。
- 本轮关键证据：`docs/WECHAT_KUAISHOU_WINDOW_PLUGIN.md`；日志 `backend-ks-window-capture-test.log`、`ks-window-capture-focused.log`、`backend-v018-package.log`、`frontend-ks-window-capture-build.log`、`ks-window-capture-uia-live.json`、`ks-window-capture-live-api.json`、`ks-window-capture-live-api.mjs`、`ui-v018-ks-window.log`、`e2e-v018/ui-v018-ks-window.mjs`、`e2e-v018/ui-v018-ks-window-result.json`、`ui-v0171-plaintext.log`、`runtime-v018-smoke.json`、`runtime-v018-smoke.mjs`、`installer-v018-build.log`；测试夹具 `backend/src/test/resources/shareimport/kuaishou-window-live.json`。
- 截图：`docs/screenshots/v0.18.0-wechat-file-transfer-assistant.png`、`v0.18.0-wechat-ks-miniprogram.png`、`v0.18.0-ks-window-result.png`、`v0.18.0-ks-window-form.png`（另有 v0.17.1 回归重写的旧名截图）。
- 临时文件：会话工作区 `_wxfeasibility/` 仅用于调试，验收后已清理；交付文件中不包含聊天记录、口令、Cookie、Token 或微信数据库内容。UIA 原始文本仅来自公开商品详情窗口（商品文案），已作为测试夹具/证据存档。
- 当前默认服务运行：<http://127.0.0.1:5173/>（后端 8080）。微信窗口保持由用户/测试打开的状态；未关闭用户自己的微信主窗口。
