# 全项目性能与模块化审计（v0.12.0 基线，v0.13.0 / v0.20.0 更新）

> **v0.13.0 实施更新（2026-12-24）**：本轮已落地§7所列的持久化微信 outbox、Goods 有界并发/去重/主机限流、保存校验自动定位与内联同步反馈、搜索渠道配置诊断。下面§1–§6保留v0.12.0的审计时点与证据；“未改微信同步/Goods并发”等是当时历史状态，不代表当前。仍未完成Element Plus按需拆包、大服务结构重构、NetworkTransfer事务压缩、多节点任务与生产负载压测；真实商户凭据线上联调未验收。当前状态见 [ARCHITECTURE §20](./ARCHITECTURE.md) 与 [VERIFICATION](./VERIFICATION.md)。
>
> **v0.20.0 实施更新（2026-12-26）**：商品列表读取已落地**摘要投影 + SKU 聚合 + 页级批量查找**。`ProductSummaryView` 只取 16 个摘要列（不再 hydrate description/images/attributes/platformSpecs/wechatInfo 大字段/大 JSON），`ProductSkuRepository.summarizeByProductIds` 用一条 GROUP BY 统计 count/min/max/sum 不加载 SKU 实体；下发可见性用 `product_distribution` 子查询代替预取全部已下发 ID；下发标记、用户/组织显示名只按当前页/响应涉及的 ID 批量查询（详情响应也按需）。隔离测试库 60 个重商品（每件 20 SKU）`GET /api/products?size=50` 三回合：实体加载 **1068→18**、集合加载 **52→2**、中位耗时 **70.0→40.5 ms**、响应仍 34,448 B；Hibernate statements 9→9、queryExecutions 6→7（聚合查询替换内存装载 SKU）。这是单机夹具实测，**不是生产 P95/吞吐/前端堆内存结论**；Element Plus 按需拆包、前端弹窗懒加载、N+1 全量治理、并发/长稳压测仍未做。本次新端点 `POST /api/products/{id}/copy-local`（下发商品复制本地草稿）只复制记录/媒体 URL 引用，不复制媒体字节/任务/同步状态。v0.21.0 未改商品列表/下载代码，本轮优化仍适用；v0.20.0 证据见 [VERIFICATION_v0.20.0.md](./VERIFICATION_v0.20.0.md) §4.2 与 [ARCHITECTURE §28](./ARCHITECTURE.md)。

- 日期：2026-12-23；适用版本：v0.12.0。
- 方法：全项目源码静态走查（后端 174 个主 Java 文件、前端 40 个 TS/Vue 源文件）、现有自动化测试与隔离浏览器回归、最终产物大小 / gzip 测量、默认入口小样本 smoke。
- 结论先行：整体是按业务域分包的模块化单体，**边界总体健康，不需要推倒重写**。真正值得继续做的是：把请求线程里的长外部 I/O 移出事务、降低 Goods 下载与网络同步的串行/重复成本、按需加载前端重型依赖、继续拆分少数超大类。v0.12.0 只落地了可回归、低行为风险的部分；本文的后半部分是仍待实施的机会，不声称已完成。
- 证据边界：除明确标注的响应字节数与构建产物大小外，本文的收益是静态推断，**没有生产负载、P95、并发吞吐或低端设备基准**。默认启动器运行 Vite 开发服务器，因此生产 `dist` 拆包大小不等于默认入口即时网络耗时。

## 1. 已落地（v0.12.0）

| 项 | 原问题 | 处理 | 实测结果 / 回归 |
| --- | --- | --- | --- |
| 搜索来源改商城主页 | 候选来源指向按 ID 推测的商品详情路径，可能无效或易变 | `OfficialMallCatalog.storefrontHome` 集中给出快手 / 拼多多主页；前端文案「打开商城首页」、新窗口打开 | 双平台契约测试 3 例；浏览器 26/26 中两平台真实 href 断言通过 |
| Goods 目录身份与来源 URL 分离 | 若直接对主页取 hash，不同商品可能共用同一 Goods 目录；旧 v0.11 目录也需兼容 | `ProductKeywordSearchService.goodsFolderIdentity` 仅给下载服务旧详情形态身份；返回给浏览器的 `sourceUrl` 仍为首页 | 同标题不同 ID 落不同目录；重复采集复用；已保存的旧 Goods 目录保持稳定 |
| 响应压缩 | JSON/列表响应明文传输 | Spring `server.compression.enabled=true`（默认），支持 `SERVER_COMPRESSION_ENABLED` | 默认运行实例 `GET /api/products?page=1&pageSize=4`：gzip 线传 **993 B**，解码 2,680 B，**减少 62.9%**；仅对小数据集实测 |
| 商品列表 SKU 批量加载 | 分页后逐个商品初始化懒加载 SKU，存在 N+1 | `Product.skus` `@BatchSize(size=50)`，避免对分页集合做内存 fetch join 的分页风险 | 目标在于将每商品一次查询降为每批一次；53 tests 保持通过，未做大规模数据 SQL 次数基准 |
| 目录显示名投影 | 为取显示名读 User / Org 全实体（User 含密码散列、角色等非展示字段） | `DirectoryService` 使用封闭投影 `UserNameView` / `OrgNameView` | 较少实体加载与字段读取；不改变展示与登录权限语义 |
| 被动网络刷新节流 | 网络目录的被动读取可重复访问认证助手、数据库写入 | `NetworkService.refreshQuietly()` 同步合并 + 默认 5 秒窗口；失败不推进成功时间；幂等主动操作不走节流 | 开关 `APP_NETWORK_REFRESH_THROTTLE_MS`（默认 5000，0 关闭）；明确登录 / 主动操作语义不变 |
| 搜索 HTTP 公共边界 | 快手、拼多多客户端重复配置 HttpClient、超时、响应上限、错误处理 | `SearchApiHttp` 统一传输与错误包装；签名、参数、分页、字段映射、缓存仍由各自类负责 | `HotSearchIntegrationTest` 签名、边界、下载与权限均通过；`-Xmx640m` 隔离后端可完成全部浏览器流程 |
| 前端收件箱角标重复轮询 | MainLayout 与 `/inbox`、`/network` 子页同时轮询，重复请求角标 | `network` store 共用 in-flight Promise；子路由自管时不重复；`document.hidden` 时跳过定时器 | 降低重复请求和后台唤醒；没有新增加载中状态，登出 / 切换用户重置缓存；不把界面延迟归零 |
| 批量创建逐件列表刷新 | 30 件批次成功场景可能触发多达 30 次列表 GET | 批次保存期间不逐件刷新，统一在退出 / 完成关闭表单后刷新；单件与编辑保持原行为 | 浏览器实测两平台各保存 2 件、自动下一件、退出保留、编辑保护正常；具体最大 30 件未跑性能测试 |

对应验证细节见 [VERIFICATION.md](VERIFICATION.md)。

## 2. 模块地图与可读性观察

### 2.1 后端

- 领域分包清晰：`identity`（用户/认证）、`organization`、`product`、`distribution`、`shop`、`publish`、`dashboard` 各自有 api/entity/repository/service；`security`、`config`、`common` 为横切；`platform` 封装外部平台；`network` 封装 PW-LAN 传输；`media` 封装上传、AI、公开页解析、搜索和 Goods。
- 优点：明确的 controller → service → repository 分层、统一 `ApiResponse` / 业务异常 / 权限注解、DTO 与实体分离，平台搜索采用策略式独立客户端，适合独立测试。复杂外部协议集中进入少数服务，本身可维护；问题是这些服务已经承担多职责。
- 主要体量热点（主源码行数，非缺陷数量）：`WeChatProductSyncService` 1166 行、`OfficialProductParser` 810、`NetworkTransferService` 795、`WeChatAccountCatalogService` 512、`ProductService` 451、`GoodsMediaService` 410、`NetworkService` 366。不要为追求行数拆成碎类；只在职责/变化原因清晰处抽边界。

### 2.2 前端

- `api/` 统一请求层、`stores/` 状态、`views/` 页面、`components/` 可复用弹窗、`utils/` 与 `data/`。所有路由页面已动态 import，路由懒加载不是待修项。
- 最大体量：`ProductsView.vue` 约 97 KB、`WechatProductFields.vue` 约 61 KB、`ShopsView.vue` 约 50 KB；复杂表单与平台规则内置，后续应优先抽纯函数映射和子面板而不是一次性重写。
- 最终构建（补充接口一览文档后重编）30 个产物约 1.90 MB（未压缩；1,903,407 B），入口 `assets/index-BkrHaoWU.js` **1,132,016 B**、gzip 376,252 B；入口 CSS 370,621 B、gzip 50,464 B；`ProductsView` JS 135,687 B、gzip 41,401 B（文件名带 hash，会随构建变化）。体积主要提示来自全量 UI 库与主入口；不应只靠 chunk 名称拆分宣称变快。

## 3. 尚未实施的机会（按建议顺序）

### P0 / 第一优先：请求线程里的外部 I/O

**A. 微信商品同步移出保存事务，采用持久化任务/outbox。**

- 证据：`WeChatProductSyncService` 在商品新建/修改/删除同步路径中直接向微信上传图片、分片上传视频、轮询转码、调用 add/update/delete；外层 `@Transactional` 会跨越这些远程调用。慢网络会放长数据库事务、占用连接和请求线程；失败抛异常回滚本地保存，用户必须整单重试。
- 建议：保存本地商品 + 持久化同步任务同一本地事务，后台 worker 有界重试；商品记录明确 `syncStatus/lastSyncError/attempt/version`，前端保存后显示「待同步 / 同步中 / 失败可重试」。先做单实例持久化 outbox，不急着上消息中间件。图片/视频上传按 shopId+内容 hash 幂等复用，远端 add 重试要防重复商品。
- 收益/成本/风险：对含媒体保存最可能从秒级等待变为本地提交后立即返回；成本高，语义从强同步一致变成最终一致，需要状态模型和可观测性。必须先保证微信失败不丢本地用户输入、重试不造成远端重复 / 错绑。
- 验证：故障注入（超时、429/5xx、token 过期、进程重启恢复）、并发 10 保存连接池占用、同一请求重试幂等；保持微信现有 8 例与 Good/目录测试。**未实施，不与机械拆类同批发布。**

**B. Goods 媒体下载去掉全局串行锁。**

- 证据：`GoodsMediaService.download` 为 `public synchronized`，单 JVM 一次仅下载一个商品；逐文件超时默认 45 秒，批量 collect 同步循环所选商品，慢一件会拖尾整批。
- 建议：按目标目录 / 来源 key 做 single-flight，不存在的 key 并行；线程池有界 + 每主机限流、总时长与单文件超时；同目录写临时文件后原子移动并避免重复下载。仍保留 SSRF / DNS / 重定向 / 端口 / 内容魔数 / 大小限制。
- 收益/成本/风险：多商品多图的采集响应有机会从各商品相加变为接近最慢商品；成本中，风险是并发写同目录、内存峰值和上游限流。浏览器已通过旧功能，但未验证 10 并发。
- 验证：同商品并发只下载一次；两商品并行完成；单图慢/失败不拖垮其余并保留 `downloadWarnings`；10 并发测时延分布与内存；自动化安全用例仍过。**未实施。**

**C. 网络请求路径的被动同步与缓存。**

- 已做：只对 `refreshQuietly` 加短窗口节流，减少重复同步。
- 下一步：为网络状态 / 目录提供 stale-while-revalidate（先返回本地一致快照，再后台差量同步），已认证网络登录仍在线校验；权限变更、邀请、吊销需显式失效，本地模式保持零影响。进一步把目录同步做差量 / last-event，减少全量投影。
- 收益/成本/风险：网络开启时改善状态与列表首包；风险是过期权限和失效延迟，必须明确可接受窗口和审计。验证断网读、恢复同步、角色/状态变化可见时间。**未实施。**

### P1 / 第二批：可读性与可测量的结构性改进

**D. 微信 token 失效重试与错误包装抽 `WeChatApiInvoker`。** `WeChatProductSyncService` 与 `WeChatAccountCatalogService` 都有 token 错误识别、强制刷新重试、`ensureSuccess` 文案拼装。抽小 invoker 统一「重试一次是否刷新 token」，保留 `WeChatAccessTokenProvider` 的同步、提前刷新和持久化；低风险、中收益。为后续拆同步大服务打基础。**未实施。**

**E. 按职责拆 `OfficialProductParser` 与 `WeChatProductSyncService`。** 前者可先拆无 IO 的 `WindowDataExtractor` / JSON-LD reader，保持字段、warning 文案、数量/长度上限；后者再分请求 DTO 映射、媒体上传、响应映射与事务编排，保留媒体缓存键与 `saveAndFlush` 的现有副作用位置。收益可读性和独立测试；中风险，靠现有 Parser 11 例、同步 8 例与契约测试保护。**未实施。**

**F. Element Plus 按需引入。** 当前 `main.ts` 全量 `app.use(ElementPlus)` 与全量 CSS，路由虽懒加载，入口仍承载全部组件。建议增加组件/自动导入插件与 ElementPlusResolver，或手工按组件/样式导入，并保留中文 locale；命令式 `ElMessage/ElMessageBox`、`v-loading`、图标与表单样式需逐项检查。预期显著减小入口 JS/CSS，但以重建实测为准；成本中低，需全页面视觉冒烟。不要只做 `manualChunks` 改名而不减字节。**未实施（本轮没有新增依赖）。**

**G. 加速产品页与大弹窗首开路径。** 将 `AiGenerateDialog`、`HotCollectDialog`、`SendProductsDialog` 等改为异步加载并仅在打开时挂载，能减少 `/products` 首次 route chunk 解析 / 下载；注意它们现有 watcher 主要监听 `modelValue`，在条件挂载后首开需要 `{ immediate: true }` 或 onMounted 初始化，否则丢首次加载。`HotSearchPanel` 也可随采集弹窗懒加载。收益首屏路由，代价是首次开弹窗一个 chunk 请求；中风险，需逐弹窗打开/关闭/快速重复/保存带入回归。**未实施。**

**H. 继续清理数据库 N+1 / 过宽查询。** 本轮仅 SKU 批量。后续审计：用户状态更新循环内查询、收件箱按包查询、目录任意全量后内存过滤、平台微信凭据全量加载后逐店匹配、店铺绑定按收件人取全量等。改为分页 + 批量 `IN` / 投影 / 必要索引；验证 SQL 条数与大小数据集内存。中收益，风险中，涉及权限过滤时需严格回归数据范围。**未实施。**

**I. 网络传输服务拆纯工具 / 映射，并缩短事务。** `NetworkTransferService` 的 canonical 哈希、金额规范化、魔数、清单映射可独立成无状态模块与快照测试；发送 / 导入的事务包住大包 HTTP、文件 base64、逐条创建并可能触发微信同步，应逐步改为短事务 + 事务外 I/O + 幂等确认。避免无界 `listOutgoing` 后内存过滤、总字节重复累加。协议字节敏感、风险中高，先补样本快照。**未实施。**

### P2 / 后续体验与工程化

- **共享收件人选择 composable**：InboxView / NetworkView 的选择、全选、重置、加载态有重复，可抽唯一清单源；不把缓存与权限变化绑死在 UI。收益可读性，中低风险。
- **共享媒体安全谓词**：路径 / 魔数 / SSRF 分散于 Goods、公开页抓取、媒体上传、网络传输；不要直接合并三套策略，它们接受类型不同。先表驱动测试，再抽公共检测器 + 调用点策略。**未实施。**
- **可观测性先于进一步微调**：对请求耗时、SQL 次数、慢上游、后台任务队列、前端 Long Task 做基线。可先使用 Actuator/Micrometer + Hibernate statistics（仅压测 / 测试 profile），不需要新增重量级 APM。
- **多实例时再考虑 Redis**：关键词搜索会话当前单实例内存（30 分钟 TTL、最多 50 会话×200 条），不阻塞当前单实例；若横向扩展需共享状态与限流，否则保持简单。不要为本机提速引入网络依赖。
- **低收益重复**：少量正则预编译、零碎工具合并可搭车做，不宜单独作为性能项目。

## 4. 建议分阶段计划

| 阶段 | 内容 | 预期 | 建议门槛 |
| --- | --- | --- | --- |
| v0.12（已完成） | 来源主页、gzip、SKU 批量、目录投影、被动网络节流、搜索 HTTP 边界、前端轮询合并与批量刷新 | 低风险减少传输 / 重复工作，可读性略升 | 53 tests、E2E 26/26、最终 smoke |
| 下一批 | WeChatApiInvoker、Parser 纯函数抽取、Element Plus 按需、重点 N+1、可观测性与基准 | 不改变业务一致性的结构性优化；前端入口字节可能明显下降 | 重建前后 raw/gzip、所有页面冒烟、SQL 统计、错误文案 / 上限回归 |
| 第二批 | Goods 有界并发、网络 stale-while-revalidate、弹窗异步加载、共享 composable | 批量采集 / 网络页 / 产品页首开更快；提升内聚 | 并发与失败注入、隐藏标签轮询 = 0、首次打开与快速重复回归 |
| 大改批次 | 微信持久化 outbox 异步同步、NetworkTransfer 缩短事务、目录增量 | 请求快速返回、连接占用显著降低，收益最大 | 状态机 / 重试幂等 / 进程重启 / 并发压测 / 数据迁移方案评审；不与小重构混批 |

## 5. 压测与验收建议

1. 先固定环境与数据：同一数据库快照、商品 100/1,000/10,000 条、SKU 每商品 1/5/20、图片与视频大小分级；记录 JVM 版本、堆、CPU、并发与是否压缩。
2. 每个候选先测再改：HTTP 客户端计时 + 应用指标，分别看 p50 / p95 / p99、错误率、吞吐、DB 活跃连接、SQL 条数、堆与非堆内存；使用 warm-up，避免以单次 smoke 代表容量。
3. 前端用生产构建（不是开发 Vite）在相同限速 / CPU throttle 下比较入口 JS/CSS compressed/uncompressed、FCP/LCP/INP、长任务与 `/products` 路由 chunk；验证所有弹窗、图标、中文 locale 和命令式 API。
4. 正确性是门槛：同步语义变化需要用户可见状态与可重试；搜索契约仍是本地桩，不代表真实开放平台响应；性能优化不得绕过平台权限、SSRF、路径校验、大小限制或事务一致性。
5. 如数值没有可重复改善，就不宣称收益；保留失败与基准原始证据。

## 6. 本轮明确没做什么

未接消息队列/Redis、未新增数据库迁移、未拆微服务、未把微信同步改成异步、未改 Goods 下载并发模型、未改 Element Plus 引入方式、未对路由弹窗做异步改造、未重写 ProductsView 或前端状态架构、未新增真实平台调用、未承诺容量。相关原因均是收益需以正确性回归和真实基准确认，而不是“不能做”。

## 7. v0.13.0 实施与未做路线

### 7.1 本轮实际完成

| 方向 | 改动 | 预期收益 | 验证与可信边界 |
| --- | --- | --- | --- |
| 微信同步占用请求线程 | V8 持久化 outbox + 租约 worker + 自动退避/人工重试同任务；保存事务只写本地商品与待执行任务 | 保存无需等待图片/视频/微信网络 I/O，快速返回；任务持久化可恢复 | 58 tests 中 outbox 1 例 + 既有微信同步 8 例；本地桩验证，无真实商家负载/吞吐测量 |
| 同步失败不可见 | 只读状态 API 与内联面板、列表查看状态、重试；失败保留本地且清楚标注不等同成功 | 用户可定位失败原因、进度与动作；避免重复提交或误以为同步失败丢本地 | Edge 12/12 专项 + 脱敏断言；失败是测试桩故障注入 |
| 保存无法定位 | 本地校验汇总、滚动/聚焦首个问题、SKU/动态规则字段级定位；修正后实时移动 | 降低查找成本、减少无效请求 | Edge 专项覆盖通用/SKU/微信规则；不保证任意后端业务错误映射 |
| Goods 重复/无界并发 | 有界许可默认总4/同主机2、同目标共享在途；配置可调；校验不降级 | 减少串行等待、重复下载和瞬时外部压力 | 新增4例并发/去重/释放许可测试；未做真实网站吞吐或时延基准 |
| 真实接口凭据诊断 | 搜索 providers 状态（只显示配置状态、缺哪些env与安全URL）；真实微信异步路径保留 | 配置缺失更可诊断，无需盲猜；前端可提示未配置 | 9/9 默认只读smoke；无真实凭据成功证据，不把状态`configured=false`当联调通过 |

### 7.2 仍未实施 / 保留为后续

1. **前端加载与体积**：Element Plus 仍全量注册，入口 JS 约 1.13 MB（gzip约376 KB），仍有 >500 kB 警告；本轮新增 apiList 后重新构建通过但未做按需/自动导入插件或路由组件异步拆包。这类改动应使用生产 dist、限速与 FCP/LCP/INP 测量，确认所有弹窗、中文 locale、图标与命令式 API 正常，不只看 bundle 减小。
2. **结构可读性**：`WeChatProductSyncService`、`OfficialProductParser`、`ProductsView` 等仍较大；宜分阶段提取纯函数/共享组件、补单测/快照，而非行为+性能+样式一次大改。本轮选择低风险可靠同步与前端定位，不声称完成全部模块拆分。
3. **网络与目录**：PW-LAN 的 NetworkTransfer 长事务、目录增量与全量哈希仍是后续；没有实际多节点网络吞吐压测。v0.12 被动刷新节流与 v0.13 outbox 属不同数据路径，不可混为网络同步优化。
4. **横向扩展**：outbox 是单进程内数据库轮询/租约模型，不等于多实例集群调度或生产规模压测；下一阶段需故障注入、重启恢复、并发领取与规模测试，再决定是否独立 worker/消息系统。
5. **真实商户能力**：快手、拼多多搜索和微信商品接口真实 HTTP 客户端与凭据入口保留并接入；缺少真实授权凭据，未验收线上。未实现权限/能力：快手官方发布真实适配仍无、拼多多只用于采集不发布、真实AI视频/消息队列/多节点缓存、GitHub/加密狗等原预留继续保留接口。

### 7.3 推荐顺序与验收

先建立可重复的负载与浏览器性能基线，再做前端按需拆包/异步弹窗；随后拆解析器与服务纯函数；最后评估大事务/多实例。每步保持后端全测、前端构建、核心浏览器回归，不把本地桩、单样本 gzip 或一次保存耗时当生产容量结论。完整自动测试/ smoke 数字见 [VERIFICATION.md](./VERIFICATION.md)，当前实现边界见 [ARCHITECTURE §20](./ARCHITECTURE.md)。
