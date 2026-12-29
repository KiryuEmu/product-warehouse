# v0.16.0 验证记录 — 拼多多链接读取、Goods 素材与上架阶段资料

> 日期：2026-12-24。当前版本 **v0.16.0**；v0.15.0 原件归档为 [VERIFICATION_v0.15.0.md](./VERIFICATION_v0.15.0.md)。本记录区分自动化测试、本地契约桩浏览器验收与真实线上边界，不把本地桩写成真实平台联调。

## 1. 本次交付

### 1.1 拼多多复制链接读取

- 在采集弹窗的「官方链接采集」中登记第四个选品来源 **拼多多移动商城**，入口为用户指定的 `https://mobile.yangkeduo.com/portal.html?page_id=10002_1798110694639_mhv3fwa564&is_back=1&bsch_is_search_mall=&bsch_show_active_page=`。它只用于选品/素材，不并入可发布 `PlatformType`。
- 保留抖音、微信、快手三个原入口及单链接解析。`POST /api/hot-products/resolve-link` 遇到拼多多移动商品链接（含复制分享文本中的链接）时，由服务端 `PinduoduoProductSearchClient.resolveProductLink` 读取公开移动详情页 SSR。需要服务端有效网页会话 `APP_PINDUODUO_H5_COOKIE`；普通短链先解析到实际拼多多主机，主机不属于允许域或回到其他站时拒绝。
- 读取标题、价格/原价、店铺、品牌、分类、描述、属性等页面公开字段，原样保留平台图片/视频 URL。读取后按现有安全下载流程把主图、详情图、视频保存到 `Goods/<标题片段_来源短哈希>/`；如部分素材下载失败保留告警，后续应用到表单时可继续补充或替换。
- 带入新建商品表单复用既有映射：填通用与素材信息，拼多多 `sourcePlatform=null`（当前不是可发布平台），SKU 价格可预填，库存/规格/编码仍由运营核对补全；保存商品不会自动上架。编辑已有商品时读取/应用素材仍只更新当前宣传素材，不覆盖已有规格。
- 拼多多链接读取不经过任何私有接口、不伪造 `anti_content`、不破解验证码；缺会话、过期/登录页、安全验证页均给出可操作错误，且不返回 Cookie。现有拼多多关键词搜索的来源保持 v0.14 的移动网页 SSR，门户入口只作展示来源。

### 1.2 上架时再拉店铺、填平台规格与 SKU

- 商品通用仓库仍使用可空独立 `listingPlatform`（与 `sourcePlatform` 解耦）。库存阶段可不选上架平台，也不要求提前填平台专属规格。后端发布接口的未选平台 HTTP 400、只向匹配平台启用店铺发货的最终服务端约束保持不变。
- 前端「一键发布到店铺」改为阶段式上架准备：先在上架弹窗内选择目标平台（抖音/微信/快手）；选择后立即拉取所选平台且启用的店铺，显示当前平台标签、店铺主人等信息；未选平台前不发店铺请求、不能提交。切换平台时清空之前平台选中的店铺，仅显示匹配店铺。
- 上架弹窗内可补/改该平台的 `platformSpecs`（最多 5 个维度、每维最多 20 个去重选项）以及本次发布的通用 SKU 列表（最多 100 条：编码、规格名称、价格元、非负整数库存、JSON 对象规格属性）。仅编辑当前所选平台规格，其他平台规格和原有基础资料不被清空；微信商品的既有微信专属资料与校验仍保留，SKU 仍同步到现有持久字段。
- 确认创建时先在前端校验，再通过既有 `PUT /api/products/{id}` 保存上架平台、所选平台规格与 SKU，成功后才调用既有 `POST /api/tasks/publish` 创建发布任务。确认前不会改商品、不建任务；若准备保存失败则不会继续发任务。并发编辑冲突或任务接口失败会把错误呈现给用户，不自动重试覆盖。
- 未新增 HTTP 路径、权限或数据库迁移；仍 59 个端点（55 业务 + 4 系统），V1–V9。既有 `GET /api/hot-products/portals` 仍返回 3 个有发布枚举的官方站点；第 4 个拼多多选品入口由前端 `HotCollectDialog.vue` 的 `PINDUODUO_LINK_PORTAL` 合并（`CollectPlatform = PlatformType | 'PINDUODUO'`），不污染后端发布枚举。拼多多搜索状态从 `GET /api/hot-products/search/providers` 读取，其 `storefrontUrl` 为指定门户。

## 2. 后端自动化

- 最终全量 `mvn -B package`（JDK 21 / Maven 3.9.16，`D:\dev-tools\apache-maven-3.9.16\bin\mvn.cmd`）：**Tests run: 62, Failures: 0, Errors: 0, Skipped: 0，18 个测试类，BUILD SUCCESS**。日志 `logs/verification/backend-v016-package.log`。`auth-agent` 未修改、本轮未重跑（历史 2 例）。
- 新增或扩展覆盖：`HotSearchIntegrationTest` 5 例，新增拼多多复制详情链接读取字段映射与独立 Goods 下载、PDD 缺会话/安全验证页可读错误且不泄露 Cookie；既有关键词签名/会话/批量采集、未知ID零下载、静态 Goods 访问保留。`GoodsMediaDownloadConcurrencyTest` 4 例覆盖并发下载合并与缓冲边界，其余微信同步/出站/账号、媒体、权限、发布平台与网络回归全部通过。
- 最终 jar：`backend/target/product-warehouse-backend-0.16.0.jar`，**69,223,393 字节，2026-12-24 21:35:33**。版本资源 `backend/pom.xml`、`application.yml`、`Dockerfile`、`frontend/package.json` 与可见布局/登录/初始化徽标均为 0.16.0。

## 3. 前端构建与真实表单缺陷修复

- 修复后 `pnpm.cmd run build`（vue-tsc + Vite）成功，日志 `logs/verification/frontend-v016-ui-fix-build.log`：1756 modules transformed，built in 6.93 s，exit 0。随后同步前端接口一览的拼多多链接契约说明再次最终构建，日志 `logs/verification/frontend-v016-final-build.log`：**1756 modules transformed，built in 6.92 s**，exit 0；仅既有大 chunk 体积提醒。浏览器 E2E 通过的是修复后的 UI 构建；最终重编只更新了接口文档文本，未改变运行逻辑。
- 首次隔离浏览器运行点击「确认创建」后弹窗仍停留，浏览器无运行时异常。后端日志显示提交的 SKU `price`/`stock` 被 Jackson 判为整数类型反序列化失败：Element Plus `el-input` 实际给出的是字符串，而 `buildTargetListingPayload()` 原用 `Number.isFinite(row.price)` 判真，合法的数字字符串因此被拒绝，值也没有机会转为数字。
- `ProductsView.vue` 的 `buildTargetListingPayload()` 现以 `unknown` 接收每个输入并 `String(...).trim()` 后检验、`Number(...)` 归一化价格/库存再写入请求。清空/非法数值仍给字段级中文错误，不会静默转为0。重新构建后同一真实浏览器流程通过，证明修复在最终产物而非只改测试。

## 4. 隔离浏览器验收

### 4.1 环境与数据隔离

- Edge headless（1440×1400）→ Vite `127.0.0.1:15176` → 隔离后端 `127.0.0.1:18080`（最终 v0.16.0 jar、`APP_PUBLISH_WORKER_ENABLED=false`）→ 本地 HTTP 拼多多形状契约桩 `127.0.0.1:19446`。使用测试数据库 `management_system_test` 中专用 E2E 记录、隔离 `logs/verification/e2e-v016/media` 与 `Goods`、临时假 JWT/加密密钥、假拼多多会话 Cookie `pdd_e2e=ok`。未连接默认运行库写入验收资料。
- 契约桩模拟官方移动详情/搜索页结构、复制链接的公开图片/视频、启用店铺等；素材是本地生成或本地 fixture，不是从真实拼多多线上抓得的商品。最终后端全量测试与浏览器验收均已完成；验收后已停止隔离 Vite、后端和桩进程，保留证据文件。

### 4.2 通过路径

脚本 `logs/verification/e2e-v016/ui-v016-links-and-publish.mjs`，结果 `logs/verification/e2e-v016/ui-v016-result.json`，stdout `logs/verification/ui-v016-e2e.log`：**16 / 16 checks 全部通过，browserErrors=0**。

1. 采集弹窗显示四个入口，拼多多卡片带指定门户并标明当前平台；其余官方入口保留。
2. 粘贴拼多多移动商品链接及分享文案可解析，服务端确实请求详情页并带回标题、价格、店铺、品牌/分类、描述；主图1、详情图2、视频1 共四份真实字节保存到该商品独立 Goods 目录并可本地访问。
3. 结果卡显示 Goods 已保存目录/下载数量/告警区；应用后新建商品表单带入通用与微信素材和拼多多信息，`sourcePlatform=null`，未自动落库。
4. 仓库创建未选上架平台的 `E2E-v016-上架阶段资料商品` 成功，`listingPlatform=null`、通用 SKU 保留。
5. 打开发布弹窗时不发店铺请求、显示未选平台且不能创建；选择微信后只拉微信启用店，显示容量规格与通用 SKU，草稿修改不影响后端。
6. 切换快手后只拉快手启用店，填快手专属规格「颜色：暖白,磨砂黑」；把本次 SKU 改为编码 `E2E-V016-KS-SKU`、规格名 `快手专属·500ml暖白`、价格 `69.90`、库存 `27`、属性 `{颜色:暖白,容量:500ml}`。确认前 API 详情仍为库存状态。
7. 点「确认创建」后弹窗进入成功结果；API 保存 `listingPlatform=KUAISHOU`、快手规格、修改后的 SKU，并保留此前微信规格/基础资料。任务列表仅新增所选快手店铺的一条 `PUBLISH/PENDING` 任务。截图见 `docs/screenshots/v0.16-{pdd-link-portal,pdd-link-result,pdd-form,publish-target-empty,publish-target-wechat,publish-target-configured,publish-target-result}.png`。

## 5. 默认入口最终运行验收

- 用 detached `一键启动.exe -NoBrowser -NoPause` 冷启动最终 0.16.0 成功，耗时约 13 秒；日志 `logs/verification/launcher-v016-smoke.log`，后端 PID 30020（8080）、前端 PID 6096（5173），健康检查 UP。
- 只读 smoke **10 / 10**（`logs/verification/runtime-v016-smoke.mjs`、`.json`、`.log`）：前端200；`/actuator/info`=`0.16.0`；管理员登录；读商品列表，上架平台可空或合法；原三个后端官方入口仍完整；搜索提供方诊断可读且无凭据字段；拼多多诊断显示指定门户并报告缺少 `APP_PINDUODUO_H5_COOKIE`。默认运行验收未写业务数据。
- 默认拼多多真实 Cookie 未配置，因此默认界面只能显示入口/配置提示，不能直接返回真实线上链接结果；这不是浏览器验收失败，也不应把默认 smoke 描述成真实线上解析通过。

## 6. 边界与未做的内容

- **只验证了本地契约桩及脱敏真实页面形状 fixture，没有用真实拼多多登录会话验证此版本的线上详情链接读取或关键词搜索。** 真实页面字段、SSO、安全验证和下载 CDN 策略可能变化；缺/失效会话会给出具体提示，不绕过验证。用户 Chrome 已登录不等于本系统后端已持有有效 `APP_PINDUODUO_H5_COOKIE`。
- 快手开放平台仍缺三项真实凭据；微信已有真实适配路径但本次未做真实商户上架写入验收；抖音/快手发布保持原 MOCK 适配器边界。`sourcePlatform=null` 的拼多多采集商品只能在用户明确选择目标上架平台并补齐资料后按该平台规则准备。
- 未新增拼多多发布适配器或平台专属远端 API 写入；本次通用 SKU/`platformSpecs` 是现有持久资料及任务快照边界，不能保证每个真实渠道的所有类目属性/物流模板自动满足。未实机验证 MySQL（V9 已提供，仅 PostgreSQL 实测）。未新增性能相关依赖或真实线上吞吐承诺。
