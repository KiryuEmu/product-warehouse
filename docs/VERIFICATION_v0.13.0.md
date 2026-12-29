# v0.13.0 验证记录：可靠异步同步、保存问题定位与真实接口边界

- 记录日期：2026-12-24（Asia/Shanghai）。适用版本：**v0.13.0**。
- 上一版记录归档为 [VERIFICATION_v0.12.0.md](VERIFICATION_v0.12.0.md)。
- 本轮用户要求：落实上一轮已识别的后续优化，接入真实商户凭据的调用通路（未实现部分保留接口），新建商品无法保存时自动定位到当前问题处。
- **结论先行**：代码、58 个后端测试、前端构建、隔离浏览器验收与默认入口启动检查均通过。**本轮没有用真实微信、快手或拼多多商户凭据完成线上联调**，不以契约桩或历史失败日志冒充线上成功。收尾只读检查发现默认库已有一个 `configured=true` 的微信店铺；本轮只读了状态，没有用其凭据执行商品同步/写入。快手与拼多多真实凭据未配置。真实 HTTP 客户端、凭据配置/诊断与安全状态查询已接通，缺凭据时明确报错，不使用假数据。

## 1. 已交付

### 1.1 商品保存与微信同步解耦：持久化 outbox

- 新增 Flyway **V8** 的 `wechat_sync_job`：保存商品本地事务同时写入一条 `PENDING` 任务，保存接口不再等待外部图片/视频上传、商品新增/更新等长调用；后台 worker 取到期任务、租约执行、失败退避重试。
- 默认 `APP_WECHAT_SYNC_MODE=ASYNC`、`APP_PUBLISH_WORKER_ENABLED=true` 等配置控制 worker；保留 `SYNC` 兼容模式。重试、租约和最大尝试次数可配置，默认最多 5 次、租约 900 秒、轮询 1000 ms；没有把数据库事务扩大到外部 HTTP 调用中。
- **本地保存与微信同步结果分离**：本地商品保存成功意味着数据已可靠落库，不等于微信已成功。商品在另一事务完成远端同步；失败不会自动删除本地商品或回滚用户填写内容，而是保存可读失败原因供修正后重试/重新保存。
- 新增需登录的只读状态 `GET /api/products/{id}/wechat-sync`（`product:read`，数据范围同商品访权），展示 `mode`、归一化 `state`（`NONE/PENDING/RUNNING/SYNCED/FAILED`）、最近任务 `latestJob` 与各店最近同步结果 `shops`。白名单 DTO 不返回 access_token、AppSecret、签名、图片字节或完整请求载荷。
- 新增 `POST /api/products/{id}/wechat-sync/retry`（`product:write`，可写归属）：对失败商品可重新排队，**复用同一任务**，不会并发创建重复任务；活动任务或已成功任务不重复执行。
- 验证：`WechatSyncOutboxIntegrationTest` 1 例覆盖异步保存立即可见、自动重试、成功/失败进度与凭据不泄漏；`WeChatProductSyncIntegrationTest` 8 例继续覆盖真实适配器路径的契约与生命周期。对持久化失败及重启恢复的验证以本地自动化/契约桩为限，不是生产容量承诺。

### 1.2 新建商品无法保存：自动定位到首个问题

- 新建/编辑表单提交前统一汇总本地校验问题，滚动并聚焦到第一个不合法控件，SKU 错误定位到具体第几个 SKU 的对应输入框；动态微信类目规则缺失也定位到对应控件。
- 用户修正当前项后，错误高亮/按钮禁用态由响应式校验实时前移或清除；表单底部汇总所有待修复项，输入区就近保留错误文案，不能保存时不再只给一个无位置提示的 toast。
- 覆盖通用必填、价格/库存/SKU 编码、微信动态属性/销售属性/售后等；无错误才进入保存。浏览器专项检查验证了空表单、下方 SKU 错误滚动聚焦、修正后高亮移动到下一缺失项、规则必填定位。
- 范围边界：这是**可确定的本地表单校验定位**。后端异步同步失败通过内联同步面板展示，不自动改写/滚动用户字段；不能把任意服务端业务错误都可靠映射到表单控件。

### 1.3 保存后的内联同步反馈与人工重试

- 保存成功后商品列表内显示同步进度面板：排队/同步中自动轮询，成功后显示已完成和最近动作/时间；失败时显示尝试次数、可读原因、时间、动作并提供「重试同步」。展开表格「查看状态」可再次读取最新结果，不依赖一次性 toast。
- 失败面板明确提示本地商品已保存、微信同步未成功；重试复用同一 outbox 任务，并由后台 worker 推进。轮询在页面隐藏/组件卸载时停止，避免无意义请求与内存泄漏。
- 浏览器专项验收实际驱动了成功、失败、重试成功三条路径；失败原因使用隔离测试桩故障注入，不是对真实微信失败原因的陈述。

### 1.4 真实凭据接入与未配置提示

- 快手 `KuaishouProductSearchClient` 与拼多多 `PinduoduoProductSearchClient` 保持真实官方开放平台 API 客户端、签名、翻页和字段映射；新增 `GET /api/hot-products/search/providers`（`product:write`），返回平台、展示名、提供方、`configured`、`accessTokenRequired`、`missingConfiguration` 环境变量名与安全基础 URL；只返回状态/变量名，不返回任何 secret 值、密钥或签名。
- 微信继续使用服务端已有加密凭据与实际官方商品同步/图片/视频接口路径；本轮将其调用从保存线程移至 outbox worker，并未替换为模拟发送。
- 未配置时的错误指向对应服务端配置项，不联网试错、不扫描第三方网页、不返回伪造成功；前端搜索面板可展示真实来源配置状态。
- **真实联调结果：未执行。** 收尾只读 `GET /api/wechat/shops` 显示默认库店铺 id=2「齐步供应链」`configured=true, active=true, status=ACTIVE`；这只表示服务端配置齐全，不等于本轮做过真实同步。`GET /api/hot-products/search/providers` 返回快手与拼多多均为 `configured=false`。因此本轮没有真实线上搜索、商品发布、媒体同步、视频转码或审核结果证据；真实联调需在授权环境用测试店铺与合法凭据另行验收。本记录不声称“真实联调已完成”。

### 1.5 本轮优化

- 外部微信同步从请求线程移入可靠后台任务（见 1.1），改善保存响应等待；没有以无持久化的 `@Async` void 冒充可靠队列。
- Goods 下载新增有界并发与同目标去重/主机限流：`APP_GOODS_MAX_CONCURRENT_DOWNLOADS=4`、`APP_GOODS_MAX_CONCURRENT_PER_HOST=2`（可按环境压低）；同一路径并发请求合并，避免多个选择重复下载同一素材，限流不绕过原有 SSRF、IP、大小与魔数检查。`GoodsMediaDownloadConcurrencyTest` 4 例验证并发上限、去重与失败释放许可。
- 前端同步状态、保存问题汇总/焦点、轮询清理在 UI 层独立实现；v0.12 的 gzip、SKU 批量加载、目录投影、网络轻刷新节流、single-flight 收件箱、批量列表刷新合并与搜索 HTTP 公共边界继续保留。
- 尚未实施：Element Plus 按需引入/入口拆包（最终入口 JS 仍 >1MB 并触发 Vite chunk 警告）、WeChatApiInvoker/Parser 等大文件结构重构、NetworkTransfer 大事务拆分、多节点 outbox 调度/压测。它们不是本轮已完成项；详见 [PERFORMANCE_AUDIT.md](PERFORMANCE_AUDIT.md)。

## 2. 自动化验证

### 2.1 后端最终构建

- 最终 `mvn -B package`：**Tests run: 58, Failures: 0, Errors: 0, Skipped: 0**，**17 个测试类**，BUILD SUCCESS，最终包测试耗时 37.475 s，日志 `logs/verification/backend-v013-final-package.log`。
- 最终产物 `backend/target/product-warehouse-backend-0.13.0.jar`：**69,215,019 字节**，修改时间 2026-12-24 10:37:51（Asia/Shanghai）。源码版本统一 0.13.0：Maven、package.json、application.yml、Dockerfile、登录/初始化/布局展示。此前同轮临时构建日志不替代最终日志。
- 最终 Surefire 分布（合计 58）：UUID 1、凭证加密 2、凭证接口 5、Goods 3、Goods 并发 4、层级下发 3、官方链接 3、解析器 11、媒体上传 3、网络传输 1、发布流程 3、安全 5、店铺下发 1、微信账号资料 1、微信商品同步 8、微信 outbox 1、搜索契约 3。
- 新增测试共 5：`GoodsMediaDownloadConcurrencyTest` 4 + `WechatSyncOutboxIntegrationTest` 1；搜索渠道配置状态断言补充到已有搜索契约测试。完整套件需测试 PostgreSQL；本轮通过 WSL UbuntuDev 内 Docker 的测试库运行。认证助手未改、2 tests 本轮未重跑。

### 2.2 前端最终构建

- 最终 `pnpm.cmd run build`：exit 0，**1756 modules，5.94 s**；仅在接口一览补入 3 个新端点后重编。日志 `logs/verification/frontend-v013-final-build.log`。
- 主要产物：`ProductsView-B9M3-qHV.js` 161.42 kB（gzip 49.64）、`ApiListView-NYxwjGHw.js` 44.04 kB（gzip 16.72）、入口 `index-lJ-AfkRZ.js` 1,132.02 kB（gzip 376.25）。仍有 chunk >500kB 提示；未做 Element Plus 按需拆包，不把 gzip 数字当 FCP/LCP 基准。

## 3. 浏览器与运行验收

### 3.1 隔离 Edge E2E

- 隔离栈：Vite `15175` → 隔离后端 `18081` → 本地搜索契约桩 `19445` / 本地微信契约桩 `19444`；独立数据库 `product_warehouse_e2e_v13`（测试结束后删除）、隔离媒体与 `Goods` 目录、测试专用伪造凭据。没有访问真实商户账号，默认业务数据库不被测试写入。
- 既有 v0.13 搜索采集回归使用 `logs/verification/e2e-v013/` 下脚本，日志 `logs/verification/ui-v013-search.log`；新增专项脚本 `logs/verification/e2e-v013/ui-e2e-features.mjs`，结果 `ui-e2e-features-result.json`：**12/12 checks 通过，browserErrors=0**。截图 `docs/screenshots/v0.13-sync-{synced,failed,retried}.png`、`v0.13-validation-locate.png`、`v0.13-wechat-rule-focus.png` 已目视核实。
- 专项检查逐项通过：①空表单提交被首项校验拦截并聚焦仓库名称；②下方 SKU 错误自动滚动并聚焦对应输入框；③修正 SKU 编码后高亮实时移到下一缺失项；④SKU 价格/库存写入模型；⑤微信必填规则未填自动定位动态控件；⑥保存后自动显示同步面板并轮询到成功；⑦成功响应/面板不含令牌密钥；⑧同步失败展示次数与可读原因、出现重试；⑨失败状态不泄漏凭据；⑩点击重试复用同一任务并重新排队同步成功；⑪列表「查看状态」可重新读取最新结果；⑫浏览器控制台无运行时错误。
- 测试后清理创建的 E2E 商品、隔离库与隔离进程；截图/日志保留作证据。测试环境曾以独立堆参数运行隔离进程，不视为生产容量验证。

### 3.2 默认一键启动与只读 smoke

- 最终 `一键启动.exe -NoBrowser -NoPause`：2026-12-24 10:51:17–10:51:30 启动 v0.13.0 成功，约 11 秒；见 `logs/one-click/launcher.log` 与 `logs/verification/launcher-v013-smoke.log`。默认后端 java PID **13892**（8080），默认前端 node PID **18460**（5173），交付时运行中。
- `logs/verification/runtime-v013-smoke.json`：**9/9** 通过：健康 UP；info 版本 0.13.0；前端入口 200；管理员登录；三平台商城入口保留；搜索渠道状态可诊断且不伪造已配置（默认库真实返回 `KUAISHOU:false,PINDUODUO:false`）；状态字段无凭据值；商品分页可读；某商品状态接口 `mode=ASYNC,state=NONE` 且不含令牌。该 smoke 只读，未新建默认库商品，未调用外部平台。
- 默认入口仍是 Vite 开发服务器（方便运行时排障），因此不能把上面 dist 大小当默认入口生产性能。

## 4. 已知边界与后续操作

1. **真实账号未验收**：本次完成真实通路/配置接线、未配置诊断与只读运行检查。默认库虽有已配置微信店铺，但本轮未用其凭据执行真实商品同步联调；快手、拼多多也未配置真实凭据。三平台的线上成功调用、错误码差异、限流、商家授权范围、媒体上传/转码/审核时效仍待实际验证。真实凭据只写服务端 `.env`，不要发到前端、日志、聊天或提交版本库。
2. **异步语义**：商品已保存但同步失败时保留本地数据，在同步面板修复后重试或重新保存；重试不复制本地商品。worker 是单进程内数据库租约轮询，适用于当前单实例；多实例高可用/生产容量仍需压测与调度设计。已有需要立即校验凭据的凭据检测按钮仍走真实同步检测。
3. **V8 迁移**：只新增 `wechat_sync_job` 及外键/索引，不动既有商品字段；Flyway 启动迁移已验证。容器镜像未在本轮重建，Docker 部署前按新版本重新构建并设置好配置。
4. **表单定位**：本地可确定校验字段能自动滚动聚焦；后端业务/上游错误通过消息与内联同步状态显示，不保证字段级映射。
5. **性能**：未做 P95/并发压测；gzip 数据来自单样本。入口 bundle 大、Element Plus 全量导入、大服务拆分等仍是后续路线，不能宣称容量提升。

## 5. 证据与相关文档

- 验证/运行：`logs/verification/backend-v013-final-package.log`、`frontend-v013-final-build.log`、`runtime-v013-smoke.json`、`e2e-v013/ui-e2e-features-result.json`、`ui-v013-features.log`。
- 文档：[README](../README.md)（使用/配置/版本）、[ARCHITECTURE §20](ARCHITECTURE.md)（异步、校验、接口边界）、[PERFORMANCE_AUDIT](PERFORMANCE_AUDIT.md)（已做/未做与后续顺序）、[API_LIST](API_LIST.md)（新增三端点）、[HOT_RANKING](HOT_RANKING.md)（真实搜索渠道状态与边界）。
- 归档：`docs/VERIFICATION_v0.12.0.md` 等旧版记录保留历史数据，不代表 v0.13.0 运行状态。
