# v0.11.0 验证记录 · 快手小店 / 拼多多关键词查找与批量带入

> 验证日期：2026-12-23 · 适用版本：**v0.11.0**
> 对应需求：为采集素材增加快手小店关键词直接查找、跨页勾选并批量带入新建商品表单；拼多多提供同样的查找与批量带入逻辑，同时保留原官方链接采集。
> **验收边界：自动化、构建、浏览器 E2E 和最终启动均在本机完成；快手、拼多多只调用自写本地 HTTP 契约桩，没有使用真实商家凭据，也没有调用两平台的线上接口。这是一份工程与本地契约验证报告，不是平台线上验收结论。**

## 1. 结论摘要

| 项目 | 最终结果 | 证据 |
| --- | --- | --- |
| 后端测试与打包 | **53 tests / 15 类，0 failures / 0 errors / 0 skipped；BUILD SUCCESS**，用时 40.351 s | `logs/verification/backend-v011-package.log` |
| 新增关键词搜索测试 | **3 例全部通过**，覆盖快手两级翻页与签名、拼多多签名与翻页、错误与会话保护 | `HotSearchIntegrationTest.java`、上方日志 |
| 后端最终产物 | `backend/target/product-warehouse-backend-0.11.0.jar`，**69,180,057 字节**，2026-12-23 20:45:19 | Maven `package` 输出 |
| 前端构建 | **1752 modules transformed，built in 6.80 s**，exit 0；仅既有 chunk 体积提示 | `logs/verification/frontend-v011-build.log` |
| 浏览器 E2E | **24 / 24 检查通过，browserErrors=0**，本地 Edge 无头浏览器 | `logs/verification/e2e-v011/ui-e2e-result.json`、`logs/verification/ui-v011-search.log` |
| 最终默认入口 | 一键启动冷启动成功，用时 13 s；`/actuator/info` 返回 **app.version=0.11.0**；复用检测成功 | `logs/verification/runtime-v011-smoke.json`、`logs/verification/launcher-v011-reuse.log` |
| 真实平台验证 | **未进行**：无快手/拼多多真实凭据，未确认账户权限、真实返回结构、价格/库存/销量实时值或平台当前网关可用性 | 见 §7 |

最终运行地址：**http://127.0.0.1:5173/**；后端 `http://127.0.0.1:8080`（运行进程以交付时的端口检查为准）。旧版记录保存在 [VERIFICATION_v0.10.1.md](./VERIFICATION_v0.10.1.md) 与 [VERIFICATION_v0.9.0.md](./VERIFICATION_v0.9.0.md)。

## 2. 自动化测试

### 2.1 测试分布

| 测试类 | 数量 | 结果 |
| --- | ---: | --- |
| UuidV7Test | 1 | 通过 |
| CredentialCipherTest | 2 | 通过 |
| GoodsMediaIntegrationTest | 3 | 通过 |
| HierarchyDistributionIntegrationTest | 3 | 通过 |
| **HotSearchIntegrationTest（新增）** | **3** | **通过** |
| OfficialProductParserTest | 11 | 通过 |
| NetworkTransferServiceTest | 1 | 通过 |
| OfficialHotProductLinkIntegrationTest | 3 | 通过 |
| ProductMediaIntegrationTest | 3 | 通过 |
| PublishFlowIntegrationTest | 3 | 通过 |
| SecurityIntegrationTest | 5 | 通过 |
| ShopDistributionIntegrationTest | 1 | 通过 |
| WeChatAccountCatalogIntegrationTest | 1 | 通过 |
| WeChatCredentialIntegrationTest | 5 | 通过 |
| WeChatProductSyncIntegrationTest | 8 | 通过 |
| **合计** | **53** | **全部通过** |

最终日志：`logs/verification/backend-v011-package.log`。Surefire XML 复算为 15 个测试类、53 tests、0 failures、0 errors、0 skipped。上一版 v0.10.1 为 50 例，本版新增 3 例，旧回归仍全部通过。`auth-agent` 本轮未改动、未重跑。

### 2.2 HotSearchIntegrationTest 覆盖内容

测试启动本地静态 HTTP 服务器作为快手、拼多多和媒体文件契约桩；通过测试属性将两个客户端指向桩地址并使用临时 Goods 目录。桩对请求签名和请求体做真实断言，不使用真实商户账号。

1. **快手分页、签名、字段映射、批量落 Goods 与缓存复用**
   - 校验 GET 查询参数、13 位毫秒时间戳、公共参数与业务参数拼出的规范签名字符串及 MD5；业务参数 `param` 按 key 排序且与实际发送 JSON 完全一致；测试用 `planType=2` 验证可配置，`pageSize=2`。
   - 首请求不带 `pageIndex`；第二请求带第一页返回的游标，结果去重后保留新项。
   - 校验 `goodsPrice/zkGoodsPrice/promotionRate/promotionAmount/salesTip` 等字段映射为元、百分比字符串和展示文本；所有外部 ID 保留字符串。
   - 同一会话选两件：分别下载到独立 Goods 目录，验证 `MAIN`、`DETAIL`、`VIDEO` 角色、字节与本地静态 URL；再次 collect 复用缓存，不重复下载。
2. **拼多多的签名、翻页与素材带入**
   - 校验 POST 表单、必填客户端参数、Unix 秒时间戳、ASCII 排序与 `client_secret + k+v… + client_secret` 的**大写 MD5**、请求体不含 `client_secret`。
   - 两页分别携带首页的 `list_id`；验证 64 位商品 ID 以字符串返回，图集/视频数组、价格/佣金/销量字段映射和批量下载。
3. **错误与会话边界**
   - 非法搜索平台、空白关键词、页大小越界被拒；缺少会话、关键词或平台不匹配、错误页码游标被拒。
   - 不存在的商品 ID 被拒绝，且不会触发任何媒体下载；跨平台 collect 被拒绝。
   - 已过期/不存在会话返回 410 语义并提示重新搜索；未认证请求被安全链拒绝。

> 签名与响应结构依据公开 SDK / 开放平台字段资料编写，再用自写桩锁定。**桩能证明本实现的契约处理，不等于真实平台已经接受该签名或返回该结构**。特别是快手 `HMAC_SHA256` 分支本版实现但自动化只覆盖默认 MD5；拼多多真实接口权限及 `access_token` 要求未实测。

## 3. 前端构建

命令：在 `frontend` 目录运行 `pnpm.cmd run build`。最终日志 `logs/verification/frontend-v011-build.log`：

- exit 0，1749（上一版）→ **1752 modules transformed**，built in **6.80 s**。
- 产物包括 `ProductsView-DrMPNSf0.js`（135.67 kB / gzip 41.34 kB）、`ProductsView-8upoD1Oi.css`（39.46 kB）、`ApiListView-CIwcoXZz.js`（41.58 kB）及主入口 bundle。
- 仅有主 bundle 体积偏大的既有构建提示，无 TypeScript/Vue 编译错误。
- 构建后接口清单、采集面板、批量进度 banner 与版本号均已进入 dist；最终运行页面实测标题、登录、版本和接口可用（§5）。

## 4. 浏览器 E2E

### 4.1 隔离环境

- Edge 无头浏览器（原生 CDP，无真实用户 profile）访问隔离 Vite `127.0.0.1:15174` → 隔离后端 `127.0.0.1:18081` → 独立测试库 `product_warehouse_e2e`。
- 快手契约桩监听 `19445`，拼多多契约桩监听 `19446`，现有微信契约桩监听 `19446` 的独立进程用于复核既有微信保存链路；**没有向真实快手、拼多多或微信发送请求**。测试用密钥均为临时假值，位于 `logs/verification/e2e-v011`。
- 独立 Goods 目录在隔离目录下，默认业务 Goods 不受污染；测试后已删除隔离库，并停止 18081 / 15174 / 19445 / 19446 进程。自动化和 E2E 源码可复跑，临时凭据无效。
- 夹具：快手共 3 件，首屏 2 件 + 加载更多 1 件；拼多多 2 件。每条带本地生成图片素材，部分含本地测试视频。E2E 在两平台各选两件并实际保存 4 件商品（快手 2、拼多多 2）到隔离环境，随后由脚本清理测试商品。
- E2E 开始 2026-12-23T12:55:14.225Z，结束 12:55:34.341Z；`ui-e2e-result.json` 记录 **24/24 ok，browserErrors=[]**。

### 4.2 通过的路径

1. **保留旧入口**：采集弹窗仍有「官方链接采集」；选中「关键词查找」默认快手，空关键词按钮禁用。
2. **快手关键词与分页**：直接输入「卫衣」查询，真实触发签名 GET；显示标题、缩略图、参考价/原价、约 15% 佣金率、店铺、销量、类目、商品 ID 与平台来源链接；首屏显示平台约 3 件、已加载 2 件，点「加载更多」后去重为 3 件；跨页勾选 2 件时保留先前选择，批量按钮数量正确。
3. **快手批量带入与保存**：批量采集后调用 collect，所选素材保存到各自 `Goods/E2E快手…_hash/` 独立目录；前端打开新建表单，顶部显示「批量采集 1/2」与标题；通用主图、图库、微信头图/详情图均带入 Goods 本地相对路径，表单未自动落库。补全表单并创建第一件后真实保存成功（`sourcePlatform=KUAISHOU`、来源商品 ID、参考价、三张 Goods 头图），toast 提示自动载入 2/2。第二件显示新标题与进度「已创建 1 件」；「退出批次」后第二件未保存，已创建第一件保留并提示未保存数量。
4. **拼多多同逻辑**：切到拼多多、搜索同关键词，验证卡片字段、64 位商品 ID 字符串、图集与视频、销量字符串；全选 2 件→批量采集→表单带入 Goods 本地图/视频→创建第一件后自动第二件；两件都可保存为普通商品，**`sourcePlatform=null`、来源商品 ID 保留**，图/视字段正确；退出提示保留 1 件。拼多多不扩展现有发布平台枚举、不冒充可发布到拼多多。
5. **编辑保护**：打开已有商品编辑，再点采集链接素材进入弹窗；关键词面板只显示提示「当前正在编辑已有商品」，仅适用于新建，不提供可覆盖编辑中商品的搜索/批量操作。原「官方链接采集」仍可用于编辑时仅更新宣传素材。
6. **真实链路断言**：
   - 浏览器操作确实触发快手两次分页 GET（首查后按返回游标加载第二页），以及拼多多签名 POST；拼多多请求表单体不含 `client_secret`。
   - 所选商品分别保存到快手/拼多多 Goods 独立目录。
   - 新增/带入的测试商品在隔离环境经过既有微信商品资料校验并完成两次本地微信 `add` 同步；**包含从拼多多带入的素材视频**，证明 PDD 仅来源平台为空不妨碍现有微信渠道可选发布。
   - 全流程浏览器控制台无运行时错误。

> 这是对 v0.11.0 功能源码构建的隔离端到端验证。E2E 不依赖真实快手/拼多多凭据；微信同步也只到自写本地契约桩，不重新宣称真实微信线上验收。

### 4.3 截图与目视检查

九张新截图位于 `docs/screenshots/`：

| 截图 | 内容 |
| --- | --- |
| [v0.11-ks-search.png](./screenshots/v0.11-ks-search.png) | 快手关键词结果、价格/原价/佣金/店铺/销量、首屏 2 件与已选 0/30 |
| [v0.11-ks-paginated.png](./screenshots/v0.11-ks-paginated.png) | 加载更多后的 3 件与跨页保留选择 |
| [v0.11-ks-batch-form.png](./screenshots/v0.11-ks-batch-form.png) | 批量采集 1/2，带入快手标题与 Goods 本地主图 |
| [v0.11-ks-batch-next.png](./screenshots/v0.11-ks-batch-next.png) | 第一件保存后自动切到第二件 |
| [v0.11-pdd-search.png](./screenshots/v0.11-pdd-search.png) | 拼多多关键词结果 |
| [v0.11-pdd-selected.png](./screenshots/v0.11-pdd-selected.png) | 拼多多两件全选、价格佣金、64 位字符串 ID |
| [v0.11-pdd-batch-form.png](./screenshots/v0.11-pdd-batch-form.png) | 拼多多素材带入新建表单（图片/视频） |
| [v0.11-pdd-batch-next.png](./screenshots/v0.11-pdd-batch-next.png) | 拼多多第二件自动接续 |
| [v0.11-edit-guard.png](./screenshots/v0.11-edit-guard.png) | 编辑态关键词查找被限制为仅新建 |

已目视抽查快手搜索、快手批量表单、拼多多全选结果、编辑态保护四张：布局可读、无遮挡关键按钮；拼多多结果和编辑保护截图顶部保留上一步短暂 toast，属于操作过程中提示，不影响界面或功能结论。

## 5. 最终构建、启动与运行时 smoke

- 后端 `mvn -B package` 全量测试并产出 `product-warehouse-backend-0.11.0.jar`，53 tests 通过，日志见 §1。
- 前端 `pnpm.cmd run build` 最终产出 dist，见 §3。
- 配置版本与可见版本统一为 **0.11.0**：`backend/pom.xml`、`application.yml` 的 `info.app.version`、`Dockerfile` 的 jar 名、`frontend/package.json`、主布局与登录/初始化页的版本文字。
- 在 `D:\Management Syetem` 执行 `.\一键启动.exe -NoBrowser -NoPause`：
  - 2026-12-23 21:06:43 项目识别 v0.11.0，Docker 基础服务 Healthy；21:06:46 启动后端 PID **15216**，21:06:56 就绪；21:06:57 启动前端 PID **28324**，21:06:58 启动成功，用时 **13 秒**，`launcher_exit=0`。
  - 21:07:27 再次执行复用检测：后端复用已运行 v0.11.0，前端复用，exit 0；日志 `logs/verification/launcher-v011-reuse.log`。
  - 最终端口 8080 / 5173 运行进程为上述 PID；`logs/one-click` 为正式启动日志。
- 运行时证据 `logs/verification/runtime-v011-smoke.json`（由同目录 `runtime-v011-smoke.mjs` 生成）：
  - 健康检查 `health=UP`、`app.version=0.11.0`、`app.name=Product Warehouse`；
  - 前端 HTTP 200、标题「产品仓库」、构建 bundle 含可见版本 v0.11.0；
  - 管理员登录 `code=0` 且取得令牌（报告与 JSON 均不保存令牌/密码）；
  - `/api/hot-products/portals` 返回 3 个官方入口；`/api/wechat/shops`、`/api/products` 可正常访问；
  - 对已认证 `/api/hot-products/search` 故意发送空关键词，被参数校验拒绝（HTTP 400、非成功业务码），证明新路由和鉴权装配可用，**没有触发任何平台网络请求**。真实关键词行为见隔离 E2E，不在默认环境用假凭据或真凭据试传。

## 6. 验证中处理的问题

| 问题 | 处理与结论 |
| --- | --- |
| 新接口初稿搜索会话、签名单测初次无法加载 Spring 上下文 | 日志显示测试库 `127.0.0.1:15432` 拒绝连接；确认环境 Docker 需在 WSL 中保持运行，启动已有测试数据库容器后重跑通过。不是业务代码放行失败。 |
| 公开平台字段与实际项目模型不一致 | 不把拼多多塞进既有 `PlatformType`（会误开店铺/发布语义）；新增独立 `HotSearchPlatform`。原 `HotLinkProduct.platform` 放宽为 String 并在最终构建前全局适配/回归。拼多多候选填入时来源平台为 null，快手用既有 KUAISHOU。 |
| 快手佣金样例超过百分数范围 | 契约夹具的佣金千分比改为合理范围重新验证；生产映射对超范围值保持空而不是显示误导数字。最终 E2E 显示 15% 等预期值。 |
| 搜索接口可能被当作任意媒体代理 | 不接收前端传入媒体 URL 下载；只能 collect 当前内存搜索会话中、与平台和关键词上下文一致的已返回 ID，且先整批校验、后下载。地图样式素材下载沿用既有 Goods 安全限制。 |
| 批量带入误把多件塞进一个表单或自动发布 | 批量只排队到新建表单；每件仍由用户核对/补齐规则后逐件保存，保存成功才切下一件；跳过/退出保留已保存件并提示未保存数量，不静默丢失。编辑态不提供批量覆盖。 |
| PDD 64 位 ID、金额/佣金类型 | 后端映射后以字符串返回 ID；分转元用 BigDecimal；E2E 用大于 JS 安全整数的 9876543210123/…124 验证无精度损失。 |
| 页面缓存/开发态干扰 | 端到端只使用隔离库、隔离 Goods 和临时假凭据；最终正式服务重新通过启动器冷启动并读取正式 bundle 版本，不把隔离环境当生产数据。 |

## 7. 限制、未验证项与使用边界

1. **真实平台未验收**。本轮只验证了请求构造、签名自检、字段映射、错误处理和界面闭环；没有连接真实快手/拼多多。开放平台可能要求应用审核、相应分销/推广权限、有效 OAuth `access_token`、推广位 PID 或不同的新网关版本。真实返回字段/权限拒绝/限流/验证码均需部署者用合法凭据确认。请以平台后台与开放平台文档为准；若平台报错，系统会显示其错误信息（不含签名和密钥），不将其伪装成空结果或演示商品。
2. **不回退抓取登录页**。关键词数据源是官方开放平台适配器，不通过抓取快手商城主页、拼多多未登录搜索页、逆向客户端接口或第三方聚合接口来“保证可用”。凭据缺失时明确 400 提示配置；服务端变量名见 README / API_LIST §12.3.3。
3. **素材范围取决于平台返回**。快手列表接口通常只返回主图，列表中没有的详情图/视频不会凭空补全；拼多多如返回图集或视频则一并映射。选后批量采集把平台返回的媒体保存到 Goods 独立目录并在结果中附带下载警告；单媒体失败不一定阻止整件带入，用户仍可在表单补充。没有可采集本地资产的商品会保留平台图片地址供后续补充，不能保证每件均有完整详情图或视频。
4. **价格、佣金、销量是搜索时快照**。券后、拼单、佣金估算可能变化，不构成交易承诺；本版不提供排序/价格区间等高级筛选项，仅支持关键词与分页加载/更多页选择。每会话最多保留 200 条结果、最多勾选 30 件，分页/会话过期后需重新搜索。
5. **搜索会话只在内存**。单进程有效、默认 TTL 30 分钟，重启即失效；默认最多 50 个会话，超出时逐出最久未访问者。面向单机/小型团队使用，不宣称多实例共享、长时间任务队列或分布式一致性。
6. **批量仅用于新建，不自动保存/发布**。拼多多没有新增发布能力或店铺类型，`sourcePlatform=null`；要发到已有平台仍由用户在通用商品表单中完善资料（包括微信账号规则、SKU、价格、库存等）。快手/拼多多搜索结果本身不创建草稿、不占库存、不绕过表单校验。
7. **既有平台行为不变**。微信商品保存仍需其动态规则/类目/素材校验；本版 E2E 对两件带入商品做了本地微信 add 回归，但不代表真实商家类目、运费险、审核或视频转码通过。微信 v0.10.1 的 45002 热修仍以待真实重传确认；`auth-agent` 本轮未重跑。
8. **默认环境未填真实密钥时**关键词查找会提示配置，这是预期安全行为，不是功能退化。不要把商户密钥写入前端、截图、日志或报告；真实凭据只由部署者通过服务端环境变量注入。

## 8. 证据产物

- 后端最终日志：`logs/verification/backend-v011-package.log`；Surefire：`backend/target/surefire-reports/`；测试：`backend/src/test/java/com/productwarehouse/HotSearchIntegrationTest.java`。
- 前端最终构建日志：`logs/verification/frontend-v011-build.log`。
- E2E 结果：`logs/verification/e2e-v011/ui-e2e-result.json`；运行输出：`logs/verification/ui-v011-search.log`；契约桩/脚本在 `logs/verification/e2e-v011/`（仅本地测试资产与假凭据）。
- 最终截图：`docs/screenshots/v0.11-*.png`（9 张）。
- 启动/运行时：`logs/verification/runtime-v011-smoke.json`、`runtime-v011-smoke.mjs`、`launcher-v011-reuse.log`；正式 PID/日志在 `logs/one-click/`（以后续运行状态为准）。
- 最终构件：`backend/target/product-warehouse-backend-0.11.0.jar`、`frontend/dist/`。
- 架构与接口范围：[ARCHITECTURE.md](./ARCHITECTURE.md) §18、[API_LIST.md](./API_LIST.md) §12.3.3、[HOT_RANKING.md](./HOT_RANKING.md) §9、[README.md](../README.md)。
