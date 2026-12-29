# v0.17.1 验证记录 — 快手纯文字分享导入

> 当前生效版本：**v0.17.1**（2026-12-26）。上一版 v0.17.0 记录归档为 [v0.17.0](VERIFICATION_v0.17.0.md)；v0.16.0 及更早历史报告保留。本报告只记录实际执行的检查，未验收的真实平台能力单列在 §5。

## 1. 结论摘要

| 项目 | 最终结果 |
| --- | --- |
| 后端全量测试 | `mvn -B test` **BUILD SUCCESS**；**77 tests / 20 类，0 failures / 0 errors / 0 skipped**，45.916 s |
| 最终后端产物 | `backend/target/product-warehouse-backend-0.17.1.jar`，69,247,234 字节，2026-12-26 18:02:25，SHA-256 `3f66b2a6b4bbf0d5a41d8bbb11d3fc37c9e4ab24827d763e6f4566ddaeccaf29` |
| 最终前端生产构建 | exit 0；**1759 modules，built in 7.15 s**，仅既有 chunk 体积提示 |
| 纯文字 UI 验收 | 默认运行实例上的 Edge headless：**4 / 4 checks，browserErrors=0** |
| 默认一键启动 | v0.17.1 于 18:17:28 启动成功（15 秒，PID 27804 / 17256）；会话交接导致旧进程回收后，18:20:51 再次启动成功，**14 秒就绪**；当前后端 PID 28008、前端 PID 6244 |
| 默认服务只读 smoke | 11 项全通过：health UP、`app.version=0.17.1`、前端 200、管理员登录、商品/店铺只读、纯文字 RESOLVED 且省略口令、私有卡片 `NEEDS_PUBLIC_LINK` 无商品、普通提及快手不误报 |
| Windows 安装包 | 重新构建 exit 0：`ProductWarehouse-Setup-0.17.1.exe` **118,758,750 字节**，SHA-256 `4286a2460aade0ed34c54e94077f12f74006bd5c69b7e78e2693e76024040246`，manifest/.sha256 一致 |
| 真实平台边界 | 纯文字仅本地提取卖家文案字段，**不访问快手页面/接口、不复核**标题/价格/销量/好评；公开链接与真实平台验收边界沿用 v0.17.0，未用真实拼多多会话完成线上导入 |

## 2. 本轮目标与边界

用户反馈“快手的链接分享为纯文字型”，并给出真实样例：

> 冬季时尚老人加绒奶奶加厚保暖女士针织毛线帽妈妈中老年帽子 ￥7.58 好物推荐，已售300+，100%好评，手慢无。长按复制此条消息，打开【快手】查看商品详情 `<口令占位符>`

样例没有 `http(s)` 网址，是快手 App 内使用的纯文字复制文案。v0.17.1 的目标是在已有「微信分享导入」中对这种输入做**本地解析**并带入新建商品表单，同时明确它不包含图片、视频、SKU、库存、商品编号、类目或平台规格。实际口令不写入测试脚本、日志、文档或响应；脚本中用占位符 `夏夜微风示例口令` 代替。

边界：

- 不访问外网、不调用任何 `ShareLinkResolver`、不写入 Goods、不保存/发布商品；只返回文案中实际存在的信息。
- 标题/参考价/卖家文案/销量与好评提示均为文案解析结果，未经平台页面或接口复核；前端明确提示核对后补充。
- `#小程序://…`、`小程序://…`、`wxaurl.cn` 私有卡片标记仍最优先拒绝为 `NEEDS_PUBLIC_LINK`；即使同一文本也含快手复制文案。
- 接口路径、权限、请求字段、响应外层结构与状态枚举不变；不新增数据库迁移或环境变量。

## 3. 实现清单

### 3.1 后端

- **新增** `shareimport/service/KuaishouPlainTextShareParser.java`（`@Component`，纯本地无 I/O）：
  - 将空白折叠后匹配快手复制/打开引导语（`CALL_TO_ACTION`，如“长按复制此条消息，打开【快手】查看商品详情”“复制此条消息，打开快手查看商品”等）；没有引导语返回空，不把普通提及快手误认为商品。
  - 从引导语前首个 `￥`/`¥` 金额取参考价（支持千分位逗号、1–2 位小数）；金额前为标题，金额后至引导语前为卖家文案。无金额时按“好物推荐 / 已售… / …%好评 / 手慢无”等卖家文案起点切分，并给出缺价警告。无可用标题返回空。标题截断至 255、描述至 2000 个 Unicode code point。
  - 输出 `HotLinkProduct`：`platform=KUAISHOU`、`platformLabel=快手小店`、`provider=快手纯文字分享`、`dataSource=快手纯文字分享（本地解析，未访问外部链接）`；`attributes` 恒含 `分享来源`，存在时含 `销量提示`（规范化如 `已售300+`）与 `好评率`（如 `100%`）。
  - `sourceUrl=""`、`externalId=""`、`mainImageUrl=null`、`detailImages=[]`、`videoUrls=[]`、`goodsFolder=null`、`assets=[]`；`warnings` 明示指标未复核、无素材/未生成 Goods、缺编号/SKU/库存/类目/规格。尾部口令不进入任何返回字段，也不写日志。
- **修改** `shareimport/service/ShareImportService.java`：构造器注入 `KuaishouPlainTextShareParser`（隔离单测的便捷构造器自动创建该解析器）。`resolve` 顺序为：修剪/空值（`INVALID_LINK`）→ 长度 1–4000（`INVALID_LINK`）→ 私有卡片守卫（`NEEDS_PUBLIC_LINK`，零外网）→ 纯文字解析（命中即 `RESOLVED`）→ 原 v0.17.0 URL 提取/校验/resolver。纯文字命中路径不会调用 resolver。
- **新增测试** `KuaishouPlainTextShareParserTest`（5 例）；`ShareImportServiceTest`（9 例）保持通过。
- **版本**：`backend/pom.xml`、`application.yml` 的 `app.version`、`backend/Dockerfile` 的 COPY jar 名同步为 0.17.1。

### 3.2 前端

- `frontend/src/components/WechatShareImportDialog.vue`：用 `dataSource` 含 `纯文字分享` 识别本地解析结果；弹窗说明与标签区分“快手纯文字本地解析”和“公开链接才访问网页”；纯文字结果卡显示标题、快手纯文字来源、参考价、文案信息（销量/好评）、0 图片/0 视频与无 Goods 提示、免责声明；不展示口令。编辑已有商品时禁用应用按钮并说明原因。
- `frontend/src/views/ProductsView.vue`：候选映射对纯文字结果同样执行编辑守卫；应用到新建表单时带入标题、上架名称、参考价、卖家文案与文案属性，图片/视频/Goods 字段为空；保留人工补全与保存步骤，不自动保存或发布。
- `frontend/package.json`、`MainLayout.vue`、`LoginView.vue`、`SetupView.vue` 的版本显示同步为 0.17.1。

### 3.3 契约与文档

- `POST /api/share-import/resolve` 仍为唯一入口，`product:write`，请求 `{text, channel?}` 不变，1–4000 字符不变；不新增数据库表/列/Flyway 迁移（仍 V1–V9），不新增环境变量或依赖。
- 已同步：`README.md`、`docs/ARCHITECTURE.md` §25、`docs/API_LIST.md` §16.3、`docs/VERIFICATION.md`（本文件）、`docs/INSTALLER.md`、`docs/WECHAT_SHARE_IMPORT_DESIGN.md` 补充说明；旧报告归档为 `docs/VERIFICATION_v0.17.0.md`。

## 4. 测试与验收证据

### 4.1 后端

- 全量测试命令（`backend` 目录）：`$env:JAVA_HOME='E:\JDK\Java 21'; & 'D:\dev-tools\apache-maven-3.9.16\bin\mvn.cmd' -B test`。日志 [backend-ks-plain-text-test.log](../logs/verification/backend-ks-plain-text-test.log)：`Tests run: 77, Failures: 0, Errors: 0, Skipped: 0`、`BUILD SUCCESS`、`Total time: 45.916 s`。Surefire 报告 20 个测试类合计 77 tests / 0 failures / 0 errors / 0 skipped。
- `KuaishouPlainTextShareParserTest` 5 例：真实纯文字样例无网址可识别；间距/复制文案变体与缺价不补造；千分位价格与“打开快手查看商品”；普通提及快手不成为商品；服务层对纯文字本地解析、不调用任何 URI resolver、响应不含口令。
- 最终打包：全量测试通过后在 18:02:25 执行 `mvn -B -DskipTests package`（`JAVA_HOME` 同上，`MAVEN_OPTS=-Xms128m -Xmx1024m`），日志 [backend-v0171-package.log](../logs/verification/backend-v0171-package.log)：BUILD SUCCESS（5.543 s）。产物 69,247,234 字节，SHA-256 `3f66b2a6b4bbf0d5a41d8bbb11d3fc37c9e4ab24827d763e6f4566ddaeccaf29`。
- **如实说明**：曾尝试在版本号更新后一条 `mvn -B package` 中重复全量测试；受当时本机内存压力影响，Maven/Surefire 的 fork JVM 异常退出（`SurefireBooterForkException`、`The forked VM terminated without properly saying goodbye`），同时间段还出现 `Could not reserve enough space in CodeHeap 'non-nmethods'` 与前端构建 `The system cannot execute the specified program`，属于环境资源失败，不是测试断言失败。之后重试前端构建与 `-DskipTests` 打包成功；从全量测试通过到最终打包，生产源码只改了版本号/显示，没有改业务逻辑或测试。

### 4.2 前端构建

- 最终 `pnpm.cmd run build`（`frontend` 目录）exit 0：`✓ 1759 modules transformed.`、`✓ built in 7.15s`，仅原有主 chunk 体积提示。日志 [frontend-v0171-build.log](../logs/verification/frontend-v0171-build.log)；构建产物即最终默认 Vite 前端 `frontend/dist/`。

### 4.3 默认运行实例上的纯文字 UI E2E（复跑通过）

- 环境：默认一键启动的 `http://127.0.0.1:5173`（后端 v0.17.1、默认库）；脚本用独立临时 Edge headless profile，不接触用户日常浏览器配置。未使用隔离库；验证仅打开分享导入弹窗、读取、应用到新建表单，**未点击保存/发布，未写入商品数据**。
- 脚本 `logs/verification/e2e-v017/ui-v0171-plaintext.mjs`；结果 `logs/verification/e2e-v017/ui-v0171-plaintext-result.json`；日志 `logs/verification/ui-v0171-plaintext.log`。重启默认服务后于 2026-12-26 18:18 左右复跑，**checks=4 passed=4 browserErrors=0，退出码 0**。
- 检查：

| # | 检查 | 结果 |
| --- | --- | --- |
| 1 | 分享导入界面说明支持快手纯文字商品分享，并区分本地解析与公开网页读取 | PASS |
| 2 | 真实纯文字样例读取成功：识别标题、参考价 ¥7.58、已售300+、100%好评；0 张图片、0 个视频、无 Goods 素材；结果文本与 DOM 不含占位口令 | PASS |
| 3 | 点击「应用到新建商品表单」后带入标题/上架名称、参考价、文案属性（分享来源/销量提示/好评率）；图片视频留空（goodsFields=0），未保存或发布 | PASS |
| 4 | 浏览器控制台无运行时错误（browserErrors=[]） | PASS |

- 截图：`docs/screenshots/v0.17.1-ks-plaintext-result.png`（本地解析结果卡）、`docs/screenshots/v0.17.1-ks-plaintext-form.png`（带入后的新建表单）。

### 4.4 默认服务重启与只读 smoke

- 交接前默认服务已不在监听；本轮执行 `.\一键启动.exe -NoBrowser -NoPause`，输出：18:17:28 启动、版本 v0.17.1、基础服务已就绪、后端于 18:17:43 就绪（PID 27804，`E:\JDK\Java 21\bin\java.exe`）、前端于 18:17:44 就绪（PID 17256），**15 秒成功**，exit 0。日志 `logs/one-click/launcher.log`、`backend.out.log`、`frontend.out.log`。之后会话切换导致刚启动的 Java/Node 子进程被宿主回收（日志无应用错误；健康检查连接被拒），于是于 18:20:51 再次执行同一启动器：18:21:05 后端就绪、18:21:07 前端就绪，**14 秒成功**，exit 0；当前后端 PID 28008、前端 PID 6244（监听 8080 / 5173），并已复跑下述只读 smoke 全通过。
- 只读 smoke 证据 [runtime-v0171-smoke.json](../logs/verification/runtime-v0171-smoke.json)（复跑脚本 [runtime-v0171-smoke.mjs](../logs/verification/runtime-v0171-smoke.mjs)）：`allPassed=true`，11 项检查全通过：
  - `/actuator/health=UP`、`/actuator/info` 的 `app.version=0.17.1`、前端 HTTP 200、`<title>产品仓库</title>`；
  - 管理员登录成功，`GET /api/products` 与 `GET /api/shops` 返回 code 0；`/api/hot-products/portals` 仍为 DOUYIN / WECHAT / KUAISHOU 三项；
  - `POST /api/share-import/resolve` 对占位口令的真实格式样例返回 `code=0, success=true, status=RESOLVED, platform=KUAISHOU, nextAction=REVIEW_AND_SAVE`，标题正确、`price=7.58`、属性 `{分享来源:快手纯文字分享, 销量提示:已售300+, 好评率:100%}`；`rawLeaked=false`、`rawNoTokenInProduct=true`，`sourceUrl=""`、`externalId=""`、`mainImageUrl=null`、`detailImages=[]`、`videoUrls=[]`、`goodsFolder=null`、`assets=[]`；
  - 私有卡片 `#小程序://快手小店/示例卡片` 返回 `NEEDS_PUBLIC_LINK`，`success=false`、无商品（代码路径在任何外网调用之前返回）；
  - 普通提及快手、无复制引导语的文字 `success=false`、无商品（不误报）。
- 未写入默认库业务数据；未调用真实平台写接口或真实平台商品页。仅管理员登录、只读查询与分享导入解析。

### 4.5 Windows 安装包重建

- 前一次打包在写入 manifest 前被中断，不采用其不完整状态。本轮重新执行 `powershell.exe -NoLogo -NoProfile -ExecutionPolicy Bypass -File .\scripts\build-installer.ps1` 并等待完成：exit 0，日志 [installer-v0171-build.log](../logs/verification/installer-v0171-build.log) 含 NSIS 完成与最终摘要。打包使用已完成的 v0.17.1 后端 jar 与前端 dist，安装器源码中版本来自 pom（`0.17.1` / `0.17.1.0`）。
- 产物与哈希（与 `dist/installer/ProductWarehouse-Setup-manifest.json` 和 `.sha256` 一致，且用 `Get-FileHash` 复核）：

| 文件 | 大小 | SHA-256 |
| --- | --- | --- |
| `dist/installer/ProductWarehouse-Setup-0.17.1.exe` | 118,758,750 字节（约 113.3 MiB） | `4286a2460aade0ed34c54e94077f12f74006bd5c69b7e78e2693e76024040246` |
| manifest | 469 字节，version=0.17.1，stagedPayloadBytes=226,344,058，builtAtUtc=2026-12-26T10:15:35.0625783Z | — |
| `dist/installer/ProductWarehouse-Setup-0.17.1.exe.sha256` | 100 字节 | 与上一致 |

- **未重复**整轮静默安装、覆盖安装、bundled 运行时启动、卸载保留/彻底清理实机验收；上一版 v0.17.0 的完整记录见 [VERIFICATION_v0.17.0.md](VERIFICATION_v0.17.0.md) 与 [INSTALLER.md](INSTALLER.md)。v0.17.1 与 v0.17.0 安装器脚本/运行时相同，仅应用产物与版本更新；仍不是代码签名发行版。

## 5. 未验证范围与已知边界

1. **只解析本地文案，不验证平台真实性**：标题、参考价、销量提示、好评率均来自分享文案；没有访问快手页面/接口，无法确认字段与当前商品完全一致，前端与 `warnings` 已要求人工核对。不保证每条快手分享都能解析；格式变化、缺少可识别引导语或价格/标题结构不同可能不命中。
2. **缺失字段不补造**：没有商品编号、店铺、SKU、库存、类目、平台规格、主图、详情图、视频、Goods 目录；需用户在新建表单补充。纯文字结果不可在编辑已有商品时应用，避免覆盖已有宣传素材。
3. **口令隐私**：尾部口令不返回、不保存、不计入属性/描述；日志与文档均用占位符。原始用户粘贴文本不写入任何持久化字段。
4. **公开链接边界不变**：v0.17.0 的快手/拼多多公开网页读取仍以本地夹具/契约桩/隔离实验验证为主；**真实拼多多 H5 登录会话、真实快手页面线上导入未验收**；私有小程序卡片不可直接读取；微信小店解析仍为预留。详见 [VERIFICATION_v0.17.0.md](VERIFICATION_v0.17.0.md)。
5. **最终 jar 的测试方式**：全量测试是在同一生产源码通过 `mvn -B test` 完成；最终 `mvn -B -DskipTests package` 只是跳过重复测试重新打包。带测试的最终一次 `mvn package` 失败是 Surefire fork JVM 资源异常，不是断言失败；没有为通过而修改/跳过任何测试断言。
6. **安装版**：v0.17.1 只验证安装包构建成功、文件大小/哈希/manifest 一致，未重新跑安装/覆盖/卸载交互。Docker 引擎、Docker Compose v2 仍是安装版运行时前置条件。
7. **容器/MySQL**：本机未重建 Docker 镜像；MySQL 8 未实机回归。本版无数据库迁移，沿用 v0.17.0 的 V1–V9 状态。

## 6. 证据、归档与清理

- 归档：`docs/VERIFICATION_v0.17.0.md`；历史 v0.16.0 及更早报告保留。
- 本轮日志：`logs/verification/backend-ks-plain-text-test.log`、`backend-v0171-package.log`、`frontend-v0171-build.log`、`ui-v0171-plaintext.log`、`e2e-v017/ui-v0171-plaintext-result.json`、`ks-plain-text-live-api.log`（前轮在线接口证据，含占位口令且 rawLeaked=false）、`runtime-v0171-smoke.json`、`installer-v0171-build.log`。
- 截图：`docs/screenshots/v0.17.1-ks-plaintext-result.png`、`v0.17.1-ks-plaintext-form.png`；最终版本截图由重启后的 E2E 复跑重写。
- 临时 Edge 使用独立 profile，不读取用户日常浏览器；未新建隔离数据库。未新增/修改默认库业务数据。默认服务保留运行：<http://127.0.0.1:5173/>（后端 8080、前端 5173）。
- 交接说明：v0.17.1 代码、测试与初次打包由前一会话完成到构建阶段；该会话因上下文超限中断。本轮接手后验证了现有代码与测试结果、重启默认服务、复跑 UI 与只读 smoke、重建安装包（修复未完成 manifest）、更新文档并归档旧报告。
