# v0.13.1 验证记录：拼多多搜索来源入口更新

- 记录日期：2026-12-24（Asia/Shanghai）。适用版本：**v0.13.1**，基于 v0.13.0。旧记录归档为 [VERIFICATION_v0.13.0.md](./VERIFICATION_v0.13.0.md)。
- 本轮需求：用户要求把拼多多搜索来源替换为指定的 `https://mobile.yangkeduo.com/portal.html?page_id=10002_1798110694639_mhv3fwa564&is_back=1&bsch_is_search_mall=&bsch_show_active_page=`。
- **范围与诚实边界**：只替换来源入口 URL 和展示链接，不是改成抓取门户网页作为关键词搜索接口。真实拼多多/快手开放平台凭据仍缺失，真实线上商品搜索未完成；新增测试使用本地契约桩，浏览器入口验证使用默认运行的 v0.13.1 页面，未修改或写入生产商品数据。

## 1. 公开页面能力核查

- 用 `curl.exe` 以移动端 UA 匿名请求目标 URL：HTTP 200，约 75 KB，标题拼多多/og:title 拼多多商城，属通用页面壳；未从静态 HTML 得到关键词商品列表。
- 干净 Edge 移动设备仿真（430×932）直接打开目标 URL：展示推荐商品流、顶部默认热词“袜子”、底部首页/直播/分类/聊天/个人中心。隐藏搜索框输入“保温杯”并回车未产生关键词结果，URL 仍为 portal，刷新后仍是推荐流。证据：`logs/verification/pdd-portal-probe/portal-initial.png`、`portal-search.png`、`portal-state-mobile.json`。
- 干净 Edge 打开 `search_result.html?search_key=保温杯`：重定向到 `login.html?...refer_page_name=search_result`，页面为登录引导。**匿名公开网页不能稳定提供关键词商品结果**。
- 决策：保留官方开放平台关键词 API；用户指定 URL 作为来源入口和候选 `sourceUrl`。不抓取登录后页面、不逆向登录接口、不以推荐流冒充搜索结果。该结论只说明上述匿名访问观察，不等于对门户所有接口的断言。

## 2. 实现变更

- `OfficialMallCatalog` 新增包内常量 `PINDUODUO_STOREFRONT_HOME` 精确为目标 URL；`storefrontHome(PINDUODUO)` 返回它；快手保持 `https://www.kwaixiaodian.com/`。官方 API 客户端映射的每件关键词候选 `sourceUrl` 都用该入口（快手官网 / 拼多多指定门户）。
- `GoodsMediaService` 的独立目录身份仍由 `GoodsMediaService` 接收的内部旧详情 URL 标识计算（服务层 `goodsFolderIdentity(item)`），不因多件商品共用门户 URL 发生目录碰撞，并保留 v0.11 已保存的 `Goods/<标题片段_哈希>/` 目录兼容；内部哈希身份不下发。
- `HotSearchProviderStatus` 增加 `storefrontUrl`，`ProductKeywordSearchService.providerStatuses()` 返回两个平台的来源入口；不包含 secret/token；`/api/hot-products/search/providers` 原有字段保持。
- `HotSearchPanel.vue` 在提示行增加「打开拼多多商城入口 / 打开快手小店商城入口」链接，`target="_blank" rel="noopener noreferrer"`，未配置凭据时也能打开；候选卡片原「打开商城首页」继续使用各自 `sourceUrl`。缺凭据提示与搜索按钮行为不变。
- 版本升至 **0.13.1**：`backend/pom.xml`、`application.yml`、`backend/Dockerfile`、`frontend/package.json`、`MainLayout.vue`、`LoginView.vue`、`SetupView.vue`；同步 README、ARCHITECTURE、HOT_RANKING、API_LIST、性能审计与接口一览文案。

## 3. 自动化验证

- 后端全量最终 `mvn -B package`：**Tests run 58, Failures 0, Errors 0, Skipped 0**，17 个测试类，BUILD SUCCESS，总耗时 01:02 min，完成时间 2026-12-24 19:31:01 +08:00。日志 `logs/verification/backend-v0131-package.log`，最终产物 `backend/target/product-warehouse-backend-0.13.1.jar`，**69,215,228 字节**，修改时间 2026-12-24 19:31:01。
- `HotSearchIntegrationTest` 3 例通过；新增/更新断言：拼多多候选项及采集后保存的 `sourceUrl` 精确等于目标 URL；`GET /api/hot-products/search/providers` 的 PDD `storefrontUrl` 精确等于目标 URL，快手仍为官网。签名、分页、字段映射、批量下载和错误边界回归继续通过。
- 前端最终 `pnpm.cmd run build`（同步接口一览 `storefrontUrl` 后重编）：exit 0，**1756 modules，8.69 s**；产物 `ProductsView-Dr-pJhRA.js` 161.63 kB / gzip 49.70 kB、`index-DxNd2P4Q.js` 1,132.02 kB / gzip 376.25 kB，保留既有 chunk 体积提示。日志 `logs/verification/frontend-v0131-build.log`。
- 测试环境备注：首次并行测试/构建遇到内存压力（Maven fork 无正常退出、Vite `Zone Allocation failed - process out of memory`），不是产品断言失败。停止旧默认服务、串行执行并给测试 JVM 设置 `JAVA_TOOL_OPTIONS=-XX:+EnableDynamicAgentLoading -Djdk.attach.allowAttachSelf=true` 后全部通过并成功打包；未因此修改业务代码或降低测试断言。

## 4. 默认运行与浏览器验收

- `一键启动.exe -NoBrowser -NoPause` 启动 **v0.13.1** 成功（约17秒），后端默认 8080、前端默认 5173；最终运行 `logs/verification/launcher-v0131-smoke.log`。后端健康 `/actuator/health=UP`，`/actuator/info` 为 `0.13.1`；前端入口 HTTP 200，可登录 admin 开发账号。
- `logs/verification/runtime-v0131-smoke.mjs` / `runtime-v0131-smoke.json`：**10 / 10 通过**：健康 UP、版本 0.13.1、前端 200、管理员登录、旧三平台公开链接采集入口保留、渠道状态可诊断（本次运行时 `KUAISHOU:configured=false,PINDUODUO:configured=false`）、拼多多入口精确目标 URL、快手官网入口、渠道状态不含密钥字段、商品分页可读。该 smoke 只读，不改默认商品。
- Edge headless 实测默认 v0.13.1 UI：登录 → 商品仓库 → 官方商城采集 → 关键词查找 → 拼多多。控制台无运行时错误。面板显示「打开拼多多商城入口」，DOM 读取 `href` 精确为目标 URL，`target=_blank`、`rel=noopener noreferrer`；截图 `docs/screenshots/v0.13.1-pdd-entry-before-search.png`；证据 `logs/verification/v0.13.1-pdd-entry-evidence.json`，脚本 `logs/verification/live-pdd-search-attempt.mjs`。
- 同一实测仍提示未配置 `APP_PINDUODUO_CLIENT_ID`、`APP_PINDUODUO_CLIENT_SECRET`；点击「查找拼多多商品」提示需先配置凭据，返回卡片 0。**没有真实拼多多/快手商品搜索结果可展示，不把本地契约桩说成线上联调成功。**
- v0.13.0 的异步 outbox、失败重试、校验自动定位与隔离浏览器验收结果归档在 [VERIFICATION_v0.13.0.md](./VERIFICATION_v0.13.0.md)，本轮未改这些逻辑；58 tests 回归通过。v0.13.0 的隔离服务与测试库已不在本轮默认栈内，不将它们列为本轮运行状态。

## 5. 保留的边界与后续

- 给定 URL 可作为商家入口打开，但公开匿名访问不提供关键词结果；系统界面同时标明关键词来自官方开放平台。要真正取得拼多多/快手结果，必须配置合法开放平台应用、授权及所需权限，平台实际字段/权限/风控以平台返回为准。
- 未新增发布平台、未改 `PlatformType`、未让拼多多进入发布适配器；其仍只作为选品采集来源，带入商品保存时 `sourcePlatform=null`。
- 本轮没有数据库迁移；Flyway V1–V8 不变。最终测试、构建、启动及浏览器证据均在 `D:\Management Syetem\logs\verification\` 与 `docs/screenshots\` 下。
