# 验证记录（Verification）· v0.9.0

> 验证日期：**2026-12-23**（Asia/Shanghai；最终构建 16:34，前端构建与浏览器 E2E 16:43）。
> 范围：本次「微信小店商品资料与官方同步」实现，以及既有商品 / 店铺 / 发布 / 角色 / 局域网代码的回归。v0.8.0 的完整验收记录（PW-LAN 双节点、37 tests、`stable_token` HTTP 412 修复与真实网关错误 40013）已归档到 [VERIFICATION_v0.8.0.md](./VERIFICATION_v0.8.0.md)。
> **关键边界：v0.9.0 的微信同步只用本地自写 HTTP 契约桩验证过，没有真实商家凭据，也没有向真实微信小店成功写入、修改或删除任何商品。**

## 1. 结论摘要

| 项目 | 结果 | 证据 |
| --- | --- | --- |
| 后端 `clean package`（含全部测试） | **通过：42 tests，0 failures，0 errors，0 skipped；BUILD SUCCESS** | `logs/verification/backend-v09-package.log`；`backend/target/product-warehouse-backend-0.9.0.jar`，69,072,809 字节，2026-12-23 16:34:04，总耗时 43.558s |
| 前端生产构建 | **通过，exit 0，built in 6.86s**（仅 chunk 体积提示） | `logs/verification/frontend-v09-build.log`；已重新生成 `frontend/dist/` |
| 微信商品同步集成测试 | **新增 `WeChatProductSyncIntegrationTest` 5 / 5 通过** | `backend/target/surefire-reports/` 与全量日志；仅回环契约桩，非真实微信 |
| 独立认证助手 `auth-agent` | 历史记录：2 tests 通过（2026-12-22）；本轮未改、未重跑 | [VERIFICATION_v0.8.0.md](./VERIFICATION_v0.8.0.md) §2.1；不属于微信商品同步链路 |
| 浏览器 E2E（Edge headless，1440×900） | **通过：UI 新建 → 编辑 → 确认删除，本地与契约桩观察的远端动作一致；退出码 0，browser errors `[]`** | §4；`logs/verification/ui-v09-wechat.log`、`logs/verification/wechat-v09-stub.jsonl` |
| 真实微信小店 | **未验收**：无真实商家 AppID / AppSecret，也无真实店铺成功同步 | §6；官方接口契约依据官方文档，由本机 HTTP 桩模拟 |
| 其它平台 / 部署 | 抖音、快手适配器与表单未为本次需求修改，仍为 MOCK；MySQL V7 未实机；8088 容器仍是旧 v0.4.0 | §6 |

## 2. 后端自动化测试（42 个 / 12 个类）

最终全量命令从 `D:\Management Syetem` 执行 `mvn -f backend/pom.xml clean package`（本会话实际使用本机 Maven 3.9.x 与 JDK 21；先停掉占用旧 jar 的 java 进程，否则 Windows 下 `clean` 无法删除运行中的 jar）。测试 profile 使用 PostgreSQL 16 `127.0.0.1:15432/management_system_test`，不会改动默认开发库。最终摘要：

```text
Tests run: 42, Failures: 0, Errors: 0, Skipped: 0
BUILD SUCCESS
Total time: 43.558 s
Finished at: 2026-12-23T16:34:04+08:00
```

| 测试类 | 用例数 | 覆盖（本轮最终均为 0 failures / 0 errors） |
| --- | ---: | --- |
| `SecurityIntegrationTest` | 5 | 登录、JWT、权限、汇报链 / 下发只读与数据范围 |
| `HierarchyDistributionIntegrationTest` | 3 | 逐级开户、越权禁止、商品下发只读 / 跳过 / 不可编辑 |
| `PublishFlowIntegrationTest` | 3 | mock 发布 / 下架、失败退避重试、重试耗尽与 retry、配额；WECHAT 无凭据的旧测试按 MOCK 通过 |
| `ProductMediaIntegrationTest` | 3 | 上传鉴权、multipart、文件魔数、类型 / 大小、媒体读取、AI DEMO 边界 |
| `ShopDistributionIntegrationTest` | 1 | 店铺下发绑定、可见可用、跳过规则、只读 / 越权 |
| `WeChatCredentialIntegrationTest` | 5 | `stable_token` 检测、加密保存、脱敏、失败不落库、空 secret 保留；内嵌夹具强制固定长度、拒绝 chunked |
| `CredentialCipherTest` | 2 | AES-256-GCM 随机 IV 往返、篡改 / 异密钥拒绝 |
| `OfficialHotProductLinkIntegrationTest` | 3 | 官方商城入口、解析输入校验、域名 / SSRF 拒绝 |
| `OfficialProductParserTest` | 10 | 公开页数据 / JSON-LD / OG 回退、域名 / ID 提取、SSRF IP 分类 |
| `UuidV7Test` | 1 | UUIDv7 版本 / 变体位、有序性与唯一性 |
| `NetworkTransferServiceTest` | 1 | Mockito 服务级测试：归档商品在快照 / 投递前被拒，无 `sendTransfer`、无发件记录 |
| `WeChatProductSyncIntegrationTest` | 5 | **新增**，覆盖见 §2.1；通过本地 HTTP 契约桩做 MockMvc 服务集成，不是真实沙箱 |
| **合计** | **42** | **全部通过；既有 37 个用例保持通过** |

### 2.1 新增微信同步集成测试的覆盖

测试类：`backend/src/test/java/com/productwarehouse/WeChatProductSyncIntegrationTest.java`。类内启动随机本地端口的 JDK `HttpServer` 作为微信 API 契约桩，用 `@DynamicPropertySource` 将 `app.wechat.api-base-url` 与 `app.wechat.stable-token-url` 指向它；测试 profile 使用临时媒体目录。测试动态创建独立 WECHAT 店铺、上传真实 PNG 字节到本站媒体接口、调用真实商品 / 任务 HTTP 接口与 `PublishTaskProcessor`，并清理测试店铺、商品与上传文件。桩按官方公开文档的 JSON 结构返回并断言请求；**它不代表真实微信的线上行为**。

| 测试方法 | 验证内容 |
| --- | --- |
| `createEditSubmitResubmitDelistAndDeleteAllReachWeChat` | 建 3 张主图 + 1 张 SKU 图，正文复用已上传官方地址，总计 4 次图片 multipart 上传；断言上传 query（`upload_type=0&resp_type=1&height&width`）与官方映射；`add` 含 `title/short_title/head_imgs 3 张/desc_info 2 图/数字 cats_v2 与 cats/attrs/spu_code/brand_id/deliver_method/express_info/extra_service/after_sale_info/limited_info/hide_in_window/listing=0`、2 个 SKU（元→分 `9950`、`stock_num`、条码、不同规格图、属性、`out_sku_id`，无 `sku_id`）；从 `product/get` 草稿回填官方 `sku_id` 得 `OFF_SALE / ADD` 与 SKU 映射，内部缓存不回显。编辑时使 token 过期一次 → `force_refresh=true` 刷新 → 首次 `update` 返回审核中 → 撤回一次后重试成功；断言 `product_id`、`deliver_method=3`、`deliver_acct_type`、无 `express_info`、远端 `sku_id` 与原 `out_sku_id` 规则、价格 `8990` / 库存 20、图片不重传、本地 `UPDATE / OFF_SALE`。创建发布任务后 `PENDING` 时删除返回 409 且无远端 delete；执行上架：对已有真实草稿 `update` 带 `listing=1`，任务 `SUCCESS`、结果含「提交上架审核」、`UPDATE_LISTING / ON_SALE` 与 `listing=1` 更新；已上架后再次编辑自动带 `listing=1` 重提、远端标题为最新且图片不重传，读取详情不回显缓存 / 内部远端 ID；下架任务首次返回 10020049 → 撤回重试 → `DELISTING / OFF_SALE`、成功结果「已在微信小店下架商品」；删除首次返回审核中 → 撤回重试成功 → 远端删除、本地 product / listing / task 全部清理 |
| `rejectedEditAndRejectedDeleteRollBackLocalState` | 更新草稿时微信返回业务错误 10020050 → 接口 502 且消息含微信错误码 / 原因；通用名称、上架标题、`wechatInfo.title`、第一 SKU 价格 / 库存、`productNo` 保持旧值，listing 仍 `ADD / OFF_SALE`、远端标题未被改。删除时远端业务失败 → 502「微信小店删除失败」，本地商品 / listing / 远端商品保留；去掉故障后重试删除成功并清理本地 |
| `rejectedCreateRollsBackProductAndNeverStoresRemoteMapping` | `add` 被微信拒绝 → 接口 502「微信小店同步失败」含 errcode / errmsg；商品、listing、task 行数与操作前一致，远端无新增。本地图片校验失败（主图不足 3 张）亦为 502「主图至少需要 3 张不重复图片」，且不会调用 `add` |
| `legacyMockOnSaleListingStaysOffSaleWhenFirstRealDraftIsCreated` | 模拟旧版 mock 留下的 `MOCK-` ID 且 `ON_SALE` 的 listing：有凭据店铺下一次保存应 `ADD` 新真实草稿而不是 `UPDATE` 假 ID；本地映射改成真实远端 ID、`OFF_SALE / ADD`、SKU 映射回填、标题以新草稿为准 |
| `missingCredentialBlocksRealDeleteAndKeepsLocalProduct` | 真实上架记录已存在后移除该店铺凭据：删除返回 502，含「凭据不可用」「未删除本地商品」，不会调用远端 delete，本地商品 / listing / 远端商品均保留 |

测试桩与传输约束：所有 JSON POST（含 `stable_token`、商品接口）必须带匹配的 `Content-Length`；缺失或被 `Transfer-Encoding: chunked` 替换时返回 HTTP 412 / 400，防止 `stable_token` 历史回归与无长度 JSON。`stable_token` 桩返回测试 token；测试刻意用 `expireTokenOnce` 触发一次业务 `40014` 后强刷。测试中的 AppID / Secret / token 均为测试占位值。集成测试仅验证后端与本地契约，不访问真实微信。

### 2.2 历史回归（未在本轮重跑的项目）

- **`stable_token` HTTP 412 修复**：2026-12-23 15:27 v0.8 构建 37 tests；用格式合法但非真实的测试凭据访问真实 `stable_token`，从空体 HTTP 412 变为 HTTP 200 / 业务 `errcode 40013 invalid appid`。这证明传输层兼容，**不证明真实 token 可签发**。本轮未再用真实外网调用该接口；新集成测试桩延续固定 `Content-Length`。
- **PW-LAN**：v0.8 双独立回环节点的建网 / 入网 / 登录 / 投递 / 导入草稿 E2E、认证助手 2 tests 均为 2026-12-22 历史验收。本轮后端全量测试包含既有网络相关测试，但未重跑双节点浏览器 E2E；详见归档记录。
- **官方链接采集**：不新增外网调用验证，旧解析 / 安全测试随全量通过。

## 3. 构建与产物

- 命令：`mvn -f backend/pom.xml clean package`（从仓库根）；日志 `logs/verification/backend-v09-package.log`。**42 tests / 0 / 0 / 0**，BUILD SUCCESS 2026-12-23 16:34:04；jar `backend/target/product-warehouse-backend-0.9.0.jar`，69,072,809 字节。
- 前端：`pnpm --dir frontend run build`；日志 `logs/verification/frontend-v09-build.log`；`vue-tsc --noEmit` 与 `vite build` 成功，built in **6.86s**，主包 gzip 约 376 kB，仅有 chunk >500 kB 的提示。产物 `frontend/dist/`。版本号统一为 0.9.0；`frontend/src/data/apiList.ts` 无新增路径，仍为 50 个端点。
- 中间日志 `logs/verification/wechat-product-sync-focused.log` 为最终全量前的定向测试记录；最终验收以 `backend-v09-package.log` 为准。`logs/verification/backend-v09-wechat-wip-test.log` 是开发中记录，不代表最终结果。

## 4. 浏览器端 E2E（Edge headless / CDP，1440×900）

### 4.1 环境

- 隔离临时验收栈：后端 `http://127.0.0.1:18080`（v0.9.0 最终 jar），前端 Vite `http://127.0.0.1:5174`（代理 `/api` 至 18080），数据库 `pw_v09_ui`（PostgreSQL 同实例、独立库，由 Flyway 从空库迁移到 V7），独立临时媒体目录。
- 微信契约桩：输出日志 `logs/wechat-v09-stub.out.log`（错误日志 `logs/wechat-v09-stub.err.log`），监听 `127.0.0.1:19090`；后端 `APP_WECHAT_API_BASE_URL` / `APP_WECHAT_STABLE_TOKEN_URL` 指向该桩。桩只模拟官方文档中的 `stable_token`、图片上传、add/update/get/delete、listing/delisting、审核撤回等路径，记录收到的动作到 `logs/verification/wechat-v09-stub.jsonl`。**不是微信沙箱，未连接任何真实商家。**
- 浏览器脚本：`%TEMP%\pw-v09-ui-e2e.mjs`（验收后已清理）；结果日志：`logs/verification/ui-v09-wechat.log`。最终输出 `CI_E2E_PASS create/update/delete through UI synchronized to local WeChat contract stub`、`browser errors: []`、退出码 0。

### 4.2 流程与核对

1. 管理员登录，店铺管理新建测试用 WECHAT 店铺（凭据为测试占位值）并启用；进入商品仓库点击「新建商品」。表单「微信小店商品资料」区已替代原先仅通用字段的填写方式，同时保留通用字段供列表 / 抖音 / 快手使用。
2. 填写微信标题 / 短标题 / 三段类目 ID / 商品属性 / 发货方式（快递）/ 运费模板 / 重量 / 七天无理由 / 运费险 / 换货 / 售后说明 / 限购 / 地址 / 店铺展示等；主图 3 张由 `POST /api/media/upload` 实测生成（真实 PNG 字节，本机 `/api/media/files/...`）。截图 `wechat-product-form.png`、`wechat-product-shipping.png`、`wechat-product-sku.png`。
3. 新建 2 个 SKU（`WX-E2E-001` ¥199.00 库存 25 / `WX-E2E-002` ¥209.00 库存 30），各自填微信条码与微信规格图（共用已上传的三张主图）。提交「创建商品」：本地创建成功（`id=7`、`version=1`），随后远端桩记录成功 `add` + `get`，本地详情显示远端商品 ID `19000000002`；`get` 返回 SKU ID `880000003` / `880000004`。截图 `wechat-products-synced.png`。
4. 刷新 / 重开列表确认新商品出现（共 4 个商品，包含 2 SKU 草稿）。打开编辑弹窗：「编辑商品」表单回填先前微信字段（标题、短标题、三图、类目、SKU 条码 / 规格图等）；截图 `wechat-product-edit.png`。将标题改为「秋冬暖绒家居服套装·升级版」，并修改通用字段与 SKU 价格 / 库存 / 售后地址等，保存成功（本地 `version=2`）。
5. 核对编辑同步：桩收到 `update`（携带原 `product_id=19000000002`，标题为新值，SKU 保留原 `sku_id=880000003/880000004`，第一 SKU 价格变为 `18850` 分、库存 36），没有再次 `img_upload`，没有新增远端索引；本地列表仍 4 个商品（不是重复新建）。
6. 在列表对该商品点击「删除」→ 确认文案明确说明会先删除远端商品、有进行中任务时不能删除 → 确认。服务端调用远端 `delete`，成功后本地商品、listing、任务一并清理，列表回到 3 个演示商品（截图 `products.png` 为删除后）。本次 E2E 没有执行发布 / 下架任务（这些仅在后端集成测试中覆盖）。
7. 桩观察到的完整远端动作顺序：`img_upload → img_upload → img_upload → add → get → update → get → delete`。三次图片上传而非每次更新重传。最终浏览器控制台 / 页面异常为 0。

### 4.3 截图目视检查

- `docs/screenshots/wechat-product-form.png`：微信字段面板上半部分（标题 / 短标题 / 品牌 / 三段类目 / 主图 3 张 / 详情图）。
- `docs/screenshots/wechat-product-shipping.png`：发货方式、运费模板、重量、七天无理由、运费险、其他服务开关、售后说明、限购、地址、展示开关。
- `docs/screenshots/wechat-product-sku.png`：SKU 通用字段 + 「微信商品条码」「微信规格图」控件与两张 SKU。
- `docs/screenshots/wechat-product-edit.png`：编辑状态回填、标题为升级版、保存按钮。
- `docs/screenshots/wechat-products-synced.png`：列表出现新建验收商品（草稿、2 个 SKU、¥199.00–¥209.00）；`docs/screenshots/products.png`：删除远端 + 本地后列表回到 3 条基线可视商品。
- 以上均已用图像查看工具目视检查；未发现布局溢出或被遮挡影响操作。`_debug-v09-ui.png` 为开发中临时调试截图，不属于交付证据，已清理。

## 5. 本轮实现过程中发现并处理的问题

| 问题 | 处理 / 结果 |
| --- | --- |
| 仅前端过滤了状态、协议细节以文档为准的偏差：真实微信保存首版时，旧 mock listing 可能仍标 `ON_SALE` | `hasRealPlatformId` 排除 `MOCK-` 前缀；首次真实草稿写入时将镜像置为 `OFF_SALE`，新增测试 `legacyMockOnSaleListing...` 固定该行为；旧 `PublishFlowIntegrationTest` 中无凭据 WECHAT 的 mock 流程保持通过 |
| 真实上架商品带历史 mock / 真实任务时，原删除保护无条件拒绝；实现后需同时保护进行中任务、清理本地镜像 | 真实同步商品仅在存在真实 listing 时有条件允许删除；`PENDING/RUNNING` 任务返回 409；删除前先预检所有真实 listing 店铺凭据，再远端删除，全部成功后删除本地 task / listing / product。测试覆盖审核撤回重试、远端失败回滚、缺凭据阻止删除 |
| 保存 / 编辑时官方业务错误（HTTP 200 + errcode）被忽略可能看似成功 | `ensureSuccess` 统一判失败并抛 `PlatformApiException`；服务 / 控制器转换为 502 并含 errcode / errmsg，Spring 事务回滚本地；新增失败回滚测试。对于保存 / 删除跨多个微信店铺的远端部分成功，仍未实现分布式补偿（§6） |
| 图片在每次更新或切换 SKU 时重复上传 | 持久化 `_uploadedImagesByShop[shopId]` 映射（存于 `product.wechat_info`，出站 DTO 清洗掉所有 `_` 前缀缓存键），官方 URL 直接复用；集成测试断言 4 张图只上传 4 次，更新 / 提审 / 重提后计数不变 |
| 编辑已提交上架审核的商品需先撤回；删除 / 下架审核中也有同类要求 | 服务对官方审核中错误（10020047 / 10020049）调用 `audit/cancel` 后重试一次；删除 / 下架对「已不存在」「已下架」幂等码处理；测试桩显式触发上述分支 |
| 联调桩使用官方文档的 `data.product_id` 与 SKU `sku_id`，早期实现 / 测试假设与真实契约不一致 | 按官方文档结构自写桩；`add/update` 响应从 `data.product_id`（兼容顶层）取 ID；`get` 草稿按 `skus[].out_sku_id → sku_id` 映射；后续编辑 / 重提 / 下架用真实 ID 与 SKU ID。测试中发现并修正了仅测试夹具的断言 / 过期数据污染问题（非产品缺陷） |
| 旧 v0.8 记录将被新版本覆盖 | 原 `VERIFICATION.md` 保存为 [VERIFICATION_v0.8.0.md](./VERIFICATION_v0.8.0.md)；本文不重复声称其 E2E 由本轮重新执行 |

## 6. 未验证与已知限制

| 范围 | 状态 |
| --- | --- |
| 真实微信小店写入 / 修改 / 删除 / 发布 / 下架 | **未验证**。没有真实商家凭据；全部成功与失败路径均为本地自写契约桩（按 2026-12 官方公开 API 文档的请求 / 响应形状），不能替代真实微信沙箱 / 线上验收。真实 AppID、权限、审核、类目属性规则、图片内容审核与线上状态可能不同 |
| 真实 `access_token` 成功签发、到期刷新 | **未验证**。`WeChatAccessTokenProvider` 的到期提前刷新与 40001/40014/42001 强刷只在桩上覆盖（集成测试触发一次 40014）；v0.8 真实 `stable_token` 仅验证到 40013 invalid appid，未证明 token 成功 |
| 审核状态 / 线上状态 | 未接微信事件回调或主动轮询审核结果；本地 `ON_SALE` 仅表示 `listing=1` 已提交或下架调用成功，不证明审核通过、消费者可见或库存已扣减。未实现微信异步 SKU 更新（>25）的状态回查 |
| 类目、品牌、模板、地址 | 无枚举 / 选择器；由运营从微信后台或官方接口自行获取数字 ID 后输入。服务只做最低格式校验并透传，真实微信会按类目规则拒绝不合规属性 / 所需资质。未覆盖质检资质、尺码表、预售 / 定时开售、聚合发货、特殊类目等高级字段 |
| 媒体 | 真实微信 `/shop/ec/basics/img/upload` 未调用；E2E / 集成仅向本地桩 multipart 上传真实 PNG 字节。只支持后端本地 `app.media.storage-dir` 下可读的 JPG / JPEG / PNG / BMP / WebP（≤10MB）；外站 URL、demo SVG / GIF 不支持；**不支持微信商品视频上传 / 替换**。真实微信返回的官方永久 URL 在后续编辑中的复用仅由桩 URL 验证 |
| 多店铺 / 分布式一致性 | 保存 / 编辑 / 删除会依次作用多个合规 WECHAT 店铺；若中途失败，本地事务回滚但已成功的其他店远端请求**不会补偿**，未实现 outbox / 重试补偿 / 幂等修复任务。该边界无专门自动化用例 |
| 抖音 / 快手 | 本轮未改其字段、表单区、适配器；仍为 mock（既有 `PublishFlowIntegrationTest` 回归通过）。未做这两个平台的任何真实外网 / 发布验证 |
| MySQL / Docker | V7 只有 PostgreSQL 上经 Flyway 自动迁移并跑测试；MySQL 迁移未实机。**未构建 v0.9.0 镜像；8088 仍为历史 v0.4.0 旧镜像，Compose 不包含 v0.9 改动 / 认证助手**。v0.9 验收在隔离端口 / 独立库上进行，默认开发库未被本次 E2E 写入；未将默认 8080/5173 切换为 v0.9 构建作为验收内容 |
| 回归范围 | 既有 37 个后端用例随全量通过；auth-agent 2 tests 与 v0.8 PW-LAN 双节点浏览器 E2E 未在本轮重跑（历史记录已归档）；前端只做了本次商品表单 / 列表相关 E2E，未重拍所有旧页面截图 |
| 旧记录 | 旧日志（如 `logs/verification/wechat412-after-fix.json`）只证明 v0.8 时点的事实；不因本轮新构建而改变其范围 |

## 7. 证据与产物

| 类型 | 路径 / 说明 |
| --- | --- |
| 最终后端日志 | `logs/verification/backend-v09-package.log`（42 tests，2026-12-23 16:34:04，BUILD SUCCESS 43.558s）；Surefire 报告 `backend/target/surefire-reports/` |
| 最终后端产物 | `backend/target/product-warehouse-backend-0.9.0.jar`（69,072,809 字节，2026-12-23 16:34:04） |
| 前端构建 | `logs/verification/frontend-v09-build.log`；`frontend/dist/`（built 6.86s） |
| 微信同步集成测试 | `backend/src/test/java/com/productwarehouse/WeChatProductSyncIntegrationTest.java`（5 tests）；最终全量日志内嵌；定向日志 `logs/verification/wechat-product-sync-focused.log` |
| E2E 日志 | `logs/verification/ui-v09-wechat.log`、`logs/wechat-v09-stub.out.log`；桩动作记录 `logs/verification/wechat-v09-stub.jsonl`；验收用临时脚本 `%TEMP%\pw-v09-ui-e2e.mjs`（含内联契约桩；不随产品分发，验收后已清理） |
| E2E 截图 | `docs/screenshots/wechat-product-form.png`、`wechat-product-shipping.png`、`wechat-product-sku.png`、`wechat-product-edit.png`、`wechat-products-synced.png`；清理后的 `products.png` |
| 历史验收归档 | [VERIFICATION_v0.8.0.md](./VERIFICATION_v0.8.0.md)（37 tests、PW-LAN 回环双节点、真实 `stable_token` 412 回归）；`logs/verification/backend-v08-*.log`、`auth-agent-test.log`、`ui-v08-*.log` 保留 |
| 临时验收栈 | 隔离数据库 `pw_v09_ui`；临时端口 18080 / 5174 / 19090 的服务在验收后停止并清理；测试库 `management_system_test` 保留 V7 表结构（供后续 `mvn test` 使用），默认库 `management_system` 未被本轮 E2E 写入 |

> 文档同步：微信字段契约见 [API_LIST.md](./API_LIST.md) §7.6、§10.1–10.3；详细架构与边界见 [ARCHITECTURE.md](./ARCHITECTURE.md) §16；版本 / 快速开始 / 配置见 [README.md](../README.md)。后续若变更同步行为，必须重跑本文件记录的全量测试、前端构建与契约桩 / 浏览器 E2E，并更新日志与边界，不能只改版本号。
