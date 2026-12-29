# 产品仓库管理系统 · 接口一览（API List）

> 适用版本：模板 **`0.21.0`**（后端构件 `product-warehouse-backend-0.21.0.jar`）· 后端基础路径：`/api` · 最后更新：2026-12-27
>
> **v0.21.0（当前；新增 2 个业务端点/无迁移；验证见 [VERIFICATION.md](./VERIFICATION.md)）：单管理员 admin/123456、去快捷登录、用户增改删。** 新增 `PUT /api/users/{id}`（`user:manage`，仅单机：修改 displayName、可选重置 password）与 `DELETE /api/users/{id}`（删除下辖非管理员成员；有下级/商品/店铺/发布任务时 409 拒绝，不静默转移资产）。用户 CRUD 仍受汇报链数据范围和管理员/自己保护；网络模式返回 400。接口总数 **64（60 业务+4 系统；13 公开/51 鉴权）**、V1–V9；详见 §18。前端登录页默认无演示账号快捷登录/预填，初始账号只 `admin / 123456`；全新库与旧演示库一次性归并规则见 [README](../README.md) 与 [VERIFICATION.md](./VERIFICATION.md)。
>
> **v0.20.0（历史基线；报告归档 [VERIFICATION_v0.20.0.md](./VERIFICATION_v0.20.0.md)）：下发商品可复制为本人本地草稿 + 列表读取优化。** 新增 `POST /api/products/{id}/copy-local`（`product:write`，无请求体）：对可见且未归档商品（含上级下发）复制为当前用户名下的新 DRAFT，返回 `ProductDetailResponse`；复制内容/SKU/媒体地址/可见微信字段，新编号、本人 owner、manageable=true/distributed=false；不复制下发关系/发布上架记录/同步任务，复制本身不触发微信同步，原商品不变。当时接口总数 **62（58 业务+4 系统；13 公开/49 鉴权）**、V1–V9；详见 §17。`GET /api/products` 响应字段不变，后端改为摘要投影 + SKU 聚合 + 页级批量查找（实体 1068→18，中位耗时 70.0→40.5 ms 夹具实测）。
>
> **v0.19.0（历史基线；当时不新增端点/迁移，报告归档 [VERIFICATION_v0.19.0.md](./VERIFICATION_v0.19.0.md)）：窗口读取新增主图/详情图/视频原文件。** 仍为 `POST /api/share-import/window/kuaishou`（`product:write`，无请求体）：helper 从 H5 Document URL 只提取数字 `pageProductId`/`pageSellerId`（不返回 shareToken），后端只读同机微信 WebView `Cache_Data/data_*` 中当前 sellerId 的 `ITEM_IMAGE`/`ITEM_DETAIL_IMAGE`/`kwaishop-product-manage-video` URL（去 query 取原对象/无签名视频地址，轮播位校验防混缓存），经 Goods 管道保存多张 MAIN 主图 + DETAIL 详情图 + VIDEO 视频到 Goods 并回传 `assets`/`goodsFolder`；`externalId=商品编号`。实测 9 主图 + 11 详情图 + 1 视频，21 个文件与原对象 SHA-256 全一致。当时接口总数 **61（57 业务+4 系统；13 公开/48 鉴权）**；详见 §16.5。下载媒体会请求快手公开 CDN，不调用快手商品接口；仍不读聊天记录/剪贴板/数据库，不补造 SKU/库存，不自动保存/发布。
>
> **v0.18.0（历史基线，归档见 [VERIFICATION_v0.18.0.md](./VERIFICATION_v0.18.0.md)）：微信快手小程序窗口读取插件（Windows 桌面）。** 新增 `POST /api/share-import/window/kuaishou`（`product:write`，无请求体），仅在后端所在同一台 Windows 电脑上读取已登录微信打开的「快手短视频」小程序窗口可见文本（UI Automation），返回 `provider=微信小程序窗口读取` 的 `RESOLVED` 草稿：标题、券后参考价、店铺、已售/好评、款式数、卖点、发货与商品参数。不调用快手接口、不读取聊天记录/剪贴板/数据库、不访问外网、不下载图片/视频或生成 Goods；缺失 SKU/库存/编号/链接/类目不补造。默认关闭，需 `APP_WECHAT_CAPTURE_ENABLED=true`；编辑已有商品时不可应用。新增失败状态见 §16.4。当前共 **61 端点（57 业务+4 系统；13 公开/48 鉴权）**。
>
> **v0.17.1（历史基线，报告见 [VERIFICATION_v0.17.1.md](./VERIFICATION_v0.17.1.md)）：快手纯文字分享本地解析。** `POST /api/share-import/resolve`（`product:write`）在原有公开链接导入基础上，能识别快手 App 复制出的无网址纯文字商品分享：只提取文案实际出现的标题、参考价、卖家文案、销量/好评提示，返回 `provider=快手纯文字分享` 的 `RESOLVED` 结果；不访问外网、不生成 Goods 素材、不补造 SKU/库存/类目/规格，尾部口令不返回/不保存。前端可带入标题/上架名称/价格/属性，编辑已有商品时不可应用。接口契约与 v0.17.0 相同（仍 **60 端点：56 业务+4 系统；13 公开/47 鉴权**），详见 §16.3。
>
> **v0.17.0（历史基线，报告见 [VERIFICATION_v0.17.0.md](./VERIFICATION_v0.17.0.md)）：独立微信分享导入。** `POST /api/share-import/resolve`（`product:write`）只读手动粘贴的 1–4000 字符分享文案或链接，经 `ShareLinkResolver` SPI 分派快手/拼多多独立 Reader；微信小程序私有卡片在出网前拒绝并返回 `NEEDS_PUBLIC_LINK` 指引，微信小店仅预留未来入口。公开链接成功可带本地 Goods 素材并映射到新建商品表单，仍需人工确认，不自动保存/发布，不改变原采集、搜索和发布接口。
>
> **v0.16.0（不新增 HTTP 路径/数据库迁移，当前验证见 [VERIFICATION.md](./VERIFICATION.md)）：拼多多复制链接读取与上架阶段资料。** `POST /api/hot-products/resolve-link` 保留原三站解析并新增拼多多移动商品详情链接/分享文案：服务端需 `APP_PINDUODUO_H5_COOKIE`（及可选 `APP_PINDUODUO_H5_USER_AGENT`, `APP_PINDUODUO_BASE_URL` 默认 `https://mobile.yangkeduo.com`），读取公开移动详情页 SSR 后返回 `platform=String("PINDUODUO")`, `provider=拼多多网页版` 的 `HotLinkProduct`；可下载返回的主图/详情图/视频到独立 Goods 目录并带 `goodsFolder/assets/downloadWarnings`。缺会话、登录/安全验证页返回可读错误，不返回 Cookie，不绕验证码；不猜测库存/编码/规格。拼多多只采集，来源带 `sourcePlatform=null`。`GET /api/hot-products/portals` 返回原三站（`HotPortal.platform` 是发布 `PlatformType`），前端采集弹窗合并第四个拼多多门户 `https://mobile.yangkeduo.com/portal.html?page_id=10002_1798110694639_mhv3fwa564&is_back=1&bsch_is_search_mall=&bsch_show_active_page=`；`GET /api/hot-products/search/providers` 拼多多项显示该 `storefrontUrl` 并报告是否缺少 H5 会话。
>
> **上架阶段资料（复用现有商品 PUT、店铺 GET、发布 POST，不改其路径/计数）：** 库存商品仍可在 `ProductRequest` 中省略/传 `listingPlatform:null`；在发布弹窗内先选择 `DOUYIN/WECHAT/KUAISHOU`，再调用 `GET /api/shops?platform=<目标>&status=ACTIVE` 拉取该平台启用店铺。运营随后在弹窗草稿中编辑所选平台的 `platformSpecs[目标]`（最多 5 维，每维最多 20 个值）及本次 SKU（最多 100 条；`skuCode`, `name`, `price` 元非负数值, `stock` 非负整数, `attributes` JSON 对象）。确认创建时前端先 `PUT /api/products/{id}` 保存上架平台/平台规格/SKU，成功后才 `POST /api/tasks/publish`；若未选平台前端不拉店也不能创建，后端发布校验/平台匹配/去重仍是最终约束。弹窗编辑本身不改后端；未新增拼多多上架平台或适配器。验证见本页顶部新增的 v0.16.0 记录。
>
> **v0.15.0（不新增 HTTP 路径）：上架平台独立于采集来源。** `ProductRequest`、`ProductDetailResponse` 与 `ProductSummaryResponse` 新增可空 `listingPlatform`（`DOUYIN`/`WECHAT`/`KUAISHOU` 或 `null`），仅表示商品准备上架的平台；`sourcePlatform` 仍表示采集出处，两者无绑定关系。仓库商品可以不带 `listingPlatform` 保存为草稿/可发布库存；若提交值不在枚举中返回 HTTP 400。数据库 PostgreSQL / MySQL 均以 `V9__product_listing_platform.sql` 增加可空列，历史数据为 `null`，不自动猜测。`POST /api/tasks/publish` 对 `listingPlatform=null` 的商品返回 HTTP 400「商品尚未选择上架平台…」；已有平台时只为平台匹配的店铺创建任务，其他店铺进入 `skipped`（原因以「上架平台不一致：」开头），不再发给错误平台。`/delist` 语义不变。`GET /api/products` 列表也包含 `listingPlatform`，详情包含该字段以及原 `sourcePlatform`。接口路径/总数仍为 **59**，无新权限。验证记录见 [VERIFICATION.md](./VERIFICATION.md)。
>
> **v0.14.0（不新增路径/字段，仅替换拼多多关键词数据源）**：`POST /api/hot-products/search` 的 `PINDUODUO` 实现不再请求多多进宝、不使用 `APP_PINDUODUO_CLIENT_ID/SECRET/ACCESS_TOKEN` 或签名分页。服务端读取 `APP_PINDUODUO_BASE_URL`（默认 `https://mobile.yangkeduo.com`）的 `/search_result.html?search_key=...` HTML，解析 SSR `window.rawData.stores.store.data.ssrListData.list`。配置私密 `APP_PINDUODUO_H5_COOKIE` 与可选 `APP_PINDUODUO_H5_USER_AGENT`；缺会话 HTTP 400 并提示该变量，安全验证/不识别页面 HTTP 502 可读错误，响应不泄 Cookie。成功返回真实网页首屏项：`platform:"PINDUODUO"`、`provider:"拼多多网页版"`、`dataSource:"拼多多移动网页版搜索结果"`、`sourceUrl`=用户门户 URL、`externalId=goodsID` 字符串、`title=goodsName`、`price` 使用价格数字转元或页面 `priceInfo` 展示价、`originalPrice` 取更高显示原价、`salesTip` 原文、`attributes.goodsId/mallId/sourceType`。过滤 `needAdLogo=true` 显式广告。只支持首屏：`hasMore=false`、`nextPageToken=null`、`total=null`，佣金率/金额、图集、视频/品牌/类目店名等未返回字段为 null/空，不编造。`/search/collect` 批量采集流程不变。`GET /api/hot-products/search/providers` 对拼多多显示 provider=拼多多移动网页版、missingConfiguration=[APP_PINDUODUO_H5_COOKIE]（配置后空）。以下 §12.3.3 旧 DDK 签名/字段与 v0.11–v0.13 配置为历史说明。验收以 [VERIFICATION.md](./VERIFICATION.md) v0.14.0 为准。
>
> 本文档是**独立、可直接交付**的接口说明；与后端 Controller、Swagger（OpenAPI）以及前端「接口一览」页面保持同一份契约。当前 **v0.21.0**：共 **60 个业务接口 + 4 个系统端点（64 个；13 公开 / 51 需鉴权）**。v0.21.0 新增 `PUT /api/users/{id}`（改姓名/可选重置密码）与 `DELETE /api/users/{id}`（删除下辖成员，有依赖 409 保护）（§18）；默认账号/登录页变更见 §18.1。v0.20.0 的 `POST /api/products/{id}/copy-local` 与列表摘要/SKU 聚合（§17）、v0.19.0 的窗口媒体抓取（`POST /api/share-import/window/kuaishou`）、v0.18.0 窗口文本、v0.17.1 纯文字本地解析、v0.17.0 公开链接导入及 v0.16.0 等的既有能力继续生效；数据库迁移仍 V1–V9。旧版本段落中的端点计数、无媒体/仅公开链接等限制是当时基线，以本页顶部和 §18 为准。管理员登录后台可在「接口一览」查看（仅 ADMIN 可见）。
>
> **v0.2.0 账号治理能力**：管理员单独设立、可管理所有人员；主管、组长、组员三级账号**没有自助注册入口**，只能由直属上一级创建（管理员→主管→组长→组员）。系统没有公开注册接口；成员在局域网 / 容器栈中登录后，上级可将仓库商品下发给下辖成员，接收人可在自己的商品仓库中查看并发布 / 下架，但不能编辑或删除原商品。
>
> **v0.4.0 新增商品资料与媒体能力**：商品支持仓库名称 / 上架名称、上架数量、库存代码与聚合库存、商品视频、按平台（DOUYIN / WECHAT / KUAISHOU）配置规格维度；新增图片与短视频上传、AI 素材工坊（默认 DEMO 演示，可配置 OpenAI 兼容图片模型）。v0.4 当时的热门榜单 DEMO 数据源已在 v0.7.0 被官方商城链接采集取代；全部接口见第 2 节总表与第 12 节。
>
> **v0.5.0 新增**：① 新增 `POST /api/shop-distributions`（`shop:distribute` 权限），上级可把可见店铺下发给下辖成员；`GET /api/shops`、`GET /api/shops/{id}` 响应增加 `manageable / distributed / distributedByName`；接收人可用绑定店铺创建发布 / 下架任务，但不可编辑 / 删除；`GET /api/tasks*` 的选店规则同步。② 当时的 `GET /api/hot-products` 实时源与 DEMO 降级逻辑已在 v0.7.0 移除。③ 接口一览页面仅管理员可见（前端路由级限制）。
>
> **v0.6.0 新增**：`POST /api/shops/wechat-credential/check` —— 用微信小店官方 **stable_token** 接口真实检测 AppID / AppSecret（只验证、不落库、不回传 AppSecret 或 access_token）；`POST /api/shops`、`PUT /api/shops/{id}` 支持可选 `wechatCredential`，检测成功后加密保存凭据并返回脱敏状态。详见 9.3 / 9.4 / 9.7。**v0.6.0 当时**真实发布 / 下架仍走 mock 平台适配器；自 v0.9.0 起，仅对「已保存凭据 + ACTIVE」的 WECHAT 店铺启用真实官方商品同步（见下条与 §7.6），未配凭据店铺、DOUYIN、KUAISHOU 的行为不变。
>
> **v0.7.0 变更（热门采集改为官方商城选品）**：按需求**移除**旧 `GET /api/hot-products`（实时榜单 / OKDATA / normalized / DEMO 回退）及前端热榜 DEMO 界面；新增 `GET /api/hot-products/portals`（返回抖音商城、微信小店、快手小店的官方商城主页入口）与 `POST /api/hot-products/resolve-link`（直接粘贴官方商品网页链接或含链接的分享文案，解析公开商品页并回填商品表单，由用户核对、补充后手动保存）。两者均需 `product:write`；完整请求、响应、官方域名、SSRF 防护与限制见 §12.3 与 [HOT_RANKING.md](./HOT_RANKING.md)。接口总数 36 → **37**（33 业务 + 4 系统；公开 8、需认证 29）。
>
> **v0.8.0 新增 PW-LAN 局域网协作（可选，默认关闭）**：新增独立本机认证助手 `pw-auth-agent`（mTLS 1.3、本地 CA / 节点证书、一次性邀请码、账号目录、隔离传输）与 `auth-agent` Maven 模块；`POST /api/auth/login`、`POST /api/users`、`PATCH /api/users/{id}/status` 在 `APP_NETWORK_ENABLED=true` 时自动切换为网络实现（路径与响应不变），浏览器只访问受控的 `/api/network/*`，不直接调用 agent 内部接口。新增 **13 个**网络端点（4 个首次设置 / 公开状态、9 个需登录，其中邀请码 / 审计 / 投递再做角色或权限校验），详见 §13。接口总数 37 → **50**（46 业务 + 4 系统；公开 **12**、需认证 **38**，11 个展示模块）。默认单机模式 `enabled=false`、`localLoginEnabled=true`，既有接口行为完全保留。
>
> **v0.9.0 微信小店商品要素与官方同步（不新增 HTTP 路径）**：`ProductRequest` 与 `ProductDetailResponse` 新增可选 `wechatInfo`，承载微信小店专用的标题、短标题、类目、主图 / 详情图、商品属性、品牌、发货与售后、额外服务、限购、展示等官方要素；SKU 的通用 `skuCode` / `price`（元，提交时转换为分）/ `stock` / `attributes` 映射官方 SKU，`wechatInfo.skuBarcodes` / `skuImages` 可按 `skuCode` 补充条码与规格图。对「ACTIVE + 已保存 stable_token 凭据 + WECHAT」店铺：新建 / 编辑商品自动调用微信官方图片上传与 `add` / `update`（保存为草稿或按需重新提审），发布 / 下架任务调用 `listing` / `delisting`，删除商品先调用官方 `delete`、成功后清理本地任务与上架记录。只有本地媒体图片可自动转存为官方 `mmecimage.cn` URL；类目 / 属性 / 模板 / 地址 ID 等由运营依据自身店铺后台 / 官方类目接口填写，系统不虚构。抖音 / 快手字段、编辑与适配器本轮未改。**当前仅以本地自写 HTTP 契约桩验证，未用真实商家凭据验收**。字段与状态语义见 §7.6、§10.1–10.3。
>
> **v0.10.0 微信账号实时资料、动态规则与 Goods 素材**：新增 `GET /api/wechat/shops`、`GET /api/wechat/shops/{shopId}/catalog`、`POST /api/wechat/shops/{shopId}/category-rule`（均 `product:write`）和只读 `GET /api/goods/files/{folder}/{fileName}`（公开）。`wechatInfo` 新增 `sourceShopId`、`saleAttributes`、`extraServices`；`categoryIds` 支持按 `cats_v2` 选出的完整末级路径；`attrs` / `sku_attrs` / `extra_service` 由规则值提交。素材下载结果扩展 `HotLinkProduct.videoUrls[]`、`goodsFolder`、`assets[]`、`downloadWarnings[]`；`/api/hot-products/resolve-link` 仍只解析公开页面，不保存商品。商品 MP4 经官方分片上传后提交 `head_videos`。接口总数 50 → **54**（50 业务 + 4 系统；公开 13、需认证 41，12 个展示模块）。细节见 §12.8、§12.9 与本版架构文档 §17；仍是本地契约桩验收，不是微信线上验收。
>
> **v0.10.1 热修复**：微信头图视频 `uploadpart` 每分片改为 **1 MiB 文件数据**（multipart 头与边界也计入微信 2 MB 请求上限）；未新增接口。该修复来自一次真实上传错误，修复后待真实重传确认。
>
> **v0.11.0 快手小店 / 拼多多关键词查找与批量带入**：采集弹窗新增关键词查找模式，保留原官方链接流程。新增 `POST /api/hot-products/search`（分页查找）与 `POST /api/hot-products/search/collect`（把会话内所选商品素材保存到 Goods），均 `product:write`。快手调用选定的 CPS 精选商品列表开放接口，拼多多调用多多进宝商品搜索开放接口；凭据只由服务端 `APP_KUAISHOU_*` / `APP_PINDUODUO_*` 配置，未配置明确报错，不抓取登录页、不伪造结果。前端可跨页多选（最多 30 件），逐件预填新建商品表单，保存后自动载入下一件，退出/跳过保留已保存商品；拼多多仅用于选品带入，`sourcePlatform=null`，不新增发布平台。接口总数 54 → **56**（52 业务 + 4 系统；公开 13、需认证 43，素材与媒体 10 个），详见 §12.3.3。本版仅以本地 HTTP 契约桩和隔离 E2E 验收，未用真实商家凭据联调。
>
> **v0.12.0 来源主页与响应优化（不新增/修改 HTTP 路径或请求字段）**：关键词搜索的 `sourceUrl` 改为对应商城主页（快手 `https://www.kwaixiaodian.com/`、拼多多 `https://mobile.yangkeduo.com/`），商品 ID 仍保留 `externalId` 与属性；Goods 下载使用独立内部身份，不因主页相同把不同商品写入同一目录，并兼容 v0.11 已有来源目录。服务端默认开启 gzip（`SERVER_COMPRESSION_ENABLED`）；被动网络目录刷新默认节流 `APP_NETWORK_REFRESH_THROTTLE_MS=5000`。仍为 **56 端点**（52 业务 + 4 系统；公开 13、需认证 43）。架构见 §19，验证与边界见 [VERIFICATION.md](./VERIFICATION.md) 与 [PERFORMANCE_AUDIT.md](./PERFORMANCE_AUDIT.md)。

---

## 1. 接入说明

| 项目 | 说明 |
| --- | --- |
| 本机开发地址 | `http://localhost:8080`（前端开发服务器 `http://localhost:5173`，通过 Vite 代理 `/api`） |
| 容器化地址 | `http://localhost:8088`（Nginx 托管前端静态资源并反向代理 `/api`、Swagger、Actuator） |
| 数据格式 | 请求体与响应体均为 `application/json; charset=utf-8`；时间为 ISO-8601 UTC 字符串 |
| 鉴权方式 | 除「公开」接口外，所有请求需带 `Authorization: Bearer <accessToken>` |
| 获取令牌 | 调用 `POST /api/auth/login`；默认有效期 8 小时（`app.security.token-ttl`） |
| 在线调试 | 开发环境打开 `http://localhost:8080/swagger-ui.html` → Authorize → 填入 `accessToken` |
| 机器可读文档 | `GET /v3/api-docs`（OpenAPI 3 JSON，可导入 Postman / Apifox） |

### 1.1 统一响应结构

所有业务接口都返回如下外层结构（包括出错时）：

```json
{
  "code": 0,
  "message": "success",
  "data": {},
  "timestamp": "2026-12-21T13:50:00Z"
}
```

- `code`：成功固定为 `0`；失败时等于 HTTP 状态码（如 `400`、`401`、`403`、`404`、`409`、`429`、`500`）。
- `message`：成功为 `success`；失败为可直接展示的中文错误说明。
- `data`：业务数据；无返回内容时为 `null`。
- `timestamp`：服务端生成的 UTC 时间（`Instant`）。

### 1.2 分页结构 `PageResponse<T>`

```json
{ "items": [], "page": 0, "size": 10, "totalElements": 0, "totalPages": 0 }
```

`page` 从 0 开始；`size` 默认 10，服务端强制夹取到 1–100；列表默认按主键 `id` 倒序。过滤条件中的枚举值均为大小写敏感的大写字符串。

### 1.3 HTTP 状态码与常见错误

| HTTP 状态 | `code` | 触发场景（`message` 示例） |
| --- | --- | --- |
| 200 | 0 | 业务成功 |
| 400 | 400 | 参数校验失败（`MethodArgumentNotValidException`，多条错误用中文分号「；」连接）、请求体不是合法 JSON（`请求体格式错误`）、已归档商品建任务、无 SKU、空店铺列表、超过 50 个店铺、用户名或密码格式不符合规则、路径类型不匹配、上传文件为空或类型 / 文件头魔数不符、AI 提示词非法等；关键词查找还包括 platform 非 `KUAISHOU/PINDUODUO`、空关键词、pageSize 越界、未配置对应开放平台凭据、会话参数不完整 / 与当前搜索不匹配、拼多多分页 token 无效、采集 ID 不在当前会话或超过批量上限 |
| 401 | 401 | 未登录 / 令牌无效或过期（`未登录或登录已过期`）；登录用户名或密码错误（`用户名或密码错误`） |
| 403 | 403 | 已登录但缺少权限（`没有权限执行此操作`）；登录账号被停用（`账号已停用`）；编辑 / 删除上级下发的只读商品（`上级下发的商品仅可查看和发布/下架，不能编辑或删除`）；编辑 / 删除上级下发绑定的店铺（`上级下发的店铺仅可查看并用于发布/下架，不能编辑或删除`）；停用管理员账号（`管理员账号不可停用`） |
| 404 | 404 | 资源不存在或超出当前用户数据范围（`商品不存在或无权访问`、`店铺不存在或无权访问`、`任务不存在或无权访问`）；超出管辖范围的目标成员（`成员不存在或无权管理`）；未知路由（`接口不存在`） |
| 409 | 409 | 业务状态冲突：用户名已存在、修改自己的账号状态（`不能修改自己的账号状态`）、停用上级账号后单独启用下级（`上级账号已停用，请先启用上级账号`）、重复的平台店铺 ID、删除有任务/流水的商品或店铺、有任务时修改店铺平台、重试非失败任务等；v0.10 已绑定微信账号换绑冲突也返回 409 并回滚 |
| 410 | 410 | 关键词搜索会话已过期 / 内存中不存在（重启、TTL 到期、被上限淘汰）：提示重新搜索并新建会话；该状态不表示商品已被删除 |
| 413 | 413 | 上传文件超过大小上限（图片默认 10MB：`图片大小不能超过 10MB`；视频默认 200MB：`视频大小不能超过 200MB`） |
| 429 | 429 | 店铺当日发布/下架任务达到配额上限（`店铺「X」今日发布/下架任务已达上限 N，请明日再试或调整配额`） |
| 500 | 500 | 未预期异常（`服务器内部错误`），详细堆栈只记录在服务端日志 |
| 502 | 502 | 上游 AI 图片生成服务调用失败或未返回 `b64_json`；快手 / 拼多多开放平台搜索或微信同步上游失败 / 返回非预期结构（关键词搜索对上游业务错误、超时、过大响应等返回 502，仅带整理后的中文原因，不返回凭据 / 签名） |

> 数据范围隔离采用「不暴露存在性」原则：资源超出可见范围时统一返回 **404**，而不是 403。403 仅表示接口级权限不足。

### 1.4 枚举字典

| 枚举 | 可选值 | 含义 |
| --- | --- | --- |
| `UserStatus` | `ACTIVE` / `DISABLED` | 账号启用 / 停用 |
| `ProductStatus` | `DRAFT` / `READY` / `ARCHIVED` | 草稿 / 待发布（就绪）/ 已归档（不可再发布或下架） |
| `PlatformType` | `DOUYIN` / `WECHAT` / `KUAISHOU` | 抖音小店 / 微信小店 / 快手小店 |
| `HotSearchPlatform`（仅 v0.11 关键词查找，不是发布平台） | `KUAISHOU` / `PINDUODUO` | 快手小店 / 拼多多开放平台搜索；拼多多只作选品，不写入 `Product.sourcePlatform` |
| `ShopStatus` | `ACTIVE` / `DISABLED` | 店铺启用 / 停用（停用店铺不能创建任务） |
| `TaskType` | `PUBLISH` / `DELIST` | 上架发布 / 下架 |
| `TaskStatus` | `PENDING` / `RUNNING` / `SUCCESS` / `FAILED` | 待执行 / 执行中 / 成功 / 失败（可手动重试） |
| `ListingStatus` | `ON_SALE` / `OFF_SALE` | 店铺在售 / 已下架（由上架/下架任务成功时维护，不直接暴露接口） |
| `DataScopeType` | `ALL` / `TEAM_SUBTREE` / `SELF` | 全部 / 按汇报链（`parent_id`）本团队：本人 + 全部下辖成员 / 仅本人。`ORG_SUBTREE`、`ORG_ONLY` 作为升级兼容枚举保留，解析时同样按汇报链子树处理；内置角色不再使用 |
| `MediaKind` | `IMAGE` / `VIDEO` | AI 生成素材类型：图片 / 视频 |
| `AiProvider` | `DEMO` / `OPENAI_COMPATIBLE` | AI 素材提供方：内置演示 / OpenAI 兼容图片模型（真实视频生成服务为预留扩展） |

### 1.5 权限码与内置角色矩阵

权限按请求实时从数据库加载，不写入 JWT 作为唯一依据；因此管理员调整角色后，用户下一次请求立即生效。

| 权限码 | 说明 | ADMIN（管理员） | SUPERVISOR（主管） | TEAM_LEAD（组长） | MEMBER（组员） |
| --- | --- | :-: | :-: | :-: | :-: |
| `dashboard:view` | 查看工作概览 | ✓ | ✓ | ✓ | ✓ |
| `product:read` | 查看商品 | ✓ | ✓ | ✓ | ✓ |
| `product:write` | 新建 / 编辑商品 | ✓ | ✓ | ✓ | ✓ |
| `product:publish` | 创建上架 / 下架任务 | ✓ | ✓ | ✓ | ✓ |
| `product:delete` | 删除商品 | ✓ | ✓ | | |
| `product:distribute` | 向下辖成员下发商品 | ✓ | ✓ | ✓ | |
| `shop:read` | 查看店铺 | ✓ | ✓ | ✓ | ✓ |
| `shop:write` | 新建 / 编辑 / 删除店铺 | ✓ | ✓ | | |
| `shop:distribute` | 向下辖成员下发店铺（绑定用于发布 / 下架） | ✓ | ✓ | ✓ | |
| `task:read` | 查看任务 | ✓ | ✓ | ✓ | ✓ |
| `task:retry` | 重试失败任务 | ✓ | ✓ | ✓ | |
| `user:read` | 查询可见成员（管理员看全部，其余看本人及下辖） | ✓ | ✓ | ✓ | |
| `user:create` | 创建自己的直属下一级账号 | ✓ | ✓ | ✓ | |
| `user:manage` | 编辑/删除下辖成员资料与启停账号（停用级联全部下辖；修改/删除仅单机） | ✓ | ✓ | ✓ | |
| `org:read` | 查看组织树 | ✓ | ✓ | ✓ | |

共 **15 个权限码**（v0.2 为 14 个，v0.5 新增 `shop:distribute`）。内置数据范围：`ADMIN → ALL`、`SUPERVISOR → TEAM_SUBTREE`、`TEAM_LEAD → TEAM_SUBTREE`、`MEMBER → SELF`。

- **账号数据范围由汇报链决定**：`sys_user.parent_id` 指向直属上级。管理员可见全部；主管 / 组长可见本人及递归下辖成员的数据；组员仅见本人数据。组织（`sys_org`）仍用于归属展示与人员目录，不再决定数据可见性。
- **人员目录**：管理员可查看全部账号并管理所有非管理员账号；主管 / 组长仅能查看本人及下辖成员、停用自己下辖的成员，不能跨团队操作（越权统一 404）。新建账号的 `orgId` 继承创建人、`parentId` 固定为创建人。
- **商品可见性**：用户在仓库中可见「汇报链范围内成员创建的商品」+「上级明确下发给自己的商品」。上级下发的商品对接收人只读（`manageable=false`、`distributed=true`），但接收人可将其发布 / 下架到**自己的**店铺；创建 / 编辑 / 删除仍只由对该商品有管理权的人执行。
- **店铺可见性**：用户在店铺管理可见「汇报链范围内成员拥有的店铺」+「上级通过 `shop_distribution` 绑定给自己的店铺」。绑定的店铺对接收人只读（`manageable=false`、`distributed=true`），可用于创建发布 / 下架任务，不能编辑 / 删除原店铺，归属保持不变。初始种子无店铺绑定。

### 1.6 初始账号（v0.21.0：单机默认仅 `admin` / `123456`）

| 用户名 | 初始密码 | 显示名 | 角色 | 组织 | 直属上级 | 数据范围 |
| --- | --- | --- | --- | --- | --- | --- |
| `admin` | `123456` | 系统管理员 | ADMIN | 总部 | —（顶层，受保护） | ALL；可看接口一览；唯一默认账号 |

- 全新单机库（`app.seed-demo=true`、用户表为空、`seedDemoTeam=false` 默认）只创建 1 个「总部」组织、15 权限、4 角色与 admin；没有演示商品/店铺/下发。旧密码 `Admin@123456` 在默认升级库返回 401。
- 管理员/主管/组长/组员四个角色定义与数据范围（ALL/TEAM_SUBTREE/SELF）保留；**系统没有任何注册接口**，除 admin 外账号只能通过 `POST /api/users` 由直属上级逐级创建：ADMIN→SUPERVISOR、SUPERVISOR→TEAM_LEAD、TEAM_LEAD→MEMBER。账号可在人员管理编辑姓名/可选重置密码，删除会被下级/商品/店铺/发布任务依赖保护（§18）。
- 旧默认库若恰有旧五演示账号（`supervisor/leader/leader2/member/member2` 加 admin），v0.21.0 首次启动会一次性把它们的商品/店铺/任务归给 admin、删除旧账号与商品/店铺下发关系、重置 admin 密码为 `123456`；这只针对旧精确集合，不会误删管理员新建账号。旧的六账号/演示商品店铺种子仅在 `application-test.yml` 的 `seed-demo-team=true` legacy/test fixture 保留（用于自动化测试，不是默认库现状）。

---

## 2. 接口总表

| # | 方法 | 路径 | 名称 | 权限 | 分组 |
| :-: | --- | --- | --- | --- | --- |
| 1 | POST | `/api/auth/login` | 账号登录 | 公开 | 认证 |
| 2 | GET | `/api/auth/me` | 当前用户信息 | 已登录 | 认证 |
| 3 | GET | `/api/orgs/tree` | 组织架构树 | `org:read` | 组织与用户 |
| 4 | GET | `/api/users` | 查询可见成员 | `user:read` | 组织与用户 |
| 5 | POST | `/api/users` | 新增直属下级账号 | `user:create` | 组织与用户 |
| 6 | PATCH | `/api/users/{id}/status` | 启用 / 停用成员 | `user:manage` | 组织与用户 |
| 7 | GET | `/api/platforms` | 已注册平台 | 已登录 | 平台适配器 |
| 8 | GET | `/api/dashboard/overview` | 概览统计 | `dashboard:view` | 工作概览 |
| 9 | GET | `/api/products` | 分页查询商品 | `product:read` | 商品仓库 |
| 10 | GET | `/api/products/{id}` | 商品详情 | `product:read` | 商品仓库 |
| 11 | POST | `/api/products` | 新建商品 | `product:write` | 商品仓库 |
| 12 | PUT | `/api/products/{id}` | 编辑商品 | `product:write` | 商品仓库 |
| 13 | DELETE | `/api/products/{id}` | 删除商品 | `product:delete` | 商品仓库 |
| 14 | POST | `/api/distributions` | 批量下发商品给下辖成员 | `product:distribute` | 商品下发 |
| 15 | POST | `/api/shop-distributions` | 批量下发店铺给下辖成员（绑定） | `shop:distribute` | 店铺管理 |
| 16 | GET | `/api/shops` | 分页查询店铺（含绑定店铺） | `shop:read` | 店铺管理 |
| 17 | GET | `/api/shops/{id}` | 店铺详情 | `shop:read` | 店铺管理 |
| 18 | POST | `/api/shops` | 新建店铺 | `shop:write` | 店铺管理 |
| 19 | PUT | `/api/shops/{id}` | 编辑店铺（绑定的店铺不可编辑） | `shop:write` | 店铺管理 |
| 20 | DELETE | `/api/shops/{id}` | 删除店铺（绑定的店铺不可删除） | `shop:write` | 店铺管理 |
| 21 | POST | `/api/shops/wechat-credential/check` | 检测微信小店稳定版凭据（仅验证，不保存） | `shop:write` | 店铺管理 |
| 22 | POST | `/api/tasks/publish` | 创建上架发布任务（可使用绑定店铺） | `product:publish` | 发布任务 |
| 23 | POST | `/api/tasks/delist` | 创建下架任务（可使用绑定店铺） | `product:publish` | 发布任务 |
| 24 | GET | `/api/tasks` | 分页查询任务 | `task:read` | 发布任务 |
| 25 | GET | `/api/tasks/{id}` | 任务详情 | `task:read` | 发布任务 |
| 26 | POST | `/api/tasks/{id}/retry` | 重试失败任务 | `task:retry` | 发布任务 |
| 27 | POST | `/api/media/upload` | 上传商品图片或视频 | `product:write` | 素材与媒体 |
| 28 | POST | `/api/media/ai/generate` | AI 生成商品图片或视频 | `product:write` | 素材与媒体 |
| 29 | GET | `/api/hot-products/portals` | 官方商城入口（抖音 / 微信 / 快手） | `product:write` | 素材与媒体 |
| 30 | POST | `/api/hot-products/resolve-link` | 解析官方商品网页链接 / 分享文案 | `product:write` | 素材与媒体 |
| 31 | POST | `/api/hot-products/search` | 关键词查找快手小店 / 拼多多商品 | `product:write` | 素材与媒体 |
| 32 | POST | `/api/hot-products/search/collect` | 批量采集所选搜索结果素材到 Goods | `product:write` | 素材与媒体 |
| 33 | GET | `/api/media/files/{fileName}` | 读取已上传素材 | 公开 | 素材与媒体 |
| 34 | GET | `/api/media/demo/{theme}/{variant}` | 演示素材图片（SVG） | 公开 | 素材与媒体 |
| 35 | GET | `/api/media/demo/video` | 演示短视频（WebM） | 公开 | 素材与媒体 |
| 36 | GET | `/api/goods/files/{folder}/{fileName}` | 读取 Goods 采集素材 | 公开 | 素材与媒体 |
| 37 | GET | `/api/wechat/shops` | 可选微信小店账号（凭据配置 / 启用状态） | `product:write` | 微信小店 |
| 38 | GET | `/api/wechat/shops/{shopId}/catalog` | 读取账号实时类目、运费模板、地址与售后内容 | `product:write` | 微信小店 |
| 39 | POST | `/api/wechat/shops/{shopId}/category-rule` | 读取类目发布规则（属性 / 额外服务 / 条件） | `product:write` | 微信小店 |
| 40 | GET | `/api/products/{id}/wechat-sync` | 查询商品微信同步进度（持久任务与各店最近结果，脱敏） | `product:read` | 商品仓库 |
| 41 | POST | `/api/products/{id}/wechat-sync/retry` | 人工重试失败的微信同步任务（复用同一任务） | `product:write` | 商品仓库 |
| 42 | GET | `/api/hot-products/search/providers` | 查询搜索渠道凭据配置状态（只返回是否齐备/缺少的变量名） | `product:write` | 素材与媒体 |
| 43 | GET | `/actuator/health` | 健康检查 | 公开 | 系统端点 |
| 44 | GET | `/actuator/info` | 应用元信息 | 公开 | 系统端点 |
| 45 | GET | `/v3/api-docs` | OpenAPI 文档 | 公开 | 系统端点 |
| 46 | GET | `/swagger-ui/index.html` | Swagger UI | 公开 | 系统端点 |
| 47 | GET | `/api/network/status` | 网络模式与认证助手状态（本机公开信息） | 公开 | 局域网协作 |
| 48 | GET | `/api/network/directory` | 已同步的可用网络账号目录（公开摘要） | 公开 | 局域网协作 |
| 49 | POST | `/api/network/setup/init` | 首次设置：创建新网络并初始化管理员 | 公开（仅未初始化） | 局域网协作 |
| 50 | POST | `/api/network/setup/join` | 首次设置：使用一次性邀请码加入网络 | 公开（仅未初始化） | 局域网协作 |
| 51 | POST | `/api/network/invite` | 生成一次性设备邀请码 | `user:create`（网络管理员） | 局域网协作 |
| 52 | GET | `/api/network/nodes` | 已信任设备列表（含本机标记） | 已登录 | 局域网协作 |
| 53 | POST | `/api/network/sync` | 立即拉取并投影账号目录 / 成员状态 | 已登录 | 局域网协作 |
| 54 | GET | `/api/network/audit` | 网络操作审计 | `user:manage`（网络管理员） | 局域网协作 |
| 55 | POST | `/api/network/transfers/send` | 发送商品到同网络目标设备（隔离收件箱） | `product:write` | 局域网协作 |
| 56 | GET | `/api/network/transfers/outgoing` | 本机发件记录 | `product:write` | 局域网协作 |
| 57 | GET | `/api/network/inbox` | 待确认收件箱（隔离区，只读） | `product:write` | 局域网协作 |
| 58 | POST | `/api/network/inbox/{transferId}/import` | 确认导入收件包为本地草稿副本 | `product:write` | 局域网协作 |
| 59 | POST | `/api/network/inbox/{transferId}/reject` | 拒绝并清除收件包 | `product:write` | 局域网协作 |
| 60 | POST | `/api/share-import/resolve` | 读取手动分享文案中的公开商品链接（快手小店 / 拼多多；微信私有卡片给公开链接指引） | `product:write` | 素材与媒体 |
| 61 | POST | `/api/share-import/window/kuaishou` | 读取同机已打开的微信快手小程序窗口商品（文本 + 媒体原文件） | `product:write` | 素材与媒体 |
| 62 | POST | `/api/products/{id}/copy-local` | 复制可见商品为当前账号的本地草稿（不复制任务/同步关系） | `product:write` | 商品仓库 |
| 63 | PUT | `/api/users/{id}` | 修改成员姓名与可选重置密码（单机） | `user:manage` | 组织与用户 |
| 64 | DELETE | `/api/users/{id}` | 删除下辖成员账号（有依赖时 409 保护） | `user:manage` | 组织与用户 |

> 系统端点的公开是相对于**后端服务**而言。完整容器栈中后端不直接暴露到宿主机，由 Nginx 统一做 IP 白名单与转发。
>
> 计数（v0.12.0 历史）：业务接口 52 个（认证 2 + 组织与用户 4 + 平台适配器 1 + 工作概览 1 + 商品仓库 5 + 素材与媒体 10 + 商品下发 1 + 店铺管理 7（含店铺下发）+ 发布任务 5 + 局域网协作 13 + 微信小店 3）+ 系统端点 4 个 = **56 个**。
>
> **v0.13.0 计数（历史，当前总数见顶部及下表说明）**：原 52 个业务接口 + 新增 3 个（商品仓库 +2：同步状态/重试；素材与媒体 +1：搜索渠道状态）= **55 个业务接口**（认证 2 + 组织与用户 4 + 平台适配器 1 + 工作概览 1 + 商品仓库 7 + 素材与媒体 11 + 商品下发 1 + 店铺管理 7 + 发布任务 5 + 局域网协作 13 + 微信小店 3）+ **4 个系统端点** = **59 个**；公开端点仍 13 个，需认证 46 个。前端「接口一览」页面同步加入三条新记录，仍按 12 个展示模块归类；下表编号 1–59 与前端、Controller 对应。

---

## 3. 认证

### 3.1 `POST /api/auth/login` — 账号登录（单机 / 网络模式共用路径）

- **作用**：单机模式校验本地用户名与 BCrypt 密码，签发 HS256 JWT；`APP_NETWORK_ENABLED=true` 时同一路径转为本机认证助手校验「用户名@节点码」与归属节点凭据，成功后由当前节点签发短时本地 JWT（`APP_NETWORK_TOKEN_TTL`，默认 30 分钟）并投影账号；停用账号拒绝登录。返回登录用户档案用于前端初始化。
- **权限**：公开。
- **请求体 `LoginRequest`**：

| 字段 | 类型 | 必填 | 说明 |
| --- | --- | :---: | --- |
| `username` | string | 是 | 单机模式为本地登录名（如 `admin`）；网络模式为网络账号 handle（如 `admin@9eqeyq`，节点码由登录页目录 / 管理员告知，不区分大小写） |
| `password` | string | 是 | 明文密码（仅经 HTTPS 或本机 HTTP 开发通道传输） |

```json
{ "username": "admin", "password": "123456" }
```

- **成功响应 `LoginResponse`**：

| 字段 | 类型 | 说明 |
| --- | --- | --- |
| `accessToken` | string | JWT，放入后续请求的 `Authorization: Bearer ...` |
| `tokenType` | string | 固定 `Bearer` |
| `expiresIn` | number | 令牌剩余有效秒数（默认 28800） |
| `user` | object | `CurrentUserResponse`，字段见 3.2 |

- **失败**：`401 用户名或密码错误`（单机不区分账号不存在与密码错误；网络模式由 agent 校验归属节点并返回统一失败）；`403 账号已停用`（网络模式停用级联到本机投影）；`400` 参数缺失。网络模式首次登录若账号尚未投影，会先尝试同步目录，仍不存在则 `401 网络账号尚未同步到本机，请稍后重试`。
- **网络模式说明**：登录页 `GET /api/network/directory` 只返回可用账号的公开摘要，不返回密码散列；密码仅在登录请求时传给本机后端→本机认证助手，由账号归属节点验证。目录预览卡只填登录名，不填密码。默认单机模式仍使用 8 小时本地令牌与 6 个演示账号。

### 3.2 `GET /api/auth/me` — 当前用户信息

- **作用**：返回令牌对应用户的最新档案、角色、权限码与数据范围；前端据此渲染菜单和按钮。
- **权限**：已登录（任意角色）。
- **响应 `CurrentUserResponse`**：`id`、`username`、`displayName`、`orgId`、`orgName`、`roles[]`（角色编码如 `ADMIN`）、`permissions[]`（权限码，已排序）、`dataScopes[]`（如 `["ALL"]`、`["TEAM_SUBTREE"]` 或 `["SELF"]`）。
- **说明**：登出为前端丢弃本地令牌（无状态 JWT，无服务端登出接口）；如需强制失效可缩短 TTL 或轮换 `APP_JWT_SECRET`。

---

## 4. 组织与用户

账户体系为四层汇报链：**管理员（ADMIN，单独设立）→ 主管（SUPERVISOR）→ 组长（TEAM_LEAD）→ 组员（MEMBER）**。系统**没有自助注册接口**，也不存在「邀请码」或公开注册入口；每一级账号只能由直属上一级登录后创建，创建后即可用所设用户名、密码登录（状态默认 `ACTIVE`）。

### 4.1 `GET /api/orgs/tree` — 组织架构树

- **作用**：返回完整组织树，供归属展示与人员目录使用。`path` 为物化路径（如 `/1/2/3/`）。**注意：数据可见范围与商品下发范围自本版起按汇报链 `sys_user.parent_id` 计算，不再按组织树计算。**
- **权限**：`org:read`。
- **响应**：`OrgNodeResponse[]` 根节点数组，每个节点含 `id`、`parentId`、`name`、`path`、`sortOrder`、`children[]`（同结构递归）。
- **示例**：`总部(1) → 电商事业部(2) → 店铺一组(3) / 店铺二组(4)`。

### 4.2 `GET /api/users` — 查询可见成员

- **作用**：返回当前账号可见的成员摘要（按 `id` 升序，数组不分页）。管理员可见全部成员；主管 / 组长仅可见本人及汇报链下辖成员（用于人员管理页和商品下发接收人选择）；组员无 `user:read` 权限。
- **权限**：`user:read`（ADMIN、SUPERVISOR、TEAM_LEAD）。
- **响应**：`UserSummaryResponse[]`，字段：

| 字段 | 类型 | 说明 |
| --- | --- | --- |
| `id` | number | 成员主键 |
| `username` | string | 登录名（小写） |
| `displayName` | string | 成员姓名 |
| `orgId` / `orgName` | number / string | 所属组织 |
| `status` | enum | `ACTIVE` / `DISABLED` |
| `roles` | string[] | 角色编码（当前每个演示账号一个角色） |
| `parentId` / `parentName` | number\|null / string\|null | 直属上级 ID / 姓名；顶层管理员为 `null` |
| `createdAt` | Instant | 账号创建时间 |

### 4.3 `POST /api/users` — 新增直属下级账号

- **作用**：由拥有 `user:create` 的成员为**自己**添加一个直属下级账号。新账号角色由创建人角色在服务端推导，**不能由请求指定角色、上级或组织**：

| 创建人角色（按优先级判断） | 新账号角色 |
| --- | --- |
| ADMIN | SUPERVISOR（主管） |
| SUPERVISOR | TEAM_LEAD（组长） |
| TEAM_LEAD | MEMBER（组员） |
| 其他（如 MEMBER） | 403 `当前角色不能创建账号`（且组员默认无 `user:create` 权限） |

- **权限**：`user:create`（ADMIN、SUPERVISOR、TEAM_LEAD）。
- **请求体 `CreateUserRequest`**：

| 字段 | 类型 | 必填 | 约束与说明 |
| --- | --- | :---: | --- |
| `username` | string | 是 | 以字母开头，3–32 位，仅字母、数字、下划线、点、短横线；服务端 `trim` 并转小写后查重 |
| `displayName` | string | 是 | 成员姓名，非空白，≤60 字符 |
| `password` | string | 是 | 初始密码 8–64 位，同时包含字母与数字（BCrypt 存储） |

```json
{ "username": "zhangsan", "displayName": "张三", "password": "Welcome2026" }
```

- **服务端行为**：`parentId = 当前登录人 id`；`orgId = 当前登录人 orgId`；`status = ACTIVE`；角色为上一级允许创建的唯一角色；保存后立即可以登录。
- **成功响应**：`UserSummaryResponse`（新成员）。
- **失败**：`400` 字段校验失败（中文提示通过统一响应返回）；`401` 未登录；`403` 缺少权限；`409 用户名已存在`。不存在自助注册接口，`POST /api/auth/register` 未映射，路径不存在时走统一错误响应。

### 4.4 `PATCH /api/users/{id}/status` — 启用 / 停用成员账号

- **作用**：管理员或上级启用 / 停用其管辖范围内的成员。**停用会级联停用该成员的全部下级**；重新启用只启用目标账号，不会自动恢复下级，且必须先保证所有上级为启用状态。
- **权限**：`user:manage`（ADMIN、SUPERVISOR、TEAM_LEAD）。
- **路径参数**：`id`（成员主键）。**请求体 `UpdateUserStatusRequest`**：`{ "status": "DISABLED" }` 或 `{ "status": "ACTIVE" }`（必填）。
- **成功响应**：更新后的目标成员 `UserSummaryResponse`。
- **失败与规则**：

| 场景 | HTTP / message |
| --- | --- |
| 请求体 `status` 缺失或非法枚举 | 400 |
| 目标不存在，或目标不在当前非管理员账号的汇报子树内 | 404 `成员不存在或无权管理` |
| 目标是自己（任意角色） | 409 `不能修改自己的账号状态` |
| 目标是管理员账号（非自己） | 403 `管理员账号不可停用`（管理员账号受保护） |
| 停用：目标为非管理员且受管辖 | 200；目标与其全部下辖成员状态置为 `DISABLED` |
| 启用：任一祖先账号为 `DISABLED` 或不存在 | 409 `上级账号已停用，请先启用上级账号` |
| 启用：上级均为 `ACTIVE` | 200；仅目标恢复 `ACTIVE` |

> 停用后，该成员已签发的 JWT 在下一次请求时因实时加载用户状态而被拒绝（403 `账号已停用`）；其下级同样被级联停用。主管 / 组长只能操作自己汇报链内的成员，不能管理同级或上级。

---

## 5. 平台适配器

### 5.1 `GET /api/platforms` — 已注册平台

- **作用**：列出 `PlatformRegistry` 中实际注册的适配器，以及当前是否处于 mock 模式；前端店铺表单与平台标签据此渲染。
- **权限**：已登录即可（所有内置角色均可访问）。
- **响应**：`PlatformInfoResponse[]`，每项 `code`（`DOUYIN`/`WECHAT`/`KUAISHOU`）、`label`（`抖音小店`/`微信小店`/`快手小店`）、`mockEnabled`（boolean）。
- **说明**：平台商品采集（`fetch`）已在 SPI 预留但**尚未暴露 HTTP 接口**；当前发布/下架仅 mock 成功，不会调用真实开放平台。

---

## 6. 工作概览

### 6.1 `GET /api/dashboard/overview` — 概览统计

- **作用**：首页统计卡片数据。所有计数都先按当前用户的数据范围过滤（店铺、任务按归属人是否在可见汇报链内统计；商品 = 汇报链内成员拥有的商品 **+** 直接下发给当前用户查看的商品，按商品 ID 去重），再按状态计数。
- **权限**：`dashboard:view`。
- **响应 `DashboardOverviewResponse`**：

| 字段 | 类型 | 说明 |
| --- | --- | --- |
| `productCount` | number | 可见商品总数（所有状态） |
| `shopCount` | number | 可见店铺总数（所有状态） |
| `pendingTaskCount` | number | 可见任务中 `PENDING` 数量 |
| `runningTaskCount` | number | `RUNNING` 数量 |
| `successTaskCount` | number | `SUCCESS` 数量 |
| `failedTaskCount` | number | `FAILED` 数量 |
| `generatedAt` | string(ISO Instant) | 统计生成时间 |

---

## 7. 商品仓库

商品对象 `Product` 包含基础信息、JSON 扩展字段与多条 SKU，并在 v0.4.0 增加了上架资料、宣传视频与分平台规格。新建/编辑的归属（`ownerId`/`orgId`）由服务端根据当前登录用户自动设置，请求中不可指定。**注意**：抖音 / 微信 / 快手**官方开放平台的实时榜单 / 实时采集未接入**；v0.7.0 的「热门采集」已改为官方商城主页入口 + 粘贴官方商品网页链接解析（`GET /api/hot-products/portals`、`POST /api/hot-products/resolve-link`，见第 12.3 节），只读公开商品页、不保存商品；`sourcePlatform`/`sourceProductId` 仍为官方采集结果的预留字段。

**可见与可管理（本版新增）**：一个商品对当前用户「可见」当且仅当 `商品归属人 ownerId ∈ 当前用户汇报链（本人 + 全部下级）`，**或** 该商品已被直接下发给当前用户（见第 8 节）。前者返回 `manageable=true`（可编辑 / 删除），后者返回 `distributed=true` 并带 `distributedByName`（来源上级姓名）。上级下发的商品对接收人是**只读**的：可查看、可发布 / 下架到自己的店铺，但不能编辑或删除原商品；商品归属、SKU、删除权仍保留在原创建人（或其上级）。

### 7.1 `GET /api/products` — 分页查询商品

- **作用**：在当前用户可见范围内分页检索商品摘要（汇报链内成员拥有的 + 上级直接下发给本人的；同一商品不重复）。
- **权限**：`product:read`。
- **查询参数**：

| 参数 | 类型 | 必填 | 默认 | 说明 |
| --- | --- | :---: | --- | --- |
| `page` | int | 否 | `0` | 页码，从 0 开始；负数按 0 处理 |
| `size` | int | 否 | `10` | 每页条数，服务端限制 1–100 |
| `keyword` | string | 否 | — | 模糊匹配标题或商品编号（不区分大小写） |
| `status` | enum | 否 | — | `DRAFT` / `READY` / `ARCHIVED` |

- **响应**：`PageResponse<ProductSummaryResponse>`。`items[]` 字段：`id`、`productNo`、`title`（仓库名称）、`listingTitle`（上架名称）、`listingQuantity`（上架数量）、`stockCode`（库存代码）、`stockQuantity`（SKU 库存合计）、`categoryName`、`brand`、`mainImageUrl`、`promoVideoUrl`、`status`、`listingPlatform`（v0.15.0 可选上架目标平台）、`skuCount`、`minPrice`、`maxPrice`、`ownerId`、`ownerName`、`orgId`、`orgName`、`createdAt`、`updatedAt`，以及：

| 字段 | 类型 | 说明 |
| --- | --- | --- |
| `manageable` | boolean | 当前用户是否可管理（编辑 / 删除）：商品归属人在其汇报链内；下发给自己的商品为 `false` |
| `distributed` | boolean | 是否为上级下发给当前用户且本人不可直接管理的商品 |
| `distributedByName` | string\|null | 下发人姓名；仅当 `distributed=true` 时返回，例如 `一组组长` |

### 7.2 `GET /api/products/{id}` — 商品详情

- **作用**：查看单个商品完整信息，供编辑表单与详情展示。
- **权限**：`product:read`；额外要求商品在调用者可见范围内（汇报链内或直接下发给本人），否则 404。
- **路径参数**：`id`（long，商品主键）。
- **响应 `ProductDetailResponse`**：

| 字段 | 类型 | 说明 |
| --- | --- | --- |
| `id` / `productNo` | number / string | 主键 / 业务编号（创建后不可改） |
| `title` | string | 仓库名称（≤255） |
| `listingTitle` | string | 上架名称（≤255，v0.4.0 新增） |
| `listingQuantity` | number\|null | 上架数量（0–99999999，v0.4.0 新增） |
| `stockCode` | string\|null | 商品库存代码（≤128，v0.4.0 新增） |
| `stockQuantity` | number | 聚合库存：该商品全部 SKU 的 `stock` 之和（只读派生字段，v0.4.0 新增） |
| `subtitle` | string\|null | 副标题 |
| `categoryName` / `brand` | string\|null | 分类 / 品牌 |
| `description` | string\|null | 商品描述（TEXT） |
| `mainImageUrl` | string\|null | 主图地址 |
| `promoVideoUrl` | string\|null | 宣传视频地址（上传后的 `/api/media/files/...` 或外部 URL，v0.4.0 新增） |
| `images` | string[] | 图集地址（最多 20 条） |
| `attributes` | object | 扩展属性（JSON，如面料、产地等） |
| `platformSpecs` | object | 分平台规格：`{ "DOUYIN"?: [{"name":"颜色分类","values":["黑色","白色"]}], "WECHAT"?: [...], "KUAISHOU"?: [...] }`；各平台独立配置，用于发布时透传（v0.4.0 新增） |
| `status` | enum | `DRAFT` / `READY` / `ARCHIVED` |
| `listingPlatform` | enum\|null | v0.15.0 上架目标平台：`DOUYIN`/`WECHAT`/`KUAISHOU`；可不选，上架前必须设置。与采集来源独立，不因修改来源而变化 |
| `sourcePlatform` / `sourceProductId` | enum\|null / string\|null | 采集来源（预留，与上架目标无关；选品平台不自动成为上架平台） |
| `skus[]` | array | `ProductSkuResponse`：`id`、`skuCode`、`name`、`price`、`stock`、`attributes` |
| `ownerId` / `ownerName` | number / string | 归属用户 |
| `orgId` / `orgName` | number / string | 归属组织 |
| `version` | number | 乐观锁版本号 |
| `createdAt` / `updatedAt` | Instant | 创建 / 更新时间（UTC） |
| `manageable` | boolean | 是否可编辑 / 删除（同 7.1） |
| `distributed` | boolean | 是否为上级下发给当前用户的只读可发布商品 |
| `distributedByName` | string\|null | 下发人姓名，仅 `distributed=true` 时返回 |
| `wechatInfo` | object\|null | v0.9.0 微信小店专属资料（服务端已移除 `_` 开头的内部缓存键）；字段见 §7.6。普通字段与 SKU 仍保留在各自通用字段中 |

- **失败**：不存在或无权限统一 `404 商品不存在或无权访问`。

### 7.3 `POST /api/products` — 新建商品

- **作用**：创建一个商品及全部 SKU；自动生成业务编号（`P` + UTC `yyyyMMdd` + `-` + 8 位大写十六进制随机串，例如 `P20261221-4E930C6E`）。归属固定为当前用户与其组织；`status` 为空时默认 `DRAFT`。
- **权限**：`product:write`。
- **请求体 `ProductRequest`**：

| 字段 | 类型 | 必填 | 约束与说明 |
| --- | --- | :---: | --- |
| `title` | string | 是 | 仓库名称，非空白，≤255 字符 |
| `listingTitle` | string | 是 | 上架名称，非空白，≤255 字符（v0.4.0 新增） |
| `listingQuantity` | int | 是 | 上架数量，`0–99999999`（v0.4.0 新增） |
| `listingPlatform` | enum\|null | 否 | v0.15.0 上架目标平台：`DOUYIN`/`WECHAT`/`KUAISHOU`；库存/草稿可不传或传 `null`，创建上架任务前必须有值。省略时更新操作保留原值；非法枚举拒绝。独立于 `sourcePlatform` |
| `subtitle` | string\|null | 否 | ≤255 |
| `categoryName` | string\|null | 否 | ≤128 |
| `brand` | string\|null | 否 | ≤128 |
| `description` | string\|null | 否 | ≤10000 |
| `stockCode` | string\|null | 否 | 商品库存代码，≤128（v0.4.0 新增） |
| `mainImageUrl` | string\|null | 否 | ≤1024；可填写外部 URL 或先调用上传接口得到 `/api/media/files/{uuid}.{ext}`，当前不做远程抓取 |
| `promoVideoUrl` | string\|null | 否 | 宣传视频地址，≤1024（v0.4.0 新增） |
| `images` | string[] | 否 | 最多 20 条，每条 ≤1024 |
| `attributes` | object | 否 | 任意键值对，存为 JSON（PostgreSQL `jsonb` / MySQL `json`） |
| `platformSpecs` | object | 否 | 按平台 `DOUYIN`/`WECHAT`/`KUAISHOU` 分组的规格数组 `[{name, values:[...]}]`；不支持其他平台键；每平台最多 5 个维度，维度名非空且 ≤30、不可重复，每个维度 1–20 个非空取值、每值 ≤50 字符；服务端会裁剪空白（v0.4.0 新增） |
| `status` | enum | 否 | `DRAFT`/`READY`/`ARCHIVED`；空 → `DRAFT` |
| `wechatInfo` | object\|null | 否 | v0.9.0 微信小店专属资料，见 §7.6；省略或 `null` 时更新保留原值，新建则为空对象。`_` 开头的键不会对外返回 |
| `skus` | array | 是 | 1–100 条；`ProductSkuRequest` 见下 |

`ProductSkuRequest`：`skuCode`（string，必填，≤64，同一商品内不可重复）、`name`（string，必填，≤255）、`price`（number，必填，≥0，最多 10 位整数 + 2 位小数，写入 `decimal(12,2)`）、`stock`（int，必填，≥0）、`attributes`（object，可空）。`stockQuantity` 只读派生（所有 SKU `stock` 合计），请求中无需传入。`sourcePlatform`/`sourceProductId` 为官方采集预留，不由此接口设置。

```json
{
  "title": "秋季加绒卫衣",
  "listingTitle": "秋季加绒卫衣 新款热销",
  "listingQuantity": 100,
  "subtitle": "秋冬新品",
  "categoryName": "服饰",
  "brand": "示例品牌",
  "description": "商品描述",
  "stockCode": "HOODIE-001",
  "mainImageUrl": "https://example.com/main.jpg",
  "promoVideoUrl": "/api/media/files/8a2f...mp4",
  "images": ["https://example.com/1.jpg"],
  "attributes": { "面料": "棉" },
  "platformSpecs": {
    "DOUYIN": [
      { "name": "颜色分类", "values": ["黑色", "灰色", "白色"] },
      { "name": "尺码", "values": ["M", "L", "XL"] }
    ],
    "KUAISHOU": [
      { "name": "尺码", "values": ["L", "XL"] }
    ]
  },
  "status": "READY",
  "skus": [
    { "skuCode": "HOODIE-M", "name": "M 码 灰色", "price": 159.00, "stock": 100, "attributes": { "颜色": "灰色", "尺码": "M" } }
  ]
}
```

- **成功响应**：`ProductDetailResponse`。
- **失败**：`400` 校验失败、SKU 编码重复等消息。若当前有启用且保存了凭据的微信小店，保存还会推送到微信官方接口；远端拒绝（例如标题 / 图片 / 类目 / SKU 校验错误、token 失败）转换为 `502 Bad Gateway`，消息以「微信小店同步失败：」开头并带微信 errcode / errmsg，本地事务回滚。**多店时不是分布式事务**：若一家已成功而另一家失败，先成功的远端副作用不会自动补偿，重试前应核对远端状态。

### 7.4 `PUT /api/products/{id}` — 编辑商品

- **作用**：整体更新商品基础信息与 SKU 列表，需对商品可管理。对已真实同步过的 WECHAT 店铺会同步编辑：已有真实 `product_id` 且该店当前本地 `ProductListing.status=ON_SALE` 时调用官方 `update` 并携带 `listing=1` 提交审核；其他情况调用 `update` 保存为草稿。更新属于草稿覆盖写，系统保留远端 `sku_id` 映射，未传的旧 SKU 视为删除；SKU 多于 25 个时为微信异步更新。远端审核中（10020047 / 10020049）时服务先撤回审核再重试一次。失败同样返回 `502` 并回滚本地事务；成功不表示微信审核已通过。
- **权限**：`product:write`；商品归属人须在调用者汇报链内，否则：不存在 / 非下发关系 → 404 `商品不存在或无权访问`；属于上级下发商品 → 403 `上级下发的商品仅可查看和发布/下架，不能编辑或删除`。
- **路径参数**：`id`。**请求体**：同 `ProductRequest`。
- **SKU 同步规则**：按 `skuCode` 对齐——已存在的编码原地更新，新编码追加，请求中缺失的旧 SKU 被移除（orphanRemoval）；同一请求内重复 `skuCode` 返回 400。请求中不允许修改 `productNo`、归属、来源字段。
- **响应**：`ProductDetailResponse`。**失败**：400 校验、404 不可见、409 乐观锁冲突等。

### 7.5 `DELETE /api/products/{id}` — 删除商品

- **作用**：删除可管理的商品及其 SKU（JPA 级联 + orphanRemoval）。下发给成员的只是「可见可用」关系，商品仍归原创建人所有；原创建人或其上级删除商品时，相关下发记录随外键级联删除。**v0.9.0 起**，若商品存在真实同步的 WECHAT 上架记录，会先对每个对应已启用微信店铺调用官方 `delete`（审核中先撤回重试；远端商品已不存在 10020052 视为幂等成功）；全部远端删除成功后，才清理该商品本地 `publish_task`、`product_listing` 并删除商品。同步失败返回 `502`，保留本地商品与任务记录。当前多店删除没有补偿事务。
- **权限**：`product:delete`；商品归属人须在调用者汇报链内。上级下发商品不可删除，返回同样 403 提示；其他不可见场景返回 404。
- **路径参数**：`id`。
- **成功响应**：`data: null`。
- **失败**：`404` 不可见 / 不存在（含下发给本人但不可管理的商品）；旧 MOCK / 非真实同步商品若已存在任何发布或下架任务，仍返回 `409 该商品已有发布任务，不能删除；可改为归档`；真实 WECHAT 商品存在 `PENDING` / `RUNNING` 任务时返回 `409 该商品有进行中的发布/下架任务，请等待任务结束后再删除`。同步过的商品无法取得某 WECHAT 店铺凭据时，服务会先拒绝删除并保留本地数据。

### 7.6 微信小店专属资料 `wechatInfo` 与同步语义（v0.9.0 基线，v0.10.0 扩展；v0.13.0 异步 outbox 见 §15）

`wechatInfo` 是自由 JSON 对象，后端保存时只移除以 `_` 开头的内部缓存键；具体字段类型在保存 / 更新或发布任务执行、推送到微信店铺时校验并映射到官方接口。只有「`ShopStatus=ACTIVE` + 平台 `WECHAT` + 已保存加密凭据」的店铺会收到真实官方调用；其余店铺不产生微信商品调用（未配凭据的 WECHAT 仍走旧 MOCK 流程）。未启用任何合规微信店铺时仍可保存 `wechatInfo`，但不会发生远端同步。

| `wechatInfo` 字段 | 类型 | 官方目标字段 / 说明 |
| --- | --- | --- |
| `title` | string | `title`，微信商品标题；未填时回退商品 `listingTitle`。非空且 ≤60 字符；不得只含数字或只含英文 / 非法字符由微信校验 |
| `shortTitle` | string | `short_title`，≤20 字符，可选 |
| `headImages` | string[] | `head_imgs`，主图 3–9 张、不可重复；未填时回退商品 `mainImageUrl` + `images`。每项须为本地 `/api/media/files/<文件名>`、v0.10 的 Goods `/api/goods/files/<folder>/<fileName>` 或已存在的官方 `https://mmecimage.cn/` URL；不支持远程任意外链 / SVG。GIF 原件保留，v0.10 在内存取首帧转 PNG 再上传 |
| `descriptionImages` | string[] | `desc_info.imgs`；按微信接口约定提供详情图（未填时按主图回退规则处理） |
| `desc` | string | `desc_info.desc`；未填时回退商品 `description`，再回退标题 |
| `categoryIds` | string[] | v0.10 支持 1–10 级 `cats_v2` 完整路径（首项到末级叶子），全部为数字；v0.10 起只发 `cats_v2` 不再同时发旧 `cats`。界面用 `/api/wechat/shops/{shopId}/catalog` 的类目树选择；已上线商品不可改一级类目 |
| `attributes` | object (string→string) | `attrs[{attr_key,attr_value}]`；规则驱动表单按实时类目规则填写、校验；多选值用分号 `;`，带单位类型为「数值 单位」 |
| `sourceShopId` | number | v0.10 可选；绑定读取规则 / 模板 / 地址的来源店铺 ID。存在时只同步该账号，避免多店使用私有模板 / 地址 ID 串店；存在其它 WECHAT 真实 listing 时保存被拒并回滚。旧数据为空保留多店兼容行为 |
| `saleAttributes` | object (string→string) | v0.10 可选；类目销售属性默认值。保存同步时合入每个 SKU 的 `sku_attrs`，SKU 自身同名属性优先 |
| `extraServices` | object (string→string) | v0.10 可选；类目 `extra_service_list` 映射到官方 `extra_service`（动态服务名，值非空；数字值转为整数）；固定六项服务仍由既有字段维护 |
| `brandId` | string | `brand_id`，品牌 ID；无品牌用 `2100000000` |
| `skuBarcodes` | object (skuCode→string) | 可选，按 `skuCode` 映射到对应 SKU 的 `bar_code`（≤64） |
| `skuImages` | object (skuCode→URL) | 可选，按 `skuCode` 映射到对应 SKU 的 `thumb_img`；同图片限制（本机媒体上传或官方 URL）；未指定时用首张官方主图 |
| `deliverMethod` | number | `deliver_method`：0 快递、1 无需快递（手机号）、3 无需快递可选发货账号；默认 0 |
| `deliverAcctTypes` | number[] | `deliver_acct_type`：1 微信 openid、2 QQ、3 手机号、4 邮箱；仅 `deliverMethod=3` 时发送，未填默认 `[3]` |
| `freightTemplateId` | string | `express_info.template_id`；`deliverMethod=0` 时参与 `express_info`，缺少时由微信校验拒绝 |
| `weightGrams` | number | `express_info.weight`，单位克；仅 `deliverMethod=0` 时发送 |
| `sevenDayReturn` | number | `extra_service.seven_day_return`，0–3，必发；默认 0（不支持） |
| `freightInsurance` | number | `extra_service.freight_insurance`，0 或 1，必发；默认 0 |
| `damageGuarantee` / `fakeOnePayThree` / `exchangeSupport` / `onsiteInstallation` | boolean | 分别映射 `extra_service.damage_guarantee` / `fake_one_pay_three` / `exchange_support` / `onsite_installation`；仅勾选时发送 `1`（需店铺已开通对应服务） |
| `afterSalesDesc` | string | `aftersale_desc`，保存时裁剪为 ≤500 字符 |
| `limitedPeriodType` / `limitedBuyNum` | number / number | 仅 `limitedPeriodType>0` 且 `limitedBuyNum>0` 时发送 `limited_info{period_type,limited_buy_num}`；周期 0–4 |
| `afterSaleAddressId` | string | 数字地址 ID 映射为 `after_sale_info.after_sale_address_id`；v0.10 可由账号地址下拉选择，仍保留字符串数字格式 |
| `hideInWindow` | number | `hide_in_window`；为 1 时发送，0 不发送 |

`Product.skus` 映射官方 `skus[]`：`skuCode` 作为 `out_sku_id`（新 SKU；≤128）并在真实同步后从 `product/get` 草稿回填官方 `sku_id`（重复更新带 `sku_id`），`price`（元）按 `HALF_UP` 转为分作为 `sale_price`（≤1,000,000,000 分），`stock` → `stock_num`，`attributes` → `sku_attrs[{attr_key,attr_value}]`（v0.10 先合入 `saleAttributes` 默认值），`thumb_img` 取对应 `skuImages` 或首张官方主图。通用字段 `title/listingTitle/...` 及抖音 / 快手 `platformSpecs` 仍按原契约保存。`wechatInfo` 中的官方 `spu_code` 沿用商品 `stockCode`（≤64），未另设字段。**未实现自动枚举 / 规格图裁剪**：类目、属性规则、运费模板、地址可由所选账号实时读取，品牌 ID 仍需运营填写；`stockCode` 超出微信上限等远端错误通过 `502` 明确返回。主图 / 详情图从本机 `app.media.storage-dir` 或 Goods 读取，支持 JPG / JPEG / PNG / BMP / WebP（≤10MB，服务端读宽高并 multipart 上传；GIF 转首帧 PNG）；不支持 SVG 或外站 URL 直接上传。图片仅在同一店铺已映射时复用，官方 URL 不重复上传。

**v0.10 商品头图视频**：通用 `Product.promoVideoUrl` 是唯一视频源，须为本机 `/api/media/files/<file>.mp4` 或 Goods 的 `/api/goods/files/<folder>/<file>.mp4`。同步时调用官方视频上传 init / uploadpart / finish 并轮询 getplayinfo，在 `add/update` 中提交 `head_videos:[{video_url:<临时地址>}]`；不把临时地址写回素材。后端只在 `_uploadedVideosByShop` 保存稳定上传 key 用于后续复用；更新清空视频时显式发空 `video_url`。远端真实商品不可直接与另一账号绑定（见 `sourceShopId`）。以上仅以本地契约桩验收。

---

## 8. 商品下发

上级可以把仓库中自己可见的商品「下发」给汇报链内的下辖成员。下发是一条**授权可见关系**（`product_distribution` 表），**不会复制商品、不会转移归属**：商品仍归原创建人所有，原创建人及其上级仍可编辑、删除、发布；被下发的成员在自己的「商品仓库」中多了一条带「上级下发」标记的商品，可查看并可把它发布 / 下架到**自己的店铺**，但不能编辑或删除原商品。

### 8.1 `POST /api/distributions` — 批量下发商品给下辖成员

- **作用**：把 1–100 个商品下发给 1–100 名下辖成员，按「商品 × 接收人」逐项处理：可下发的保存，不可下发的进入 `skipped[]` 并给出原因，不影响其他组合。
- **权限**：`product:distribute`（ADMIN、SUPERVISOR、TEAM_LEAD；MEMBER 无此权限，返回 403）。内置演示中，ADMIN 可下发给任何非管理员成员；主管、组长可下发给自己的下辖成员（`parentId` 汇报链，任意层级后代均可）。
- **请求体 `DistributionRequest`**：

| 字段 | 类型 | 必填 | 约束与说明 |
| --- | --- | :---: | --- |
| `productIds` | long[] | 是 | 1–100 个商品 ID（`@NotEmpty`、`@Size(max=100)`，服务端去重并忽略 null） |
| `recipientIds` | long[] | 是 | 1–100 个接收成员 ID（同上） |
| `note` | string\|null | 否 | 随下发附言，≤500 字符；仅空白视为无附言 |

```json
{ "productIds": [1], "recipientIds": [4, 7], "note": "请在本周内完成上架" }
```

- **可下发的商品**：对当前用户可见且未归档的商品——即自己 / 下辖成员拥有的商品，或自己收到的下发商品（可继续向下转授权）。不可见 → 每个接收人记一条跳过 `商品不存在或无权访问`；已归档 → `已归档商品不能下发`。
- **合格接收人**：真实存在、不是自己、不是管理员账号、在当前用户下辖范围内（管理员为任意此类成员）、账号 `ACTIVE`。否则按顺序跳过：`成员不存在或不在您的下辖范围内`（不存在 / 自己 / 管理员 / 非下辖）、`成员账号已停用`。
- **无需重复下发**：若接收人已经能直接管理该商品（接收人就是商品归属人，或接收人是归属人的下级）→ 跳过 `成员已可直接管理该商品`；若 (商品, 接收人) 已有下发记录 → 跳过 `该商品已下发给此成员`（数据库唯一键 `(product_id, to_user_id)` 兜底）。
- **成功响应 `DistributionBatchResponse`**：

```json
{
  "created": [
    {
      "id": 2,
      "productId": 1,
      "productTitle": "秋季加绒卫衣",
      "fromUserId": 3,
      "fromUserName": "一组组长",
      "toUserId": 4,
      "toUserName": "一组组员",
      "note": "请在本周内完成上架",
      "createdAt": "2026-12-22T02:00:00.000Z"
    }
  ],
  "skipped": [
    { "productId": 1, "recipientId": 5, "reason": "成员不存在或不在您的下辖范围内" }
  ]
}
```

- `created[]` 字段：`id`、`productId`、`productTitle`、`fromUserId`、`fromUserName`、`toUserId`、`toUserName`、`note`、`createdAt`。`skipped[]` 字段：`productId`、`recipientId`、`reason`。
- **失败（整批拒绝）**：`400` 参数校验失败（如数组为空、超过 100 项、附言超长、字面量 `null` 数组）；过滤掉 null 后两类 ID 任一为空 → `400 请至少选择一个商品和一名接收成员`；`401` 未登录；`403` 缺少 `product:distribute` 权限。
- **生效即时性**：下发保存后立即生效。接收人重新拉取 `GET /api/products` 就能看到该商品（`distributed=true`、`distributedByName=下发人姓名`、`manageable=false`）；其概览 `productCount` 也计入该商品；可直接对它调用 `POST /api/tasks/publish` / `delist`（见 10.2 / 10.3），但 `PUT` / `DELETE` 返回 403。

> 演示数据：初始化与 V2 升级脚本都会把「秋季加绒卫衣」（P-DEMO-0001，归属一组组长）下发给「一组组员」（member），所以 member 登录后在商品仓库能看到自己的「便携保温杯 500ml」与上级下发的「秋季加绒卫衣」共 2 件。

---

## 9. 店铺管理

店铺归属于创建它的用户与组织；`platformShopId` 是开放平台侧店铺标识，当前仅作登记展示，不参与真实 API 请求参数（商品同步使用凭据与微信返回的 `product_id`）。**v0.6.0 起，微信（WECHAT）小店可通过 9.7 的真实 `stable_token` 检测并保存加密凭据**（AES-256-GCM 加密存 `shop_wechat_credential`，只向可管理该店的用户返回脱敏状态，永不回显 AppSecret / access_token）；其它平台的 AppKey/AppSecret/Token 仍未存储。**v0.9.0 起**，ACTIVE 且已保存凭据的 WECHAT 店铺，其商品新建 / 编辑 / 删除和发布 / 下架任务会调用官方商品 API（§7.6、§10.1–10.3，当前仅用本地契约桩验收）；未配凭据的 WECHAT 以及 DOUYIN / KUAISHOU 仍走 mock。店铺可见性 = 汇报链数据范围内的自管店铺 + 上级通过 `shop_distribution` 明确绑定给当前用户的店铺；绑定只增加「查看 + 用于发布/下架」，不转移归属、编辑权或删除权，绑定接收人看不到 `wechatCredential` 且不能调用 9.7（无 `shop:write`）。

### 9.1 `GET /api/shops` — 分页查询店铺

- **作用**：在当前用户可见范围内分页检索店铺。
- **权限**：`shop:read`。
- **查询参数**：`page`（默认 0）、`size`（默认 10，1–100）、`keyword`（模糊匹配名称或平台店铺 ID）、`platform`（`DOUYIN`/`WECHAT`/`KUAISHOU`）、`status`（`ACTIVE`/`DISABLED`）。
- **响应**：`PageResponse<ShopResponse>`。`items[]` 字段：`id`、`name`、`platform`、`platformShopId`、`status`、`remark`、`ownerId`、`ownerName`、`orgId`、`orgName`、`createdAt`、`updatedAt`、`version`、`manageable`、`distributed`、`distributedByName`、`wechatCredential`。其中 `manageable=true` 表示当前用户在汇报链数据范围内、可直接编辑/删除；`distributed=true` 表示当前用户不是店铺归属链内的管理者，仅因上级绑定而可见（只读，可用于发布/下架），`distributedByName` 为下发人显示名（非绑定可见时为 `null`）。若用户已可直接管理，则 `manageable=true`、`distributed=false`。
- **`wechatCredential`（可空）**：仅 `manageable=true` 且 `platform=WECHAT` 的店铺返回对象；其它情况为 `null`。对象字段：`appId`（已配置的 AppID，未配置为 `null`）、`configured`（是否已保存凭据）、`verified`（是否曾通过微信检测）、`apiMode`（固定 `STABLE_TOKEN`）、`verifiedAt`（最近检测成功时间）、`tokenValidUntil`（按 `checkedAt + expires_in` 计算）、`tokenValid`（服务端当前时间是否在有效期内）。**对象不包含 AppSecret、access_token 或密文**。未配置凭据时返回 `{appId:null, configured:false, verified:false, apiMode:"STABLE_TOKEN", verifiedAt:null, tokenValidUntil:null, tokenValid:false}`。

### 9.2 `GET /api/shops/{id}` — 店铺详情

- **作用**：查看单个店铺信息（自管店铺或绑定给当前用户的店铺）。
- **权限**：`shop:read`；需处于数据范围内或已被绑定给当前用户，否则 `404 店铺不存在或无权访问`（不暴露存在性）。
- **路径参数**：`id`。**响应**：`ShopResponse`（字段同 9.1）。

### 9.3 `POST /api/shops` — 新建店铺

- **作用**：登记一个待对接的平台店铺；归属自动设为当前用户与其组织；`status` 为空默认 `ACTIVE`。
- **权限**：`shop:write`（仅 ADMIN、SUPERVISOR）。
- **请求体 `ShopRequest`**：

| 字段 | 类型 | 必填 | 约束与说明 |
| --- | --- | :---: | --- |
| `name` | string | 是 | 非空白，≤120 |
| `platform` | enum | 是 | `DOUYIN` / `WECHAT` / `KUAISHOU` |
| `platformShopId` | string\|null | 否 | ≤128；同一平台下非空值必须唯一 |
| `status` | enum | 否 | `ACTIVE` / `DISABLED`；空 → `ACTIVE` |
| `remark` | string\|null | 否 | ≤500 |
| `wechatCredential` | object\|null | 否 | 仅 `platform=WECHAT` 时可提交；`{appId, appSecret, forceRefresh?}`，字段与校验见 9.7。非微信平台携带时忽略（且会清除该店已有微信凭据） |

- **响应**：`ShopResponse`。**失败**：400 参数校验 / 微信凭据格式或检测失败（`message` 含微信 errmsg、errcode 与处理建议，不创建店铺、不保存凭据）；409 平台店铺 ID 重复。
- **微信凭据行为**：首次接入必须同时填写合法 `appId` + `appSecret`；服务端先被调用微信 `stable_token` 检测，只有成功拿到 `access_token` 才在同一事务中创建店铺并把 AppSecret / access_token 加密保存。检测失败则整个新建请求失败且不落库。未传 `wechatCredential` 仍可正常创建微信店铺，但只作为登记档案，API 状态为未配置。

### 9.4 `PUT /api/shops/{id}` — 编辑店铺

- **作用**：更新可直接管理的店铺的名称、平台店铺 ID、状态、备注，以及可选地配置 / 刷新微信稳定版接口凭据。
- **权限**：`shop:write`；需在汇报链数据范围内，否则 404。上级绑定来的只读店铺即使操作者角色原本有 `shop:write`（如收到管理员下发店铺的主管）也不可编辑，返回 `403 上级下发的店铺仅可查看并用于发布/下架，不能编辑或删除`。
- **请求体**：同 `ShopRequest`（`wechatCredential` 可选）。
- **约束**：若该店铺已存在任何任务，则不允许修改 `platform`（返回 `409 该店铺已有发布任务，不能修改所属平台`），以免历史任务平台与店铺不一致；`platformShopId` 仍保持平台内唯一（排除自身，重复时返回 409）。
- **微信凭据更新规则**（`platform=WECHAT`）：
  - 不传 `wechatCredential` 或三项皆空/`forceRefresh=false`：不动已有凭据；改名称/备注等普通字段不会把密文解密后重发微信。
  - 已有凭据时仅填新的合法 `appSecret`：用已保存的 `appId` + 新 secret 重新检测；成功才替换密文和 token；失败返回 400 且原店铺、原凭据保持不变。
  - 已有凭据时只回传 `appId`、`appSecret` 留空且 `forceRefresh=false`：视为沿用已保存凭据；若要强制刷新，设 `forceRefresh=true` 且留空 secret，服务端解密已存 secret 向微信发起 `force_refresh=true`。
  - 已有凭据时更换 `appId` 必须同时填写新的 `appSecret`，否则 400 `更换 appid 时必须同时填写新的 secret`。
  - 把店铺切换为非微信平台会自动删除已有微信凭据。
  - 检测失败返回 400（如 `微信接口检测未通过：<errmsg>（<errcode>）；<处理建议>`），原店铺及凭据不变。
- **响应**：`ShopResponse`（含新的 `wechatCredential` 脱敏状态）。

### 9.5 `DELETE /api/shops/{id}` — 删除店铺

- **作用**：删除一个未发生业务的店铺。
- **权限**：`shop:write`；需在汇报链数据范围内，否则 404；上级绑定的只读店铺返回 `403 上级下发的店铺仅可查看并用于发布/下架，不能编辑或删除`。
- **约束**：当店铺存在发布任务或商品上下架记录时返回 `409 该店铺已有发布任务或商品记录，不能删除；可改为停用`（保留审计链路，建议改为 `status=DISABLED` 停用）。
- **响应**：`data: null`。

### 9.6 `POST /api/shop-distributions` — 批量下发店铺给下辖成员（绑定）

- **作用**：上级把对自己可见的店铺绑定给下辖成员，使其可在「店铺管理」中查看，并在自己有权发布/下架商品时选为目标店铺。与商品下发同属**只增不夺权**：店铺归属（`ownerId` / `orgId`）不变，下发不复制店铺、不改变现有任务或上架记录；不会自动撤销旧绑定。本版本**没有撤销/收回绑定接口**。
- **权限**：`shop:distribute`（ADMIN、SUPERVISOR、TEAM_LEAD；MEMBER 调用返回 403 `没有权限执行此操作`）。
- **请求体 `ShopDistributionRequest`**：

| 字段 | 类型 | 必填 | 约束与说明 |
| --- | --- | :---: | --- |
| `shopIds` | long[] | 是 | 非空，最多 100 项；服务端过滤 `null` 并去重 |
| `recipientIds` | long[] | 是 | 非空，最多 100 项；服务端过滤 `null` 并去重 |
| `note` | string\|null | 否 | 下发说明，≤500 字符；首尾空白会 trim，空白字符串存 `null` |

```json
{
  "shopIds": [1],
  "recipientIds": [4],
  "note": "请用该店铺上架商品"
}
```

- **处理规则**：每个 `shopId × recipientId` 组合独立判断，失败的组合进入 `skipped`，不影响其他组合；有效组合插入 `shop_distribution(shop_id, from_user_id, to_user_id, note)` 并进入 `created`。同一事务内完成；`(shop_id, to_user_id)` 唯一，先查重再插入。
- **请求级失败**：空/非法参数、选项超过上限 → 400；缺少权限 → 403。
- **逐项 `skipped.reason`**：

| 场景 | `reason` |
| --- | --- |
| 店铺不存在，或既不在操作者的汇报链数据范围也未被绑定给操作者 | `店铺不存在或无权访问` |
| 接收人不存在、是自己、是 ADMIN，或不在操作者下辖范围内 | `成员不存在或不在您的下辖范围内` |
| 接收成员账号非 `ACTIVE` | `成员账号已停用` |
| 接收人已是店铺 owner，或是店铺 owner 的下级（本就可直接管理该店铺） | `成员已可直接管理该店铺` |
| 同一店铺已绑定给该成员（重复下发） | `该店铺已下发给此成员` |

- **成功响应 `ShopDistributionBatchResponse`**（HTTP 200，`code=0`）：

```json
{
  "created": [
    {
      "id": 1,
      "shopId": 1,
      "shopName": "抖店·一组旗舰店",
      "fromUserId": 3,
      "fromUserName": "一组组长",
      "toUserId": 4,
      "toUserName": "一组组员",
      "note": "请用该店铺上架商品",
      "createdAt": "2026-12-22T12:07:30Z"
    }
  ],
  "skipped": [
    { "shopId": 1, "recipientId": 4, "reason": "该店铺已下发给此成员" }
  ]
}
```

- **相关读取接口变化**：`GET /api/shops`、`GET /api/shops/{id}` 对绑定接收人返回该店铺并标 `manageable=false`、`distributed=true`、`distributedByName=<下发人显示名>`；`POST /api/tasks/publish`、`POST /api/tasks/delist` 接受绑定给当前用户的店铺作为目标。绑定不授予 `shop:write`，也不允许接收人再次编辑或删除原店铺。
- **响应字段**：`created[]` = `id`、`shopId`、`shopName`、`fromUserId`、`fromUserName`、`toUserId`、`toUserName`、`note`、`createdAt`；`skipped[]` = `shopId`、`recipientId`、`reason`。

### 9.7 `POST /api/shops/wechat-credential/check` — 检测微信小店稳定版凭据

- **作用**：用候选 AppID、AppSecret 真实调用微信官方 **获取稳定版接口调用凭据** 接口（`POST https://api.weixin.qq.com/cgi-bin/stable_token`，可配置 `app.wechat.stable-token-url`）并返回检测结果，用于「店铺管理」编辑微信小店时的「检测凭据」按钮。**该接口只验证，不保存任何店铺或凭据，不写数据库。**
- **权限**：`shop:write`（ADMIN、SUPERVISOR）。未登录 401；其他角色（TEAM_LEAD、MEMBER）403。
- **注意**：此接口不需要店铺 ID，也不存在单独的 `PUT/DELETE /api/shops/{id}/wechat-credential` 接口；保存凭据必须走 9.3 / 9.4 的 `wechatCredential` 字段。
- **请求体 `WeChatCredentialRequest`**：

| 字段 | 类型 | 必填 | 说明 |
| --- | --- | :---: | --- |
| `appId` | string | 是 | 微信小店 AppID；去首尾空白后须匹配 `^wx[0-9A-Za-z]{16}$`（`wx` + 16 位字母或数字） |
| `appSecret` | string | 是 | 微信小店 AppSecret；去首尾空白后须为 32 位十六进制（`[0-9A-Fa-f]{32}`，微信通常给 32 位小写 hex） |
| `forceRefresh` | boolean | 否 | 是否向微信传 `force_refresh:true`；默认 `false`（普通模式）。注意微信对强制刷新有每日次数限制，非必要不要勾选 |

- **发往微信的请求**：`Content-Type: application/json`，body 精确为：

```json
{ "grant_type": "client_credential", "appid": "wx0123456789abcdef", "secret": "你的AppSecret", "force_refresh": false }
```

- **服务端校验与错误**：缺失 `appId` 或 `appSecret` → HTTP 400 `请同时填写 appid 与 secret`；格式不合法 → HTTP 400 `appid 格式不正确：应为 wx 开头的 18 位字符（wx + 16 位字母或数字）` / `secret 格式不正确：应为 32 位十六进制字符`，均不会请求微信。
- **成功响应**：HTTP 200，`code=0`，`data` 是 `WeChatTokenCheckResponse`：

```json
{
  "success": true,
  "message": "检测通过：微信官方已签发稳定版 access_token（仅保存在服务端）",
  "errCode": null,
  "errMsg": null,
  "solution": null,
  "expiresIn": 7200,
  "checkedAt": "2026-12-22T12:20:00Z",
  "tokenValidUntil": "2026-12-22T14:20:00Z",
  "endpoint": "https://api.weixin.qq.com/cgi-bin/stable_token",
  "apiMode": "STABLE_TOKEN"
}
```

- **响应字段**：`success`（检测是否通过）、`message`（中文消息）、`errCode`（微信 errcode 或客户端错误码，成功为 `null`）、`errMsg`（微信 errmsg 或错误说明）、`solution`（针对常见微信错误码的处理建议）、`expiresIn`（微信 `expires_in` 秒）、`checkedAt`（本次检测时间）、`tokenValidUntil`（`checkedAt + expires_in`，未通过为 `null`）、`endpoint`（实际调用的 URL）、`apiMode`（固定 `STABLE_TOKEN`）。**响应仅含检测元数据，不包含 AppID、AppSecret、access_token 或任何密文。**
- **检测业务失败**：微信返回非零 `errcode`（含 HTTP 非 2xx 且 body 带 errcode）、网络超时、非 JSON、缺少 `access_token` 或 `expires_in<=0` 等情况下，服务端记录错误分类；`/check` 仍返回 HTTP 200 的上述结构但 `success=false`、`errCode/errMsg` 给出原因（如 `40125` = AppSecret 不正确、`40013` = AppID 不合法、`40164` = 出口 IP 不在白名单、`45009` = 每日调用上限、`45011` = 频率限制；网络错误 `NETWORK_ERROR`，HTTP 无 errcode 时 `HTTP_<状态码>`，非法响应 `INVALID_RESPONSE`）。前端据此显示失败面板与建议；应修复后重试，而不是认为已保存。
- **处理建议（`solution`）包含**：-1 微信系统繁忙稍后重试；40002 grant_type 错误；40013 AppID 不合法；40125 AppSecret 不正确；40164 当前服务器出口 IP 不在白名单；41002/41004 缺少 appid/secret；43002 仅支持 POST；45009 每日上限；45011 调用过于频繁；89503 需管理员确认；89506/89507 当前 IP 被管理员拒绝（分别 24 小时 / 1 小时后重试）。其它错误码 `solution=null`，保留微信原始 `errmsg`。
- **安全与部署注意**：AppSecret 与微信签发的 access_token 只在后端内存中使用；保存时两者都 AES-256-GCM 加密写入 `shop_wechat_credential`（`APP_WECHAT_CREDENTIAL_KEY` 派生密钥，生产必须替换默认开发 key，轮换 key 后需重新保存各店凭据）。出口服务器 IP 必须能访问 `api.weixin.qq.com` 并加入微信小店后台 IP 白名单；接口失败不得回显请求体/密钥到日志。微信每日调用配额有限，本模板无自动刷新定时器，仅在检测 / 保存 / 强制刷新时真实请求微信；`tokenValid` 仅为其时间判断，不代表发布时会自动使用。

---

## 10. 发布任务

### 10.1 异步执行模型（重要）

1. `POST /api/tasks/publish`（或 `/delist`）只做校验并在同一数据库事务内写入 `PENDING` 任务，立即返回 `created[]` / `skipped[]`，**不会等待平台调用**。
2. 后端 `PublishTaskWorker` 定时轮询到期任务（默认每 2 秒，应用启动延迟 5 秒，每批 10 条；均可在 `application.yml` 配置），逐条调用 `PublishTaskProcessor.process(id)`。
3. Processor 在短事务内认领任务（`PENDING → RUNNING`，`attempts + 1`，写入 `startedAt`），快照含 `wechatInfo`，随后通过 `PlatformRegistry` 调用适配器 `publish()`/`delist()`。**MOCK 及抖音 / 快手**的调用在事务外；**真实 WECHAT** 分支委托 `WeChatProductSyncService`：`publishTask`（`@Transactional`）负责官方 `add/update`、`listing` 与映射落库；`delistTask` 无外层事务，调用官方 `delisting` 后保存状态。官方 HTTP 调用失败会抛 `PlatformApiException`，本地上架 / 下架状态不应视为成功。
4. 成功后新事务：任务置 `SUCCESS`、写入 `platformProductId`/`resultMessage`/`finishedAt`；若为上架则 upsert `ProductListing` 为 `ON_SALE`，若为下架则将其置为 `OFF_SALE`。对真实 WECHAT，上架成功仅表示 `listing=1` 已提交，**本地 `ON_SALE` 不等于微信审核通过或线上在售**；实际以微信审核 / 状态为准。
5. 失败时：记录错误摘要；若 `attempts < maxAttempts` 则回到 `PENDING`，`nextRunAt = now + retryBackoffSeconds × attempts`（默认 5 秒线性退避，最大 3 次尝试）；达到上限则 `FAILED`。
6. 仅 `FAILED` 状态可由有权限的用户调用 `POST /api/tasks/{id}/retry` 人工重置后重新排队。
7. 前端有进行中任务时建议轮询任务列表；本模板前端任务页约每 4 秒刷新一次。

### 10.2 `POST /api/tasks/publish` — 创建上架发布任务

- **作用**：为一个商品在多个目标店铺批量创建上架任务。商品可以是当前用户可管理的（自己 / 下辖成员拥有），也可以是上级下发给当前用户的；目标店铺可以是当前用户汇报链数据范围内的自管店铺，**也可以是上级绑定给当前用户的店铺**（发布仅要求当前用户自身拥有 `product:publish`，不要求拥有该店铺的编辑权）。
- **权限**：`product:publish`。
- **请求体 `PublishTargetRequest`**：

| 字段 | 类型 | 必填 | 说明 |
| --- | --- | :---: | --- |
| `productId` | long | 是 | 当前用户可见（汇报链内所有或直接下发给本人）且非 `ARCHIVED`、至少有一个 SKU 的商品 |
| `shopIds` | long[] | 是 | 1–50 个；自动去重并保序，重复 ID 只处理一次 |

```json
{ "productId": 1, "shopIds": [1, 2, 3] }
```

- **前置校验（整个请求失败）**：参数非法 → 400；商品不存在/不可见 → 404；商品 `ARCHIVED` → `400 已归档商品不能创建发布或下架任务`；无 SKU → 400；v0.15.0 起 `PUBLISH` 商品 `listingPlatform=null` → `400 商品尚未选择上架平台，请先编辑商品并在「上架平台」中选择目标平台，再创建发布任务`。DELIST 下架不要求该字段。
- **逐店处理（不满足的店铺进入 `skipped`，不影响其他店铺）**：
  1. `PUBLISH` 时店铺平台与商品 `listingPlatform` 不一致 → `"上架平台不一致：商品选择的是「<目标平台标签>」，该店铺属于「<店铺平台标签>」"`；只在对应平台的店铺创建任务。平台字段与采集来源 `sourcePlatform` 无关。
  2. 店铺不存在、不在调用者汇报链数据范围且未绑定给调用者 → `skipped.reason = "店铺不存在或无权访问"`。
  3. 店铺 `DISABLED` → `"店铺已停用"`。
  4. 该商品在该店铺存在 `PENDING`/`RUNNING` 任务 → 跳过并带 `existingTaskId`：同类型 `"该商品在该店铺已有进行中的同类型任务"`；不同类型 `"该商品在该店铺有进行中的其他任务"`。**这是防重复提交 / 幂等保护。**
  5. 店铺当日（UTC 自然日）`PUBLISH`+`DELIST` 任务总数已达 `app.publish.daily-limit-per-shop`（默认 100）→ 抛出 `429`，整个事务回滚（本批不会留下任何任务）。
- **成功响应 `TaskBatchResponse`**：

```json
{
  "created": [ { "id": 10, "taskNo": "T20261221134949-6AA32EAA", "type": "PUBLISH", "status": "PENDING", "productId": 1, "productTitle": "秋季加绒卫衣", "shopId": 4, "shopName": "抖店·一组组员店", "platform": "DOUYIN", "attempts": 0, "maxAttempts": 3, "nextRunAt": "2026-12-21T13:49:49.123Z", "ownerId": 3, "orgId": 3, "createdAt": "2026-12-21T13:49:49.123Z", "version": 0 } ],
  "skipped": [ { "shopId": 2, "reason": "店铺已停用", "existingTaskId": null } ]
}
```

`TaskResponse` 完整字段：`id`、`taskNo`、`type`、`status`、`productId`、`productTitle`、`shopId`、`shopName`、`platform`、`platformProductId`、`resultMessage`、`attempts`、`maxAttempts`、`nextRunAt`、`startedAt`、`finishedAt`、`ownerId`、`ownerName`、`orgId`、`orgName`、`createdAt`、`updatedAt`、`version`。

- **执行结果**：mock 模式下 `resultMessage="模拟发布成功"`，`platformProductId="MOCK-<PLATFORM>-<shopId>-<productNo>"`，如 `MOCK-DOUYIN-4-P20261221-4E930C6E`。若商品为**目标店铺所属平台**配置了非空 `platformSpecs`（例如发布到 DOUYIN 店铺且配置了 DOUYIN 规格），mock 发布成功消息会追加 `（已应用<平台标签>规格：<维度名、…>）`，例如 `模拟发布成功（已应用抖音小店规格：颜色分类、尺码）`，用于验证分平台规格已随发布命令传给适配器；没有对应平台规格时消息保持 `模拟发布成功`。下架（`DELIST`）不追加规格说明。
- **真实微信小店执行结果（v0.9.0）**：目标店铺为 ACTIVE + 已保存凭据的 WECHAT 时，上架任务调用 `WeChatProductSyncService.publishTask`：按 §7.6 准备并上传商品图片；尚无真实 `platformProductId` 时 `add` 商品（`listing=1`），已有真实 ID 则 `update` 并带 `listing=1` 重新提交审核（若审核中先撤回并重试）；随后 `product/get` 回填官方 SKU ID → 写回 `ProductListing.skuMap`（`out_sku_id → sku_id`）。成功时 `platformProductId` 是微信返回的 `product_id`，`resultMessage` 为「已写入微信小店草稿并提交上架审核（listing=1），审核结果以微信小店后台为准。」；`ProductListing.status=ON_SALE`、`lastSyncAction=ADD_LISTING` 或 `UPDATE_LISTING`、`lastSyncedAt` 更新。若远端请求失败，Processor 进入正常失败 / 退避重试流程；25 SKU 以上的微信异步规则仍以官方为准。旧 MOCK / 无凭据 / 非 WECHAT 店铺沿用原行为。

### 10.3 `POST /api/tasks/delist` — 创建下架任务

- **作用**：对一个商品在多个店铺批量创建下架任务；只有这些店铺当前存在 `ON_SALE` 的上架记录时才会创建。
- **权限**：`product:publish`。
- **请求体**：同 `PublishTargetRequest`（`productId` + `shopIds`）。
- **额外规则**：目标店铺同样包含「自管 + 上级绑定给当前用户」；除上架任务的全部逐店校验（可见、启用、防重、配额）外，若该商品在该店铺没有 `ON_SALE` 列表记录（或缺少平台商品 ID）→ `skipped.reason = "商品未在该店铺上架"`。任务创建时会把列表记录中的 `platformProductId` 写入任务的 `platformProductId` 作为下架目标；成功后将列表记录置为 `OFF_SALE`。`status` 为 `ARCHIVED` 的商品不允许下架。
- **真实微信小店下架（v0.9.0）**：对 ACTIVE + 已保存凭据的 WECHAT 店铺，适配器调用 `WeChatProductSyncService.delistTask` → 官方 `delisting`。若收到审核中错误（10020047 / 10020049），先调用官方撤回审核接口后重试一次；若返回 10020065（商品已下架）视为幂等成功。成功后本地 `ProductListing.status=OFF_SALE`、`lastSyncAction=DELISTING`、`lastSyncedAt` 更新，任务结果说明来自微信官方。失败按任务重试规则处理；不改变旧 mock 行为。
- **成功响应**：`TaskBatchResponse`（同 10.2）。mock 模式下 `resultMessage="模拟下架成功"`，`platformProductId` 沿用上架时返回的模拟 ID；下架不追加规格说明。

### 10.4 `GET /api/tasks` — 分页查询任务

- **作用**：在当前用户可见范围内分页查询上架/下架任务及执行结果；前端任务中心与概览使用。
- **权限**：`task:read`。
- **查询参数**：`page`（默认 0）、`size`（默认 10，1–100）、`status`（`PENDING`/`RUNNING`/`SUCCESS`/`FAILED`）、`type`（`PUBLISH`/`DELIST`）。
- **响应**：`PageResponse<TaskResponse>`（按 `id` 倒序）。

### 10.5 `GET /api/tasks/{id}` — 任务详情

- **作用**：查看单个任务的状态、尝试次数、平台商品 ID、结果消息及各阶段时间戳，用于轮询执行进度。
- **权限**：`task:read`；任务需在数据范围内，否则 `404 任务不存在或无权访问`。
- **路径参数**：`id`。**响应**：`TaskResponse`。

### 10.6 `POST /api/tasks/{id}/retry` — 重试失败任务

- **作用**：将 `FAILED` 任务人工重新排队。
- **权限**：`task:retry`；任务需在数据范围内，否则 404。
- **路径参数**：`id`；无请求体。
- **状态流转**：仅 `FAILED` 可调用，其他状态返回 `409 只有失败的任务可以重试`。重置：`status=PENDING`、`attempts=0`、`nextRunAt=now`，清空 `resultMessage`、`platformProductId`、`startedAt`、`finishedAt`；`maxAttempts` 保持原值；随后由 Worker 自动重新执行。
- **响应**：`TaskResponse`。

---

## 11. 系统端点（Spring Boot Actuator / springdoc）

| 方法 | 路径 | 作用 | 鉴权 |
| --- | --- | --- | --- |
| GET | `/actuator/health` | 健康检查（数据库、磁盘等探针摘要）；返回 `{"status":"UP",...}`。供容器与启动脚本探测 | 公开 |
| GET | `/actuator/info` | 应用元信息（`info.app.name/version/description`） | 公开 |
| GET | `/v3/api-docs` | springdoc 生成的 OpenAPI 3 文档 JSON，可导入 Postman/Apifox 生成集合 | 公开 |
| GET | `/swagger-ui/index.html` | 交互式 Swagger UI 页面；`/swagger-ui.html` 会重定向到它。点 Authorize 填 `accessToken` 即可在线调试 | 公开 |

> 其它 Actuator 端点未暴露。`app` 配置中 `management.endpoints.web.exposure.include=health,info`。

---

## 12. 素材与媒体与热门采集

本组接口服务于商品资料编辑：上传的主图 / 图集 / 宣传视频 URL 会写入商品的 `mainImageUrl` / `images` / `promoVideoUrl` 字段；AI 生成结果与官方商城链接解析结果也需要人工确认后才通过 `POST/PUT /api/products` 保存，不会直接写入商品。本组共 7 个端点：4 个需登录并具备 `product:write`（上传、AI 生成、官方商城入口、解析官方商品链接），3 个为公开只读资源（读取已上传素材、演示图片、演示视频）。

### 12.1 `POST /api/media/upload` — 上传商品图片或视频

- **作用**：以 `multipart/form-data` 上传单个本地图片 / 视频到服务端媒体库（默认本地目录 `APP_MEDIA_STORAGE_DIR=./data/uploads`，容器内为持久卷 `/app/data/uploads`），返回可直接引用的站内 URL 与元信息。
- **权限**：`product:write`（管理员 / 主管 / 组长 / 组员均可用）。
- **请求**：`multipart/form-data`，文件字段名 **`file`**。示例：

```bash
curl -X POST "http://localhost:8088/api/media/upload" \
  -H "Authorization: Bearer $TOKEN" \
  -F "file=@./hoodie.png"
```

- **支持范围**：

| 类型 | 允许扩展名 | 默认大小上限 | Content-Type 示例 |
| --- | --- | --- | --- |
| 图片 | `jpg` / `jpeg` / `png` / `webp` / `gif` | 10 MB（`APP_MEDIA_MAX_IMAGE_BYTES=10485760`） | `image/png` |
| 视频 | `mp4` / `webm` | 200 MB（`APP_MEDIA_MAX_VIDEO_BYTES=209715200`） | `video/mp4` |

- **校验**：文件为空 / 缺少 `file` 字段 / 扩展名不允许 → `400`；声明的 Content-Type 与扩展名类别不符 → `400 文件类型与扩展名不匹配`；**还会校验文件头魔数**（PNG/JPEG/GIF/WebP、MP4 `ftyp`、WebM EBML），扩展名伪装成合法类型但内容不符 → `400 文件内容与扩展名不匹配，请上传真实的图片或视频文件`；超出大小上限 → `413`（不会读取整个文件）。不接受 SVG 上传（仅 AI DEMO 服务端生成的 SVG 可通过只读资源访问）。
- **成功响应 `MediaUploadResponse`**：

```json
{
  "url": "/api/media/files/a6e133a6-6d9a-4a55-b0f7-6b74f8be65f2.png",
  "fileName": "a6e133a6-6d9a-4a55-b0f7-6b74f8be65f2.png",
  "originalName": "示例主图.png",
  "mediaType": "IMAGE",
  "size": 142233,
  "contentType": "image/png"
}
```

`mediaType` 为 `IMAGE` / `VIDEO`；保存文件名为服务端生成的随机 UUID + 小写扩展名，原文件名仅回显，不参与磁盘路径。上传成功不会自动绑定商品——前端会把 `url` 填入表单，保存商品时才持久化。

### 12.2 `POST /api/media/ai/generate` — AI 生成商品素材

- **作用**：按自然语言提示生成主图 / 宣传片，适合作为商品表单的“AI 生图 / AI 工坊”入口。**默认零配置为 DEMO 模式**（内置 SVG 海报或内置演示短片）。
- **权限**：`product:write`。
- **请求体 `AiGenerateRequest`**：

| 字段 | 类型 | 必填 | 约束与说明 |
| --- | --- | :---: | --- |
| `kind` | enum | 是 | `IMAGE` 生成图片 / `VIDEO` 生成视频 |
| `prompt` | string | 是 | 画面描述，非空白，≤600 字符 |
| `style` | string\|null | 否 | 视觉风格补充，≤100 字符 |
| `aspectRatio` | string\|null | 否 | `1:1`（默认）/ `3:4` / `16:9`；其他值返回 `400 画面比例仅支持 1:1、3:4 或 16:9` |

```json
{ "kind": "IMAGE", "prompt": "秋冬新品主图：柔和棚拍光线，突出卫衣质感与保暖卖点", "style": "极简高级", "aspectRatio": "1:1" }
```

- **响应 `AiGenerateResponse`**：`url`（可直接填入图片/视频字段）、`fileName`、`kind`、`provider`（`DEMO` 或 `OPENAI_COMPATIBLE`）、`prompt`、`aspectRatio`、`message`（中文结果说明）。
- **图片**：
  - 未配置 `APP_AI_API_KEY` → `DEMO`：服务端按提示词与风格确定性地生成 SVG 海报（`1:1` → 1200×1200；`3:4` → 900×1200；`16:9` → 1200×675），保存到媒体库并返回 `/api/media/files/{uuid}.svg`；`message` 明确标注为内置演示模式、非真实模型输出。
  - 已配置 `APP_AI_API_KEY` → `OPENAI_COMPATIBLE`：调用 `POST {APP_AI_BASE_URL}/images/generations`（默认 `https://api.openai.com/v1`），请求体 `{model, prompt, n:1, size}`（风格会拼接进 prompt，size 默认 `APP_AI_IMAGE_SIZE=1024x1024`，模型默认 `APP_AI_IMAGE_MODEL=gpt-image-1`，超时 `APP_AI_TIMEOUT_SECONDS` 默认 90 秒），读取 `data[0].b64_json` 解码为 PNG 并保存；若上游失败或未返回 `b64_json` → `502`（`AI 图片生成服务调用失败，请检查模型配置或稍后重试` / `AI 图片生成服务未返回 b64_json 图片数据`）。
- **视频**：当前无论是否配置密钥均返回内置演示短片 `/api/media/demo/video`，`provider=DEMO`、`fileName=demo-promo.webm`，`message` 说明真实视频生成服务为预留扩展。该接口不发起真实视频模型调用。
- **失败**：`400` 参数校验（例如缺少 `kind`、`prompt` 为空、比例非法）；`401` 未登录；`403` 无 `product:write`；`502` 上游 AI 故障。

### 12.3 官方商城选品：公开链接解析（v0.7.0 基线）与关键词查找（v0.11.0）

> **v0.7.0 变更**：旧 `GET /api/hot-products`（关键词搜索热度榜、OKDATA / normalized 实时源、DEMO 回退）已在代码、前端接口一览和文档中移除。当前流程是：**打开对应官方商城主页 → 用户自行搜索并进入商品详情 → 复制商品网址（或整段分享文案）→ 后端解析官方公开商品页面 → 人工核对后应用到新建商品表单**。解析只读公开页面，不登录平台账号、不携带 Cookie、不调用私有接口、不生成热度/销量/排名，也不自动保存商品。完整说明与三平台边界见 [HOT_RANKING.md](./HOT_RANKING.md)。
>
> **v0.11.0 扩展**：在采集弹窗中新增「关键词查找」模式，快手小店、拼多多可选择关键词直接查询、跨页多选并批量带入新建商品表单；原有公开链接解析与单件编辑素材带入保持可用。关键词查找使用 §12.3.3 的官方开放平台适配，不抓取商城网页搜索结果，不会在凭据缺失时返回拼凑的演示数据。

#### 12.3.1 `GET /api/hot-products/portals` — 官方商城主页入口

- **作用**：返回三平台官方商城主页的展示入口，供前端卡片点击在新标签打开；由用户自行在官网搜索并复制商品链接，系统不代理搜索请求、不提供热销榜单。
- **权限**：`product:write`（未登录 401，无权限 403）。
- **路径参数 / 查询参数**：无。
- **响应 `HotPortal[]`**：

| platform | platformLabel | title | homeUrl |
| --- | --- | --- | --- |
| `DOUYIN` | 抖音小店 | 抖音商城 | `https://www.douyin.com/` |
| `WECHAT` | 微信小店 | 微信小店 | `https://store.weixin.qq.com/shop` |
| `KUAISHOU` | 快手小店 | 快手小店 | `https://www.kwaixiaodian.com/` |

每个对象还含 `description`（使用引导）。前端 `HotCollectDialog.vue` 同时展示三张卡片，当前选中平台高亮，并与下方解析输入框的平台提示保持一致；卡片用 `target="_blank" rel="noopener noreferrer"` 打开主页。

#### 12.3.2 `POST /api/hot-products/resolve-link` — 解析官方商品网页链接 / 分享文案

- **作用**：从用户粘贴的浏览器地址、App 分享链接或整段分享文案中提取第一个官方商品链接，由后端获取并解析该官方公开商品页，返回可映射到新建或编辑商品表单的草稿字段。v0.10 还会把页面公开的主图 / 详情图 / 视频下载到项目根 `Goods/<独立目录>/` 并返回本地可访问地址。**不落库、不修改商品数据。**
- **权限**：`product:write`。
- **请求体 `HotLinkRequest`**：

| 字段 | 类型 | 必填 | 约束与说明 |
| --- | --- | :---: | --- |
| `url` | string | 是 | 商品网页链接，或包含链接的整段分享文案；≤4000 字符。后端提取第一个 `http(s)://` 链接（开头是无 scheme 的官方地址则自动补 `https://`），去掉末尾常见中英文标点；提取后的链接须 ≤2000 字符。只接受 `http` / `https`。 |

```json
{ "url": "【商品分享】我推荐… https://store.weixin.qq.com/shop/a/<商品公开标识> 复制链接打开" }
```

- **成功响应 `HotLinkProduct`**（统一外层 `ApiResponse`，`data` 如下）：

| 字段 | 类型 | 说明 |
| --- | --- | --- |
| `platform` / `platformLabel` | enum / string | 由链接官方域名判定：`DOUYIN` 抖音小店 / `WECHAT` 微信小店 / `KUAISHOU` 快手小店；前端当前选中平台不改变解析结果归属 |
| `provider` | string | 固定 `官方商城公开商品页` |
| `dataSource` | string | 固定 `OFFICIAL_LINK`（不是热榜的 LIVE / DEMO） |
| `sourceUrl` | string | 实际解析的官方页面 URL |
| `externalId` | string\|null | 页面公开数据中的商品标识（微信公开数据存在时返回） |
| `title` / `listingTitle` | string | 公开商品标题；前端分别作为仓库名称 / 上架名称初始值，可修改 |
| `shopName` / `brand` / `categoryName` / `description` | string\|null | 页面公开时返回；未展示为 `null` |
| `price` | number\|null | 仅当页面 JSON-LD 等明确公开价格时返回数字；未公开展示为 `null`（不编造为 0） |
| `mainImageUrl` / `detailImages` | string\|null / string[] | 公开主图 / 图集 URL（绝对地址或站内可转绝对）；不生成不存在的图片。v0.10 优先保留解析到的页面公开远程值，本地下载结果见 `assets` |
| `videoUrls` | string[] | v0.10：页面公开的图片 / 视频直链（视频最多 5 个候选）；不在页面公开的数据不猜测 |
| `attributes` | object | 公开附加属性（如 `微信小店商品标识`）；没有时为 `{}` |
| `warnings` | string[] | 人工核实提示；例如未公开价格、规格 / 库存需上架前核对 |
| `resolvedAt` | ISO-8601 Instant | 后端完成解析的时间（UTC） |
| `goodsFolder` | string\|null | v0.10：实际下载到 Goods 时返回独立目录名 `标题安全片段_短哈希`；不是用户输入路径 |
| `assets` | array | v0.10：成功下载的本地素材，每项含 `kind`(IMAGE/VIDEO)、`role`(MAIN/DETAIL/VIDEO)、`fileName`、`relativePath`、`url`(`/api/goods/files/...`)、`sourceUrl`、`sizeBytes` |
| `downloadWarnings` | string[] | v0.10：某个素材无法下载、类型 / 大小不符、无公开可下载素材等中文提示；单项失败不使已成功解析的页面整体失败 |

> 响应**不再包含** `keyword`、`provider=DEMO`、`realtime`、`degraded`、`fallbackReason`、热度 / 排名 / 销量、`specGroups`、`skus`、`stockQuantity` 或视频占位字段。前端把标题、主图、品牌、分类、描述、属性、公开价格及已下载本地素材映射进商品表单；v0.10 编辑态「采集链接素材」只更新媒体与公开基本信息，保留既有标题 / SKU / 属性。至少 3 张微信主图和 SKU 必填等仍由运营补齐并确认，保存前校验。

- **允许的官方域名（仅域名点边界后缀匹配，含任意子域）**：

| 平台 | 允许域名 |
| --- | --- |
| 抖音 | `douyin.com`、`jinritemai.com` |
| 微信 | `store.weixin.qq.com` |
| 快手 | `kwaixiaodian.com`、`kwaishop.com`、`kuaishou.com` |

- **安全与抓取边界**：只接受默认端口或 80/443，拒绝 `user:pass@`、无 host、非官方域名 / 伪造后缀；DNS 解析后拒绝回环、私网、链路本地、CGNAT、组播、保留、IPv6 ULA / IPv4-mapped 内网地址（SSRF 防护）。使用 JDK `HttpClient`，不自动跟随重定向，手动最多跟随 `app.hot.max-redirects=3` 次且每跳重新校验域名 / 平台一致性 / 端口 / 公网地址；超时默认 8 秒、响应体上限 2 MB；只解析 HTML（空响应 / 非 HTML 返回 422），不发送 Cookie / Authorization。`app.hot.allow-private-hosts=true` **仅供自动化测试访问本地夹具，生产必须为 false**。DNS rebinding 理论残余风险及生产出站白名单建议见 [HOT_RANKING.md](./HOT_RANKING.md)。
- **解析来源与限制**：
  - **微信小店**：读取官方公开商品页内嵌公开数据（`window.data` 的 `resp` / `productInfo` / `posterImageUrl` 等）以及通用 `schema.org` JSON-LD（`Product` / `Offer`）、Open Graph、`<title>` / meta。v0.10 还会在 `window.data` 中按媒体字段递归收集主图 / 图集 / 视频，并解析 HTML `<img>` / `<video>` 的地址；跳过明显头像 / 图标 / 二维码等字段，视频值只接受直链。已用真实公开商品页联调过标题、店铺与封面；**该分享页实际只公开了海报一张，不等于所有商品详情页都会公开全套详情图 / 视频**。若需要登录 / 验证码 / 客户端渲染，不绕过登录，返回不完整或明确的 422；价格 / 规格 / 库存未公开时仍为空并提示。
  - **抖音 / 快手**：仅允许官方域名，走公开 meta / JSON-LD 等通用路径与平台可解析结构；若页面需要登录 / 验证码 / 客户端渲染或没有公开商品字段，返回 `422` 明确失败，不猜测、不绕过。**抖音、快手的真实商品页未做外网联调**，具体可解析范围以目标页面公开数据为准。
- **错误响应**：

| HTTP | 场景 / 示例 |
| --- | --- |
| `400` | 空请求、无链接、文案 / 链接超长、格式错、危险 scheme、非官方域名、伪造域名、userinfo、非标准端口、内网 / 保留地址、跨平台重定向：如「仅支持抖音商城、微信小店、快手小店的官方商品网页链接，当前域名不在官方范围内。」「商品链接指向内网或保留地址，已拒绝访问。」 |
| `401` / `403` | 未登录 / 缺少 `product:write` |
| `413` | 官方页面超过 2 MB：「官方页面内容过大，无法解析。请粘贴具体商品详情页链接。」 |
| `422` | 页面 404 / 410、非 HTML、空页面、已下架 / 无效商品、无可用公开字段或仅泛化标题：「该链接返回的不是官方商品网页，无法解析。请复制商品详情页的网址。」等 |
| `502` | 连接 / DNS 失败、重定向过多或无效、上游其他非 2xx：「无法访问官方商城页面，请检查网络或稍后重试。」 |
| `504` | 读取官方页面超时：「读取官方商城页面超时，请稍后重试。」 |

- **合规边界**：只读取官方公开展示的信息；商品真实性、价格、库存、规格、素材与经营资质须在上架前人工核对；不复制来源站受限素材用于再分发。旧实时榜单接口与本接口无关，`OKDATA_API_KEY` 等旧配置已不再读取。

#### 12.3.3 v0.11.0 快手小店 / 拼多多关键词查找与批量采集

> 两个端点均为 `POST` JSON、需 `product:write`（401 / 403）。**凭据、签名与 access_token 仅存在服务端**，不进入请求、响应、前端包或错误提示；未配置时返回明确 `400`，不发起伪造请求。当前版本用自写本地 HTTP 契约桩验证，未使用真实快手 / 拼多多商家凭据完成线上验收；真实可用性与字段受开放平台应用权限、授权和版本变化约束。

##### `POST /api/hot-products/search` — 按关键词分页查找候选

- **请求 `HotSearchRequest`**：

| 字段 | 类型 | 必填 | 说明 |
| --- | --- | :---: | --- |
| `keyword` | string | 是 | 去除首尾空白后的搜索关键词，长度 1–80；不可为空 |
| `platform` | string | 是 | `KUAISHOU`（快手小店）或 `PINDUODUO`（拼多多）；其他值返回 `400 仅支持快手小店或拼多多关键词查找` |
| `pageSize` | integer | 否 | 默认 `app.hot-search.default-page-size=20`，允许 1–50（请求 DTO 上限；服务还受配置的 `max-page-size` 限制） |
| `searchId` | string | 翻页时是 | 首次搜索不传；下一页同时携带本会话 `searchId` 与 `nextPageToken` |
| `pageToken` | string | 翻页时是 | 不透明游标，原样回传；不能自行构造页码或跨会话使用 |

```json
{ "platform": "KUAISHOU", "keyword": "卫衣", "pageSize": 20 }
```

- **响应 `ApiResponse<HotSearchResponse>`**：

| 字段 | 类型 | 说明 |
| --- | --- | --- |
| `searchId` | string | 随机 UUID 的不透明会话标识，仅用于后续翻页和 `search/collect` |
| `platform` / `keyword` | string | 本次搜索归一化后的平台与关键词 |
| `items` | `HotSearchItem[]` | 本次页返回的候选；同会话以 `externalId` 去重 |
| `nextPageToken` | string\|null | 继续加载时原样回传给 `search` 的 `pageToken`；无更多时为 `null` |
| `hasMore` | boolean | 是否还可继续加载（平台未返回下一页游标、商品已满或上游返回空页时为 `false`） |
| `total` | integer\|null | 平台公开的匹配总数提示；不保证等于可翻页取得数量，缺失为 `null` |
| `warnings` | string[] | 如「本页未返回新的有效商品，可继续加载下一页。」「本次搜索会话最多保留 N 件商品，请缩小关键词范围或重新搜索。」 |
| `fetchedAt` | ISO-8601 Instant | 后端返回时间（UTC） |

- **`HotSearchItem` 候选字段**：`platform`（`KUAISHOU` / `PINDUODUO`，本接口不改变店铺/发布的 `PlatformType` 枚举）、`platformLabel`、`provider`（「快手小店开放平台」/「拼多多开放平台」）、`dataSource`（「官方开放平台关键词搜索」）、`sourceUrl`（**v0.13.1**：快手为 `https://www.kwaixiaodian.com/`，拼多多为用户指定的 `https://mobile.yangkeduo.com/portal.html?page_id=10002_1798110694639_mhv3fwa564&is_back=1&bsch_is_search_mall=&bsch_show_active_page=`；是展示来源入口，并非该件商品详情地址。v0.12 通用主页、v0.11 详情形态为历史）、`externalId`（字符串，避免 64 位数字在前端丢精度）、`title`、`listingTitle`、`shopName`、`brand`、`categoryName`、`description`、`price`（元）、`originalPrice`（元\|null）、`commissionRate`（百分数）、`commissionAmount`（元\|null，按已知价格与费率估算）、`salesTip`（字符串）、`mainImageUrl`、`detailImages[]`、`videoUrls[]`、`attributes{}`、`warnings[]`、`resolvedAt`、`goodsFolder`（搜索阶段 `null`）、`assets[]`（搜索阶段 `[]`）、`downloadWarnings[]`（搜索阶段 `[]`）。金额统一使用 `BigDecimal`，分→元保留两位；费率由平台千分比换算为百分数（例如 `1500` → `15`）。
- **分页与会话生命周期**：
  - 首次请求（`searchId`、`pageToken` 均为空）向平台查询并创建内存会话；最多保留 `app.hot-search.max-sessions=50` 个，超限按最近最少访问逐出；每个会话最多 `app.hot-search.max-items-per-session=200` 件候选，达到上限后 `hasMore=false` 并 warning。会话 TTL 默认 1800 秒（不少于 60 秒）；每次成功搜索/采集更新访问时间。
  - 翻页必须同时提供 `searchId`、`pageToken`，否则 `400 搜索会话参数不完整`；会话不存在或过期 → `410 搜索会话已过期或不存在，请重新搜索`；平台或关键词与会话不一致、游标不是下一有效页 → `400`。翻页结果按 `externalId` 去重，只将新条目加入会话；平台/关键词/请求边界不能跨会话绕过。
  - **会话仅保存在当前后端实例内存中，不写数据库、不跨重启、不做多实例共享；不同用户之间没有额外的会话所有权绑定，UUID 本身是不可枚举的能力标识。** 返回候选不会自动创建商品或发布，只供随后人工勾选和保存素材。
  - 搜索阶段只映射平台实际返回的媒体 URL；若只返回一张主图，不声称包含完整详情图或视频。图片/视频下载和本地素材目录仅在 `search/collect` 阶段发生。

###### 快手小店适配（官方开放平台签名，GET）

- **默认地址**：`{APP_KUAISHOU_BASE_URL:https://openapi.kwaixiaodian.com}/open/distribution/cps/kwaimoney/selection/item/list`，HTTP GET；对应开放接口 `open.distribution.cps.kwaimoney.selection.item.list`（CPS 快手币精选商品列表）。
- **签名参数（URL query）**：`appkey`、`access_token`、`signMethod`（`MD5` 默认 / `HMAC_SHA256`）、`timestamp`（毫秒）、`version=1`、`method`、`param`、`sign`。业务 `param` 是按键名字典序排序的 JSON 字符串（`TreeMap` 序列化，当前为 `keyword`、`pageSize`、`planType`，翻页时追加平台上页返回的 `pageIndex` 游标）。签名串严格使用实际发送的同一 `param`：`access_token=…&appkey=…&method=…&param=<JSON>&signMethod=…&timestamp=…&version=1&signSecret=…`；`MD5` 为小写 hex，`HMAC_SHA256` 使用 `signSecret` 为 key 计算后 Base64。`signSecret` 是开放平台应用签名密钥，不是 appSecret，也不是浏览器端参数。
- **成功 / 错误判定**：HTTP 2xx 且 JSON；`result` 为数字/字符串 `"1"` 视为成功（某些响应没有 `result` 但有 `data` 对象）；否则整理 `error_msg` / `error_code`、`sub_msg` / `sub_code` 或 `msg` / `code` 返回中文错误。`data.itemList` 是当前页；`data.pageIndex` 是**下一页游标**，不是当前页码。
- **字段映射**：`goodsId` → 字符串 `externalId`；`goodsTitle`、`goodsDesc`、`mallName`（回退 `mallFullName`）、`brandName`、`categoryName`；`zkGoodsPrice` 优先为 `price`，否则 `goodsPrice`，两者单位均为分；较高的 `goodsPrice` 可作为 `originalPrice`；`promotionRate` 千分比→`commissionRate`%，`promotionAmount` 分→`commissionAmount` 元，缺失时以售价×费率估算；`salesTip` 转字符串。`mainImageUrl=goodsImageUrl`；当前列表若提供 `goodsGalleryUrls` 等实际字段才作为 `detailImages`，视频字段同理；商品属性可保留 `goodsId`、`mallId`、`categoryId`、`goodsType`、`distributionApi` 等。**v0.12.0** `sourceUrl` 为商城主页 `https://www.kwaixiaodian.com/`（v0.11 曾为 `/zone/goods/detail?goodsId=…` 历史标识链接）；商品 ID 保留在 `externalId` / `attributes.goodsId`，主页不保证直接展示该商品。列表接口通常只给一张商品主图，脚本/文档不假定列表有全部详情图或视频。
- **凭据配置**：须同时提供 `APP_KUAISHOU_APP_KEY`、`APP_KUAISHOU_SIGN_SECRET`、`APP_KUAISHOU_ACCESS_TOKEN`；缺少时 `400 尚未配置快手小店开放平台关键词搜索凭据，请在服务端 .env 配置 APP_KUAISHOU_APP_KEY、APP_KUAISHOU_SIGN_SECRET、APP_KUAISHOU_ACCESS_TOKEN 后重启`。`APP_KUAISHOU_SIGN_METHOD` 默认 `MD5`（其他非法值配置错误）；`APP_KUAISHOU_PLAN_TYPE` 默认 `1`（合法计划类型以平台为准，配置 ≤0 拒绝）。access_token 需由应用方按开放平台 OAuth/授权流程获取并在过期后更新；本系统不代办授权、不把密钥返回前端或写入日志。

###### 拼多多适配（多多进宝商品搜索，POST 表单）

- **默认地址**：`POST {APP_PINDUODUO_BASE_URL:https://gw-api.pinduoduo.com/api/router}`，`Content-Type: application/x-www-form-urlencoded; charset=UTF-8`；`type=pdd.ddk.goods.search`（多多进宝商品搜索）。
- **公共参数与签名**：`client_id`、`type`、`timestamp`（Unix **秒**）、`data_type=JSON`、可选 `access_token`、业务 `keyword`、`page`、`page_size`、可选 `list_id`，以及 `sign`。将所有已发送参数（不含 `sign`，也不发送 `client_secret`）按 ASCII 键升序拼为 `client_secret + Σ(key + value) + client_secret` 后取 MD5 大写 32 位 hex。`client_secret` 仅服务端使用。
- **分页游标**：服务端把 `page → listId` 编码为 URL-safe 无填充 Base64 的 `不透明 pageToken`（如 `<page>|<listId>` 的内部表示仅为实现细节，调用方不得解析或自造）；首次不传 `list_id`，后续请求自动解出下一页入参。非法游标返回 `400 拼多多分页标识无效，请重新搜索`。请求 `page_size` 为当前服务允许的 1–50；下一页带上前页响应 `list_id`。是否还有下一页根据响应非空、本次条数、`total_count`（若有）和平台 `list_id` 判断，不虚构额外页。
- **响应映射**：成功根对象 `goods_search_response{goods_list[],list_id,search_id,total_count}`；根 `error_response{error_code,error_msg,sub_code,sub_msg}` 或非 2xx 转为明确 `502 拼多多商品搜索失败…`（不暴露签名 URL 或密钥）。`goods_id`（64 位数字会转为字符串 `externalId`）、`goods_sign` 可保留为属性；`goods_name`→标题，`goods_desc`、`mall_name`→店铺，`brand_name`、`category_name`、`sales_tip`（回退 `side_sales_tip`，字符串化）。`min_group_price` / `group_price` → 分→元 `price`，`min_normal_price` → `originalPrice`（大于售价时）；`promotion_rate` 千分比→百分数，`commissionAmount=price×rate/100` 取两位估算。`goods_image_url`（回退 `goods_thumbnail_url`）→主图；`goods_gallery_urls` 去重→`detailImages`；实际返回的 `video_urls` →`videoUrls`（最多5）。**v0.13.1** `sourceUrl` 为用户指定门户 `https://mobile.yangkeduo.com/portal.html?page_id=10002_1798110694639_mhv3fwa564&is_back=1&bsch_is_search_mall=&bsch_show_active_page=`（v0.12 曾为通用主页 `https://mobile.yangkeduo.com/`，v0.11 曾为 `/goods.html?goods_id=…` 历史标识链接）；商品 ID 保留在 `externalId` / `attributes.goodsId`。Goods 目录以兼容旧目录的内部来源身份参与哈希，不使用对外门户 URL，因此不同商品不会共用目录。只保留真实返回字段，不伪造图集/销量/库存。门户匿名访问是推荐流，搜索会跳登录，不用于抓取搜索结果。
- **凭据配置**：`APP_PINDUODUO_CLIENT_ID`、`APP_PINDUODUO_CLIENT_SECRET` 必填；可选 `APP_PINDUODUO_ACCESS_TOKEN`（平台/接口权限要求授权时提供）。缺少必填项返回 `400 尚未配置拼多多开放平台关键词搜索凭据，请在服务端 .env 配置 APP_PINDUODUO_CLIENT_ID、APP_PINDUODUO_CLIENT_SECRET（及平台要求的 APP_PINDUODUO_ACCESS_TOKEN）后重启`。拼多多仅作为采集来源，不会加入商品 `PlatformType` 发布/店铺枚举；带入表单时 `sourcePlatform=null`。

##### `POST /api/hot-products/search/collect` — 批量保存所选素材到 Goods

- **请求 `HotSearchCollectRequest`**：

| 字段 | 类型 | 必填 | 约束 |
| --- | --- | :---: | --- |
| `searchId` | string | 是 | 仍有效的搜索会话 |
| `platform` | string | 是 | 必须与该会话平台一致（`KUAISHOU` / `PINDUODUO`） |
| `externalIds` | string[] | 是 | 1–30 个，每项非空 ≤128；去除空白、去重后仍须非空且不超过 `app.hot-search.max-selected-items=30` |

```json
{ "searchId": "上述响应中的 searchId", "platform": "KUAISHOU", "externalIds": ["100001", "100003"] }
```

- **校验与下载**：所有 ID 必须存在于会话已经返回的候选中；任一未知/已逐出 ID 整批 `400 所选商品已不在本次搜索结果中，请重新搜索后再采集：<id>`，此时不开始下载任何项。接口不接受客户端传入的图片/视频 URL，只使用缓存候选的平台字段，避免将搜索端点当成任意 URL 抓取器。对每个所选候选调用与公开链接解析相同的 Goods 素材下载器，按**内部来源身份**哈希生成独立目录（`Goods/<标题安全片段_身份短哈希>/`），返回更新后的 `HotSearchItem`（`goodsFolder`、`assets[]`、`downloadWarnings[]`）。v0.12.0 起对外主页 `sourceUrl` 不参与目录身份，同主页的不同商品 ID 不会混用目录；内部身份沿用 v0.11 历史格式以复用已有目录，不拼成用户可点击链接，也不由前端指定。
- **幂等与部分失败**：已有素材的候选项复用、不重复下载；图片和视频分别按实际类型/大小校验。某个 URL 失败只在对应项 `downloadWarnings` 记录中文原因，其他项仍可成功。`app.goods.download-enabled=false` 时不下载、`goodsFolder=null`、`assets=[]`，附 warning「当前服务已关闭素材下载，未生成 Goods 文件夹；已保留平台图片地址并可在表单中按需补充。」。下载安全性（SSRF/私网、重定向、超时、大小、落盘命名、公开只读访问）见 §12.9 与 §17.4；生产不会开启私网逃逸。
- **响应与错误**：成功 `ApiResponse<HotSearchItem[]>`，顺序同请求去重后的 ID；会话过期/不存在 `410`，平台不匹配、未知 ID、非法参数 `400`，未登录 `401`、无 `product:write` `403`。批量采集只写 Goods 与本机会话，不创建商品、不提交微信、不调用任何发布适配器；后续仍由运营在各新建商品表单中核对并手动保存。
- **前端批量语义（v0.11）**：关键词面板保留跨页已勾选，最多 30 件，加载更多去重；批量采集成功后关闭选品弹窗，把所选候选带入新建商品表单队列（首件立即预填，保存后自动显示下一件；可跳过、退出批次，已保存商品保留）。每件仍经过现有通用 SKU、微信必选类目/属性/图片等前端与后端校验，不自动猜测缺失类目、库存或价格。编辑既有商品时提示关键词批量只用于新建，不覆盖当前规格；编辑态仍可打开公开链接采集并按 v0.10 规则只更新当前宣传素材。拼多多候选带入时来源标为拼多多采集且 `sourcePlatform=null`，微信等平台账号规则仍由运营在表单选择填写；快手候选 `sourcePlatform=KUAISHOU`（其发布适配器仍为既有 MOCK，不等于已真实发布到快手）。

### 12.8 v0.10 微信小店账号资料接口（`/api/wechat`）

> 全部需 `product:write`。只用当前用户数据范围内的 WECHAT 店铺；不存在 / 不可见按 404，不支持非 WECHAT、停用或未保存凭据的账号（400 / 404 明确说明）。凭据只由后端用于换 token，不返回给浏览器。**读取账号全部资料会调用若干官方接口，不是本地数据库缓存；上游失败时按能力降级 warnings，类目读取失败或账号不可用则返回明确 4xx / 502。**

#### `GET /api/wechat/shops`

- 返回 `ShopOption[]`：`id`、`name`、`platformShopId`、`status`、`active`、`configured`（该店已有保存的稳定版凭据）。未配置或停用的店可列出供说明，但前端禁用选择。

#### `GET /api/wechat/shops/{shopId}/catalog`

- 上游：`POST /shop/ec/category/all`（类目优先 `cats_v2`，否则 `cats` 并 warning）；`/channels/ec/merchant/getfreighttemplatelist`（offset 0 / limit 100）逐个取 `/getfreighttemplatedetail`；`/channels/ec/merchant/address/list` 逐个取 `/get`；`/channels/ec/product/list/get` 最多读取 2 页 × 30 个已有商品，逐个 `/get`（`data_type=2`）收集去重非空 `product.aftersale_desc`。读取截止 / 超出上限给出 warning。
- 返回：`shopId`、`shopName`、`configured=true`、`categories[{id,name,parentId,level,path,leaf}]`、`freightTemplates[{id,name,detail}]`、`addresses[{id,name,detail}]`、`afterSalesContents[]`、`warnings[]`、`fetchedAt`。
- `detail` 由联系人 / 电话 / 地址片段拼成展示文本，仅返回给有权限的当前用户；凭据、AppSecret、access_token 不返回。售后地址选项来自账号地址簿（不声称是官方单独售后模板）；售后说明来自账号已有商品文本，可编辑后保存到当前商品。

#### `POST /api/wechat/shops/{shopId}/category-rule`

- 请求体：`{ "categoryId": "101234", "brandId": "2100000000" }`；`categoryId` 必填、`brandId` 可选，都须为数字（字符串或数字接受，不合法返回 400，不发起上游请求）。
- 上游：`POST /shop/ec/category/getcategoryproductrule`，发送 `{cat_id:<number>, release_mode:0 [, brand_id:<number>]}`。
- 返回：`{shopId,categoryId,categoryName,productAttributes[],saleAttributes[],extraServices[],warnings[]}`。
- 属性 `{name,type,rawType,hint,appendAllowed,options[],required,requiredWhen}`：`type` 归一化为 `single_select / multi_select / integer / decimal / text`；`rawType` 保留 `type_v2` 原值（`integer_unit` / `decimal4_unit` 的单位列表在 `options`，提交格式「数值 单位」）。`required=true` 对应规则必填；`requiredWhen` 为数组的数组：外层 OR，内层全部条件 AND；条件 `{field:key|value|title,operator:contains|not_contains|regex,keywords[]}`。不能满足 / 解析的条件只给 warning 并按选填展示，不假称完整校验。`extraServices[]` 为 `{name,type:select_one|integer,options[]}`。灰度 `new_attr_list` 非空仅 warning，当前仍走旧 `attrs`。
- 完整字段与限制见架构文档 §17。

### 12.9 `GET /api/goods/files/{folder}/{fileName}` — 读取 Goods 下载素材

- **作用**：公开只读返回下载到项目 `Goods` 根目录的采集素材。根目录由 `APP_GOODS_STORAGE_DIR` 配置（默认相对后端工作目录 `../Goods`，即默认启动后的项目根 `Goods/`）；并非数据库数据。
- **权限**：公开访问（图片 / 视频标签匿名 GET）；不接受客户指定路径，只有服务端生成且通过路径穿越校验的两段路径可访问。不存在 / 非法目录 / 文件名返回 404。
- **下载校验**：源 URL 仅 http(s)、拒绝 userinfo 与私网 / 本机 / 非标准端口（仅 `app.goods.allow-private-hosts=true` 测试时可访问本地夹具）；手动跟随最多 `app.goods.max-redirects=3`，每跳重验；拒绝 HTML / JSON，核对文件头必须与预期图片 / 视频一致，限制 30MB 图 / 300MB 视频（可调），单个下载失败仅 `downloadWarnings`。按来源链接短哈希分目录并清理本目录旧生成文件，不覆盖用户其它文件。

### 12.4 `GET /api/media/files/{fileName}` — 读取已上传 / 生成的素材

- **作用**：公开只读地返回媒体库中的文件（商品主图、详情图、上传视频、AI 生成的图片），用于 `<img>` / `<video>` 标签直接引用；支持 HTTP `Range` 请求以便浏览器拖动视频进度。
- **权限**：公开访问。浏览器媒体标签不会自动附带 `Authorization`，因此该 GET 不要求登录；文件名是随机 UUID（含扩展名），不可枚举、不暴露用户原始文件名。
- **路径参数**：`fileName`（保存后的 UUID 文件名）。响应为二进制文件流（`Content-Type` 按扩展名，如 `image/png`、`video/mp4`、`image/svg+xml`）；`Cache-Control: public, max-age=2592000`（30 天）。不存在 → `404`。
- **生产建议**：公开媒体读取不经过登录，局域网部署请保留 Nginx 的 IP 白名单，必要时将媒体放到对象存储 / 私有 CDN 并使用签名 URL。上传目录为持久卷（Docker `ms_media`），重建镜像不丢文件。

### 12.5 `GET /api/media/demo/{theme}/{variant}` — 演示素材图片（SVG）

- **作用**：公开的 DEMO 演示海报，由服务端按主题 / 变体实时生成 UTF-8 SVG，供种子商品及 AI 演示图片直接引用，**不包含任何业务数据**。v0.7.0 的官方商城链接解析不再使用演示海报或任何模拟商品字段。
- **权限**：公开访问。
- **路径参数**：`theme`、`variant` 均须匹配 `[a-z0-9_-]{1,64}`（如 `theme=hot-douyin`、`variant=0` 或 `main`）；不合法 → `404 演示素材不存在`。
- **响应**：`Content-Type: image/svg+xml;charset=UTF-8`；`Cache-Control: public, max-age=604800`（7 天）。

### 12.6 `GET /api/media/demo/video` — 演示短视频（WebM）

- **作用**：公开的内置演示短片（打包在 `backend/src/main/resources/static/media/demo-promo.webm`），用于 DEMO 模式下 AI 生成视频的结果示例；不调用真实视频生成服务，也不再用于热榜候选。
- **权限**：公开访问。响应 `Content-Type: video/webm`，`Cache-Control: public, max-age=604800`（7 天）；资源缺失 → `404 演示视频尚未安装`。

### 12.7 相关配置与部署提示

| 配置（`application.yml` 的 `app.*`） | 环境变量 | 默认值 | 说明 |
| --- | --- | --- | --- |
| `app.media.storage-dir` | `APP_MEDIA_STORAGE_DIR` | `./data/uploads` | 本地媒体库目录；容器内为 `/app/data/uploads`，挂载 `ms_media` 命名卷 |
| `app.media.max-image-bytes` | `APP_MEDIA_MAX_IMAGE_BYTES` | `10485760` | 单张图片上限（字节） |
| `app.media.max-video-bytes` | `APP_MEDIA_MAX_VIDEO_BYTES` | `209715200` | 单个视频上限（字节） |
| `app.ai.api-key` | `APP_AI_API_KEY` | 空（DEMO） | 配置后图片生成走 OpenAI 兼容真实模型；视频仍是 DEMO |
| `app.ai.base-url` | `APP_AI_BASE_URL` | `https://api.openai.com/v1` | OpenAI 兼容 API 基址 |
| `app.ai.image-model` / `image-size` | `APP_AI_IMAGE_MODEL` / `APP_AI_IMAGE_SIZE` | `gpt-image-1` / `1024x1024` | 图片模型与输出尺寸 |
| `app.ai.timeout-seconds` | `APP_AI_TIMEOUT_SECONDS` | `90` | 图片生成读取超时 |
| `app.hot.timeout-seconds` | `APP_HOT_TIMEOUT_SECONDS` | `8` | 抓取官方商城页面时 JDK `HttpClient` 的连接 / 请求超时（秒，最小 1） |
| `app.hot.max-redirects` | `APP_HOT_MAX_REDIRECTS` | `3` | 手动跟随重定向的最大次数；每跳重新校验官方域名、平台一致性与公网地址 |
| `app.hot.max-response-bytes` | `APP_HOT_MAX_RESPONSE_BYTES` | `2097152` | 官方页面响应体上限（字节，默认 2 MB）；超出返回 413 |
| `app.hot.allow-private-hosts` | `APP_HOT_ALLOW_PRIVATE_HOSTS` | `false` | 仅自动化测试访问本地 HTTP 夹具的逃逸开关；**生产必须为 `false`** |
| `app.hot-search.timeout-seconds` | `APP_HOT_SEARCH_TIMEOUT_SECONDS` | `15` | 调用快手 / 拼多多开放平台搜索接口的连接及请求超时（秒，最小 1） |
| `app.hot-search.max-response-bytes` | `APP_HOT_SEARCH_MAX_RESPONSE_BYTES` | `4194304` | 单个开放平台搜索响应体上限（4 MB）；超出返回 502 |
| `app.hot-search.session-ttl-seconds` / `max-sessions` / `max-items-per-session` | `APP_HOT_SEARCH_SESSION_TTL_SECONDS` / `..._MAX_SESSIONS` / `..._MAX_ITEMS` | `1800` / `50` / `200` | 关键词搜索会话空闲有效期（至少 60 秒）、并发保留会话数、每会话最多候选；重启清空 |
| `app.hot-search.max-selected-items` / `default-page-size` / `max-page-size` | `APP_HOT_SEARCH_MAX_SELECTED` / `..._DEFAULT_PAGE_SIZE` / `..._MAX_PAGE_SIZE` | `30` / `20` / `50` | 单次批量采集上限、默认页大小、服务允许的最大页大小（请求 DTO 页大小上限 50） |
| `app.hot-search.kuaishou.*` | `APP_KUAISHOU_BASE_URL` / `APP_KUAISHOU_APP_KEY` / `APP_KUAISHOU_SIGN_SECRET` / `APP_KUAISHOU_ACCESS_TOKEN` / `APP_KUAISHOU_SIGN_METHOD` / `APP_KUAISHOU_PLAN_TYPE` | 官方网关 / 空 / 空 / 空 / `MD5` / `1` | 快手小店 CPS 关键词搜索开放平台适配；**三项凭据只放后端环境，缺任一项返回未配置 400**；token 由应用方授权取得，系统不代办 OAuth |
| `app.hot-search.pinduoduo.*` | `APP_PINDUODUO_BASE_URL` / `APP_PINDUODUO_CLIENT_ID` / `APP_PINDUODUO_CLIENT_SECRET` / `APP_PINDUODUO_ACCESS_TOKEN` | 官方网关 / 空 / 空 / 空 | 拼多多多多进宝商品搜索适配；**client_id、client_secret 必填，access_token 按平台权限需要可选**；仅服务端签名，不向浏览器或日志输出密钥 |
| `app.goods.storage-dir` | `APP_GOODS_STORAGE_DIR` | `../Goods` | v0.10 采集素材根目录（相对后端工作目录，默认启动后即项目根 `Goods/`）；建议与媒体、数据库一起备份 |
| `app.goods.download-enabled` | `APP_GOODS_DOWNLOAD_ENABLED` | `true` | 解析链接时是否将公开图片 / 视频下载到 Goods；false 仅解析并返回候选远程地址 |
| `app.goods.timeout-seconds` | `APP_GOODS_TIMEOUT_SECONDS` | `45` | 单个素材下载的连接 / 读取超时（秒） |
| `app.goods.max-image-bytes` | `APP_GOODS_MAX_IMAGE_BYTES` | `31457280` | 单个下载图片上限（30MB）；微信同步仍按微信自己的 ≤10MB 规则校验 |
| `app.goods.max-video-bytes` | `APP_GOODS_MAX_VIDEO_BYTES` | `314572800` | 单个下载视频上限（300MB）；微信商品视频上传限制 500MB / 180 秒 |
| `app.goods.max-redirects` / `allow-private-hosts` | —（Spring 配置项，测试用属性覆盖） | `3` / `false` | 下载重定向次数与仅测试用的私网逃逸开关；**生产保持 false** |
| `app.wechat.stable-token-url` | `APP_WECHAT_STABLE_TOKEN_URL` | `https://api.weixin.qq.com/cgi-bin/stable_token` | 微信官方稳定版 access_token 接口地址；AppID / AppSecret **按店铺**在「店铺管理」中填写并加密保存，不配置在环境变量里 |
| `app.wechat.timeout-seconds` | `APP_WECHAT_TIMEOUT_SECONDS` | `10` | 调用微信 stable_token 的连接与读取超时（秒，最小 1） |
| `app.wechat.credential-key` | `APP_WECHAT_CREDENTIAL_KEY` | 开发默认值（**生产必须修改**） | 用于 AES-256-GCM 加密 `shop_wechat_credential` 中 AppSecret 与 access_token 的主密钥材料；轮换后旧密文无法解密，需在每店重新保存凭据。切勿提交真实值 |

> 媒体上传为本地目录存储（可替换为对象存储 / OSS / S3 实现）；AI Key、快手 appKey/signSecret/accessToken、拼多多 clientSecret/accessToken 等真实密钥只放后端环境变量，切勿写入前端或提交到版本库（仓库 `.env` 仅开发默认值）。旧热榜的 `APP_HOT_MODE`、`APP_HOT_FALLBACK_TO_DEMO`、`APP_HOT_KUAISHOU_*`、`APP_HOT_DOUYIN_*`、`APP_HOT_WECHAT_*`、`OKDATA_API_KEY` 已不再读取；公开链接抓取仍只有上表四个 `APP_HOT_*` 参数，v0.11 关键词搜索使用独立的 `APP_HOT_SEARCH_*` 与平台凭据（均非旧热榜变量）。官方商城链接解析的安全边界与错误码见 [HOT_RANKING.md](./HOT_RANKING.md) 与 §12.3。**官方商品同步仅对已保存凭据的 ACTIVE WECHAT 店铺启用**，v0.10.1 可从本机媒体目录或 Goods 读取图片 / MP4 素材并上传至官方（头图视频每分片 1 MiB 文件数据；仍为本地契约桩验证并有一次真实 45002 根因修复记录）；DOUYIN / KUAISHOU 发布仍为 mock，真实视频生成服务仍为预留扩展点。

---

## 13. 局域网协作 PW-LAN（v0.8.0）

> 默认 `APP_NETWORK_ENABLED=false`：`/api/network/status` 返回 `enabled=false, initialized=false, agentAvailable=false, localLoginEnabled=true`，目录为空；网络菜单、`/setup`、`/network`、`/inbox` 均不启用。以下端点均在启用网络后按业务状态生效。
>
> 浏览器不直接持有 agent token、设备私钥或 CA 私钥。后端通过 `AgentControlClient` 调用**本机回环控制口**（默认 `http://127.0.0.1:18444`，Bearer `APP_NETWORK_AGENT_TOKEN`）；设备间通信由两个 agent 在节点端口（默认 18443）用 mTLS 1.3 完成。所有 `/api/network/*` 均为受控用例，不提供任意 URL / 任意 agent 路径代理。

### 13.1 状态、目录与首次设置

#### `GET /api/network/status` — 网络模式与认证助手状态

- **权限**：公开（SecurityConfig permitAll），仅返回本机公开状态，不含 token / 私钥 / 密码散列。
- **响应 `PublicStatus`**：`enabled`、`initialized`、`agentAvailable`、`error`（如 agent 不可达时的边界错误）、`nodeId`、`nodeCode`、`nodeName`、`networkId`、`networkName`、`role`（`ROOT` / `MEMBER`）、`advertiseUrl`、`nodeCount`、`accountCount`、`protocolVersion`、`localLoginEnabled`。单机关闭时固定 `enabled=false, localLoginEnabled=true`；启用网络但 agent 不可达时 `enabled=true, agentAvailable=false, initialized=false, localLoginEnabled=false`（fail-closed）。

#### `GET /api/network/directory` — 已同步的可用网络账号目录

- **权限**：公开。单机关闭返回 `[]`；启用时先静默刷新 agent 目录（失败不抛出），返回本地投影中 `ACTIVE` 的账号。**只含展示字段**：`handle`（`username@nodeCode`）、`displayName`、`role`、`homeNodeCode`、`homeNodeName`、`status`；没有密码散列、令牌或签名材料。登录页账号卡使用该数据。

#### `POST /api/network/setup/init` — 首次设置：创建新网络

- **权限**：公开路由；仅当已启用网络且 agent 未初始化，已初始化再调用返回 `409 认证助手已经加入网络，不能重复初始化`。请求由本机 agent 创建本地 CA、节点证书与网络管理员；网络模式下演示种子自动跳过。
- **请求体 `InitRequest`**：`networkName`（必填≤80）、`nodeName`（必填≤80）、`adminUsername`（必填3–32，转小写）、`adminDisplayName`（必填≤80）、`adminPassword`（必填8–128，仅本机 agent 以 BCrypt 保存，不写日志 / 不明文返回）。
- **成功响应**：`PublicStatus`（`initialized=true, role=ROOT`，含生成的节点码 / 节点名 / 网络名）。管理员登录 handle 为 `adminUsername@nodeCode`（节点码小写）。

#### `POST /api/network/setup/join` — 首次设置：使用邀请码加入

- **权限**：公开路由；仅已启用且 agent 未初始化，否则 `409 本机已经加入网络，不能重复加入`。
- **请求体 `JoinRequest`**：`inviteCode`（必填≤16000，一次性加密邀请码）、`nodeName`（必填≤80）。
- **行为**：本机 agent 通过邀请码引导与根节点 mTLS 握手、验证邀请码有效性与一次性、签发本机节点证书并信任网络；随后尝试拉取目录（失败仅记警告，可后补 `/sync`）并投影账号。过期 / 已用邀请码拒绝；不会共享数据库、密码散列或私钥。
- **成功响应**：`PublicStatus`（`initialized=true, role=MEMBER`）。

### 13.2 设备信任、目录同步与审计

#### `POST /api/network/invite` — 生成一次性设备邀请码

- **权限**：`@PreAuthorize("hasAuthority('user:create')")` + 业务 `requireAdmin`（管理员角色）；未初始化 / 非管理员拒绝。仅生成邀请新设备，不用于创建员工账号。
- **请求体**（可省略）：`{ "ttlSeconds": 600 }`；后端夹取 `60..3600` 秒，默认 `600`。网络模式建网最初管理员默认持有 `user:create`。
- **响应 `InviteResponse`**：`inviteId`、`code`（管理员交给新设备的一次性邀请码）、`expiresAt`、`createdAt`、`ttlSeconds`。邀请码仅在当前网络认证中有效，使用后 / 过期后不可复用。
- **注意**：邀请码是设备入网凭据，不要公开分享到不受信渠道。

#### `GET /api/network/nodes` — 已信任设备

- **权限**：已登录且持有有效网络账号（`requireAccount`）；需已初始化、agent 可达，否则 409/502。
- **响应 `NodeView[]`**：`nodeId`、`nodeCode`、`nodeName`、`role`、`advertiseUrl`、`certificateFingerprint`、`local`（是否本机）。发送目标在前端仅列 `local=false` 的其他已信任设备。

#### `POST /api/network/sync` — 立即同步目录与成员状态

- **权限**：已登录网络账号。触发本机 agent 从网络拉取最新目录与节点信息，再投影为本地 `network_account` / `sys_user`（停用 / 启用级联下辖由网络实现处理）；返回 `SyncResult { nodeCount, accountCount, syncedAt }`。只同步公开身份摘要与状态，不复制密码散列、数据库或私钥。
- **后台**：网络模式下还有后台定时刷新目录投影（`NetworkService.backgroundSync`），登录 / 列表等请求也会静默刷新；同步失败按 fail-closed 处理写操作，不静默降级为本地密码。

#### `GET /api/network/audit` — 网络操作审计

- **权限**：`@PreAuthorize("hasAuthority('user:manage')")` + 业务管理员。返回最近的网络身份 / 投递审计（含建网、生成邀请、登录、账号创建 / 启停、目录同步、发送 / 失败、导入 / 拒绝等动作），字段 `AuditView`：`id`、`occurredAt`、`actorUid`、`actorHandle`、`action`、`target`、`detail`；不保存密码、token 或素材内容。

### 13.3 跨设备商品投递（签名快照 + 隔离收件箱）

#### `POST /api/network/transfers/send` — 发送商品到其他设备

- **权限**：`@PreAuthorize("hasAuthority('product:write')")`，已登录网络账号，已初始化。
- **请求体 `TransferRequest`**：`productIds`（非空，最多 100，重复 ID 去重）、`targetNodeId`（必填，同网络其他已信任节点）、`note`（可选≤500 字）。
- **校验**：目标须存在于已信任节点列表且不能是本机，否则 `404 目标设备不存在或不在当前网络内` / `400 不能向本机发送商品`；每件商品必须在发送人数据范围内（否则 403 / 404）；归档商品不可发送；同一次所选本地媒体合计受 `APP_NETWORK_MAX_TRANSFER_BYTES`（默认 25MB）限制，超出 400。仅本地已上传 / 生成媒体按哈希打包；外链素材与 `/api/media/demo/*` 保留引用，SVG 等不在跨设备媒体白名单的类型拒绝。
- **行为**：同步生成 `pw-product-bundle` v1 清单（`transferId` 为 UUIDv7、`productUid`、仓库 / 上架字段、描述、属性、平台规格、SKU 明细、媒体哈希清单、发送账号 handle、留言），并对每件商品规范化 JSON 后计算 `contentHash`；agent 用发送节点私钥签名清单，通过 mTLS 投递到目标节点隔离收件箱。发送不修改 / 锁定本地商品。成功记 `DELIVERED`；失败记录 `FAILED` 与 `lastError` 并返回错误（`502` 等边界错误），不伪称成功。
- **成功响应 `OutgoingView`**：`transferId`、`targetNodeId`、`targetNodeCode`、`targetNodeName`、`actorHandle`、`productCount`、`productTitles`、`note`、`status`（发送中 `SENDING` / 已送达 `DELIVERED` / 失败 `FAILED`）、`lastError`、`manifestHash`、`createdAt`、`updatedAt`。**`DELIVERED` 仅代表已进入对方隔离收件箱，不代表对方已导入。**

#### `GET /api/network/transfers/outgoing` — 本机发件记录

- **权限**：`product:write`。管理员可看本机全部发件；其他用户仅看自己的发件（按网络账号 uid 过滤）。按创建时间倒序返回 `OutgoingView[]`。

#### `GET /api/network/inbox` — 待确认收件箱（隔离区）

- **权限**：`product:write`，且本机已初始化 / agent 可达。返回认证助手隔离区中尚未确认的收件包；在确认导入前，包内商品**不会**写入本地 `product` 表或出现在商品仓库。
- **响应 `InboxView[]`**：`transferId`、`manifestHash`、`senderNodeId`、`senderNodeCode`、`senderNodeName`、`senderHandle`、`note`、`createdAt`、`receivedAt`（毫秒时间戳）、`productCount`、`totalBytes`、`products[]`（`productUid`、`productNo`、`title`、`listingTitle`、`categoryName`、`brand`、`skuCount`、`mediaCount`、`status`）、`warnings[]`（仅依据清单展示；商品价格 / 库存 / 规格以真实完整清单为准，导入前需人工核对）。
- **安全**：agent 仅在 mTLS 对端可信、清单签名与发送节点证书匹配、哈希一致时接收；重复投递同一 transferId 幂等；篡改包拒收且不落隔离区。未签名 / 来自非信任节点的包不可见。

#### `POST /api/network/inbox/{transferId}/import` — 确认导入为本地草稿

- **权限**：`product:write`，已登录网络账号；`transferId` 必须是当前隔离区存在的收件包，否则 `404 收件包不存在或已处理`。
- **行为**：在一个业务事务内逐件按签名清单导入，**新建**本地商品而不是复写原 ID：状态固定 `DRAFT`、归属当前操作人 / 本机账号；保留仓库 / 上架字段、SKU、平台规格、属性、来源说明；本地媒体按哈希从收件包写入本机媒体库并生成本机 URL（外链 / demo 保留），保留来源节点与来源商品 UID / 编号及接收时间；写入 `network_import` 去重记录（`transferId + productUid` 唯一）。同一清单再次导入已导入的商品会进入 `skipped`，不覆盖已有商品、不自动上架；任何一件失败都不会确认收件包（全有或全无）。全部成功后向 agent `ack` 清除该收件包。
- **响应 `ImportResult`**：`transferId`、`importedProductIds[]`、`importedTitles[]`、`skipped[]`（如“标题（此前已导入）”）、`acknowledged=true`。注意：并发 / 重放幂等由数据库唯一约束与事务兜底；本轮未单独做后端重复导入自动化集成测试。

#### `POST /api/network/inbox/{transferId}/reject` — 拒绝收件包

- **权限**：`product:write`，存在性同上。只向 agent 确认清除该隔离收件包并写审计，不创建任何本地商品；响应 `RejectResult { transferId, acknowledged: true }`。不撤销发件方已记录的 `DELIVERED` 历史。

### 13.4 网络模式对现有接口的影响

- `POST /api/auth/login` 改走归属节点账号校验并签发短时本地 JWT；`GET /api/auth/me`、权限码、商品 / 店铺 / 任务接口契约保持不变。
- `GET /api/users`、`POST /api/users`、`PATCH /api/users/{id}/status` 在网络模式下由 `NetworkService` 先经 agent 执行账号创建 / 启停（逐级开户、角色推导、越权校验、级联停用仍生效），再投影到本地查询；本地不再允许跨过 agent 单独建号或停号。`POST /api/users` 的 `password` 经本机后端转交 agent，仅存于归属节点，不复制到其他节点。
- 发送 / 导入的商品归属、可管理性与普通本地商品一致：导入草稿归属本机网络管理员，可继续编辑、配置 SKU、发布到本机店铺；原发送方商品不受影响。网络商品下发（上下级关系）与跨设备投递是两条独立路径：前者同节点业务 RBAC，后者以设备信任与接收确认隔离。

---

## 14. 与前端、Postman、Swagger 的同步约定

- **单一事实来源**：后端 Controller 注解 + DTO；前端展示数据源为 `frontend/src/data/apiList.ts`（驱动侧栏「接口一览」页面）；人类可读文档为本文件。**新增或修改接口时请同步三处。**
- **Postman / Apifox**：可直接导入 `http://localhost:8080/v3/api-docs`；先调用登录接口，将 `data.accessToken` 写入集合变量并设置 Bearer 认证。
- **v0.13.0 当前已实现**：新增三条端点（§15）与 V8 持久化微信同步 outbox；默认保存商品后由后台 worker 执行微信图片/视频/商品同步，失败可自动退避并由同一任务人工重试；`wechatInfo` 与本地保存不回滚，状态以脱敏同步面板为准。新增搜索渠道凭据配置诊断。**总计业务接口 55 + 系统端点 4 = 59 个（公开 13、需认证 46）**。真实客户端与凭据入口已接通，本轮没有完成真实商户凭据的线上联调；默认库已有配置齐全的微信店铺，但只读状态不等同真实同步成功。本地契约桩、隔离 E2E 与只读运行 smoke 不等同真实平台验收。
- **v0.12.0 历史实现**：在 v0.9.0 基线（稳定版凭据加密保存、微信商品同步、媒体上传、官方入口与公开链接解析、逐级开户/下发/绑定、PW-LAN 13 个端点）之上，v0.10.0 新增账号实时类目/规则/运费模板/售后地址与内容、Goods 素材和微信头图视频（§12.8、§12.9）；v0.10.1 修正视频分片请求体上限；v0.11.0 新增快手小店/拼多多开放平台关键词查找与批量采集入 Goods（§12.3.3），前端素材采集双模式、跨页勾选与逐件带入新建表单；v0.12.0 将搜索结果来源改为对应商城主页并以独立内部身份维持 Goods 隔离，默认开 gzip，优化 SKU 读取、目录投影、被动刷新节流与前端轮询 / 列表刷新，不新增 HTTP 路径、不改变业务端点契约。**总计业务接口 52 + 系统端点 4 = 56 个（公开 13、需认证 43）**；相对 v0.11.0 端点集合不变。关键词搜索仅以本地契约桩及隔离 E2E（v0.12 为 26/26 checks）验收，未做真实快手/拼多多凭据线上联调。
- **后续预留（当前尚无 HTTP 接口或仅为扩展点，不在上表）**：微信审核结果事件 / 轮询回写、多店分布式补偿；抖音 / 快手官方开放平台真实商品发布 / 下架及其它搜索筛选/排序和详情补图（其发布适配器仍为 mock）；拼多多作为发布来源与相应适配器（当前仅用于选品采集）；真实视频生成模型、角色与权限配置界面、组织架构增删改、店铺下发的撤销 / 收回与可见范围配置、分布式任务 Redis 锁、WebHook 回调、USB 物理密钥 / 自加密、GitHub 集成、PW-LAN 邀请码撤销 / 证书吊销与设备移除 UI / 自动发现 / NAT 穿透 / 离线队列 / 多主同步 / 跨节点改密。人员管理**不提供注册、删除账号、重置密码、修改角色接口**；详见 [ARCHITECTURE.md](./ARCHITECTURE.md) 与 [HOT_RANKING.md](./HOT_RANKING.md)。

---

## 15. v0.13.0 异步同步与渠道诊断

### 15.1 微信商品同步状态 `GET /api/products/{id}/wechat-sync`

- **权限**：`product:read`；商品须存在且在登录用户数据范围内（否则按既有商品详情规则 404）。仅返回只读状态，不触发外部平台调用。
- **行为**：查询该商品最近同步任务及各 WECHAT 店的最近商品 listing 摘要，不返回任何凭据、token、请求体或媒体字节。即使响应中的一店 pending、另一店失败也按最后任务和 `shops` 分别展示；错误文案已截断，可向最终用户显示。
- **响应 `data`（WechatSyncStatusResponse）**：

```json
{
  "mode": "ASYNC",
  "state": "PENDING",
  "latestJob": {
    "id": 1,
    "jobNo": "WXSYNC-...",
    "status": "PENDING",
    "attempts": 0,
    "nextRunAt": "2026-12-24T02:00:01Z",
    "lastAttemptAt": null,
    "finishedAt": null,
    "lastError": null
  },
  "shops": [
    {
      "shopId": 5,
      "platformProductId": "19000000003",
      "status": "DRAFT",
      "lastSyncAction": "ADD",
      "lastSyncedAt": "2026-12-24T02:00:02Z",
      "lastSyncError": null
    }
  ]
}
```

- `mode`：`ASYNC`（默认持久化 outbox）或 `SYNC`（兼容模式）。`state` 归一化为 `NONE / PENDING / RUNNING / SYNCED / FAILED`（`SYNCED` 对应持久化任务 `SUCCEEDED`）；`latestJob.status` 为 `PENDING / RUNNING / SUCCEEDED / FAILED`。`attempts` 为已尝试次数；`nextRunAt` 为退避后的下次尝试时间；`lastError` 不保证永远非空，失败时可读错误供展示。`shops[].status/lastSyncAction/lastSyncError` 为本地 listing 最近同步结果，具体微信远端状态仍以其审核/接口返回为准。

### 15.2 重试失败同步 `POST /api/products/{id}/wechat-sync/retry`

- **权限**：`product:write`，数据范围与可写商品一致。空请求体；不新建商品、不覆盖其资料、不重复创建并行任务。
- **行为**：对存在失败/耗尽的同步任务重新排队（同一任务增长 attempt/重置调度），返回最新的 `WechatSyncStatusResponse`；重复点击/同时重试由服务端状态校验与乐观锁防重，活动任务或已成功任务不重复入队。随后由后台 worker 从可配置 token/图片缓存/已有 listing 继续安全重试。
- **失败情况**：不存在/无权商品 404；未开启异步或该商品无可重试任务按业务错误返回（400/409），不会把成功任务改成失败或伪造成微信发送成功。异步保存返回 HTTP 成功仅表示本地落库与任务排队；最终微信成功以状态 `state=SYNCED` 为准，失败时本地商品仍保留。

### 15.3 搜索渠道状态 `GET /api/hot-products/search/providers`

- **权限**：`product:write`。返回固定顺序两渠道（KUAISHOU、PINDUODUO）的配置状态，只读且不访问上游。
- **响应 `data`**：

```json
[
  {
    "platform": "KUAISHOU",
    "label": "快手小店",
    "provider": "快手小店开放平台",
    "configured": false,
    "accessTokenRequired": true,
    "missingConfiguration": ["APP_KUAISHOU_APP_KEY", "APP_KUAISHOU_SIGN_SECRET", "APP_KUAISHOU_ACCESS_TOKEN"],
    "apiBaseUrl": "https://openapi.kwaixiaodian.com",
    "storefrontUrl": "https://www.kwaixiaodian.com/"
  },
  {
    "platform": "PINDUODUO",
    "label": "拼多多",
    "provider": "拼多多开放平台",
    "configured": false,
    "accessTokenRequired": false,
    "missingConfiguration": ["APP_PINDUODUO_CLIENT_ID", "APP_PINDUODUO_CLIENT_SECRET"],
    "apiBaseUrl": "https://gw-api.pinduoduo.com/api/router",
    "storefrontUrl": "https://mobile.yangkeduo.com/portal.html?page_id=10002_1798110694639_mhv3fwa564&is_back=1&bsch_is_search_mall=&bsch_show_active_page="
  }
]
```

- `configured` 仅表示服务端所需配置是否齐全，**不代表凭据已被平台验证或有相应权限**；`missingConfiguration` 只列环境变量名，绝不含 secret 值、签名或 token；`apiBaseUrl` 是官方开放平台搜索 API 的安全基础 URL，可用于确认部署配置。`storefrontUrl` 是前端安全展示的来源入口：快手为官网，**v0.13.1** 拼多多为用户指定的 `https://mobile.yangkeduo.com/portal.html?page_id=10002_1798110694639_mhv3fwa564&is_back=1&bsch_is_search_mall=&bsch_show_active_page=`。入口即使未配置凭据也可打开；它只作展示，不是抓取或搜索的数据接口，门户匿名访问为推荐流、搜索会跳登录。未配置时调用 `/api/hot-products/search` 仍按 §12.3.3 返回明确配置错误。本轮只读运行检查中快手与拼多多为 `configured=false`；默认库已有配置齐全的微信店铺，但本轮未用其执行真实同步/写入联调，未进行真实线上验收。

---

## 16. 微信分享导入（独立模块；v0.17.0 引入，v0.17.1 增补 §16.3，v0.18.0 增补 §16.4，v0.19.0 增补 §16.5）

> 本节是当前实现。只读取用户**手动粘贴**的分享文案/公开商品链接；不接入微信消息回调、不读取聊天记录、不自动访问剪贴板、不绕过登录、安全验证或平台权限。通过、失败均为 HTTP 200 的领域结果，`code=0` 仅表示接口调用正常，是否读取出商品看 `data.success/status`。请求体校验失败仍返回既有 HTTP 400 参数错误。

### 16.1 `POST /api/share-import/resolve` — 从分享文案读取公开商品资料

权限：`product:write`（未登录 401 / 无权限 403）；请求 `Content-Type: application/json`。

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `text` | string | 是 | 1–4000 个字符；可为完整分享文案、快手纯文字商品分享或包含链接；每次只读一件商品。含 `#小程序://` / `wxaurl.cn` 等私有卡片标记时在任何出网/解析前拒绝。快手纯文字（须含受支持的复制引导语）在本地解析，不发外网；否则服务端抽取其中无账号密码的公开 `http(s)` 商品地址。不把原始文案/口令回显到响应。 |
| `channel` | string | 否 | 未来入站渠道来源标识，≤24 字符；当前仅保留扩展位，不会使私有卡片变为可读，也不代表平台授权。 |

```json
{ "text": "复制本条信息，打开拼多多查看 https://mobile.yangkeduo.com/goods.html?goods_id=2003001", "channel": "MANUAL" }
```

成功响应（`product` 字段结构与 `/api/hot-products/resolve-link` 的 `HotLinkProduct` 兼容；以下字段可空/列表可为空）：

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "status": "RESOLVED",
    "success": true,
    "platform": "PINDUODUO",
    "message": "已读取商品分享信息，请核对后应用到表单",
    "retryable": false,
    "nextAction": "REVIEW_AND_SAVE",
    "product": {
      "platform": "PINDUODUO", "platformLabel": "拼多多", "provider": "拼多多网页版",
      "title": "商品标题", "price": 29.9, "mainImageUrl": "https://…",
      "detailImages": ["https://…"], "videoUrls": ["https://…"],
      "goodsFolder": "…", "assets": [], "downloadWarnings": []
    }
  }
}
```

`platform` 站点枚举：`KUAISHOU`（快手小店）/ `PINDUODUO`（拼多多）；拼多多只是**采集来源**，不清空或代替用户的 `listingPlatform`，带入新建表单时 `sourcePlatform=null`，不提供拼多多发布适配器。成功不等于保存或发布：仍需运营在表单补齐标题、库存、SKU 等并确认。下载到 Goods 时遵循现有安全策略（仅公开 http/https、DNS/私网/端口/重定向检查、大小与魔数限制）；媒材下载失败通过 `downloadWarnings` 提示，不伪装成全部成功。

### 16.2 领域状态与处理边界

| `status` | `success` | 含义 / 建议动作 |
|---|---|---|
| `RESOLVED` | true | 读到公开商品候选；`nextAction="REVIEW_AND_SAVE"`，人工核对再映射/保存。 |
| `INVALID_LINK` | false | 输入无可用公开商品链接或格式不合理；检查是否为纯口令/不完整短链。 |
| `NEEDS_PUBLIC_LINK` | false | 微信小程序私有卡片、分享口令或仅有小程序 URL；**在出网前拒绝**，`nextAction` 指引用户打开商品→复制公开的 `https://` 链接或网页分享文案再试。不读取微信消息、不解私有卡片、不用外部绕过服务。 |
| `NEEDS_AUTH` | false | 平台公开页需要服务端有效会话/授权（如拼多多 H5）；配置相应凭据后重启或换取合法链接，不在浏览器/日志接收商户 Cookie。 |
| `UNSUPPORTED_PLATFORM` | false | 是公开网页但非当前支持的快手小店/拼多多来源（微信小店仅预留未来入口；抖音等仍用原采集流程）。 |
| `CONTENT_UNAVAILABLE` | false | 平台超时、暂不可达或拒绝访问；可稍后重试（`retryable=true`）。 |
| `RATE_LIMITED` | false | 平台限流；稍后再试，不自动高频重试或绕过。 |
| `UPSTREAM_CHANGED` | false | 页面可访问但版式/字段契约变化，无法可靠读取；人工核对，不猜测库存、SKU 或价格。 |
| `BLOCKED_UNSAFE_TARGET` | false | 目标被链接安全校验拒绝（如私网/危险协议/非法重定向等）；不要重试该地址。 |

安全与可读性职责分离：`ShareImportService` 只编排校验、规范化、解析、错误分类和 Goods 素材保存；`ShareLinkResolver` 是平台扩展 SPI，每个平台的链接识别与页面读取独立。快手与拼多多各自实现 reader，不共用业务分支；微信私有卡片守卫独立于平台 reader；未来可信的微信小店 reader 可在明确官方入口后接入，不改变控制器或前端流程。其他未知来源明确不支持，不把任意 URL 当代理抓取。

配置沿用现有公开网页读取变量（不是新的微信商户密钥）：拼多多详情读取 `APP_PINDUODUO_BASE_URL` / `APP_PINDUODUO_H5_COOKIE` / `APP_PINDUODUO_H5_USER_AGENT`，快手公开详情使用原官网地址与既有网络策略；Goods 下载由 `APP_GOODS_DOWNLOAD_ENABLED`、`APP_GOODS_STORAGE_DIR` 控制。**未新增数据库列或迁移**。v0.17.0 测试边界：72 tests / 19 类全通过；本地隔离浏览器 E2E 7/7，覆盖私有卡片零外网、手动公开链接读取、Goods 媒材下载和人工映射新建表单；真实微信分享卡片与真实平台线上验收仍未完成，凭据/状态错误须以实际平台响应为准，不保证第三方页面契约永久不变。


### 16.3 v0.17.1：快手纯文字分享（不新增接口）

快手 App 的“复制链接”可能复制出无网址的纯文字商品分享。`POST /api/share-import/resolve` 的请求、权限、响应外层结构和 `status` 枚举保持不变；v0.17.1 在 `ShareImportService` 做私有卡片检查之后、URL 提取之前，先调用本地的 `KuaishouPlainTextShareParser`。

```json
{
  "text": "冬季时尚老人加绒奶奶加厚保暖女士针织毛线帽妈妈中老年帽子 ￥7.58 好物推荐，已售300+，100%好评，手慢无。长按复制此条消息，打开【快手】查看商品详情 <口令占位符>"
}
```

命中时 `data` 关键字段（HTTP 200；`code=0` 仅表示调用成功，读取结果看 `success/status`）：

```json
{
  "status": "RESOLVED",
  "success": true,
  "platform": "KUAISHOU",
  "retryable": false,
  "nextAction": "REVIEW_AND_SAVE",
  "message": "已识别快手纯文字分享并提取文案中的可用商品信息；未访问外部链接、未生成 Goods 素材。请核对标题与参考价，并在表单中补充图片、SKU、库存与平台规格后保存",
  "product": {
    "platform": "KUAISHOU",
    "platformLabel": "快手小店",
    "provider": "快手纯文字分享",
    "dataSource": "快手纯文字分享（本地解析，未访问外部链接）",
    "title": "冬季时尚老人加绒奶奶加厚保暖女士针织毛线帽妈妈中老年帽子",
    "listingTitle": "冬季时尚老人加绒奶奶加厚保暖女士针织毛线帽妈妈中老年帽子",
    "price": 7.58,
    "description": "好物推荐，已售300+，100%好评，手慢无。",
    "attributes": { "分享来源": "快手纯文字分享", "销量提示": "已售300+", "好评率": "100%" },
    "sourceUrl": "",
    "externalId": "",
    "mainImageUrl": null,
    "detailImages": [],
    "videoUrls": [],
    "goodsFolder": null,
    "assets": [],
    "warnings": [
      "销量与好评信息来自分享文案，未经平台页面复核。",
      "纯文字分享不包含图片或视频地址，未生成 Goods 素材；请在表单中补充素材。",
      "纯文字分享不包含商品编号、SKU、库存、类目或平台规格，请核对后补充。"
    ]
  }
}
```

字段规则：

- **识别条件**：文案必须匹配快手复制/打开引导语（如“长按复制此条消息，打开【快手】查看商品详情”“复制此条消息，打开快手查看商品”等受支持变体）；仅提到“快手”的普通文本不会命中。无网址纯文字命中后不会调用任何 `ShareLinkResolver`、不会发外网请求。
- **title/listingTitle/description**：标题为引导语前、货币金额前的文本（无货币金额时按卖家文案起点切分，如“好物推荐”“已售…”“…%好评”“手慢无”）；`price` 为 `￥`/`¥` 后的参考价（元，支持千分位逗号与 1–2 位小数）。`description` 为卖家文案；标题超过 255 或描述超过 2000 个 Unicode code point 时截断。无货币金额时 `price=null` 并给出补价警告。
- **attributes**：`分享来源` 恒为 `快手纯文字分享`；文案实际含“已售…”时给 `销量提示`（规范化如 `已售300+`），含“…%好评”时给 `好评率`；这些指标来自卖家文案，未经平台页面复核。
- **不返回/不保存的内容**：尾部口令、原始 `text` 原文、任何图片/视频地址、SKU、库存、类目、平台规格、商品编号、店铺；`sourceUrl/externalId` 为空，`mainImageUrl=null`，列表为空，`goodsFolder=null`。`warnings` 明确缺失项与人工核对要求。不写入 Goods 目录或任何数据库表。
- **前处理不变**：输入仍 1–4000 字符；`#小程序://`、`小程序://`、`wxaurl.cn` 等私有卡片标记仍最优先返回 `NEEDS_PUBLIC_LINK`（零外网、无商品），即使同一文本也含快手复制文案；超长/空输入仍 `INVALID_LINK`。未命中的文本按 v0.17.0 的公开链接路径继续处理。
- **前端映射**：`provider=快手纯文字分享` 的 `RESOLVED` 结果带入标题/上架名称、参考价、`description` 与文案属性，图片/视频/Goods 素材留空，由运营补充并手动保存；结果卡与响应均不展示口令。编辑已有商品时禁用「应用」，避免覆盖已有宣传素材；未自动保存或发布。接口一览/OpenAPI 的路径清单无变化。

**v0.17.1 验证边界**：后端全量 `mvn -B test` **77 tests / 20 类**通过，新增 `KuaishouPlainTextShareParserTest` 5 例；最终 `-DskipTests` 打包 `product-warehouse-backend-0.17.1.jar`。默认运行实例上的 Edge headless 纯文字 E2E **4 / 4、browserErrors=0**，`POST /api/share-import/resolve` 实测 `RESOLVED` 且 `rawLeaked=false`（详见 [VERIFICATION.md](./VERIFICATION.md)）。本轮仅针对用户样例与受支持变体的**本地文案解析**，不访问平台、不复核标题/销量/好评；未做真实线上商品校验，也不支持微信私有卡片。v0.17.0 完整记录归档为 [VERIFICATION_v0.17.0.md](./VERIFICATION_v0.17.0.md)。

### 16.4 v0.18.0：读取微信已打开的快手小程序窗口（Windows 桌面插件）

**新增端点**：`POST /api/share-import/window/kuaishou`，权限 `product:write`（未登录 401 / 无权限 403），无请求体（发送空 JSON 对象即可），无查询参数。返回 `ApiResponse<ShareImportResponse>`，与 `resolve` 同一领域结构。该入口只读本机已登录微信的 WMPF 小程序窗口可见文本，不是远程抓取/网页抓取接口。

**前置条件**：后端运行在 Windows，且与用户登录的微信桌面版在同一台电脑；服务端 `APP_WECHAT_CAPTURE_ENABLED=true`（默认 `false`，根 `.env` 与安装版首次生成 `.env` 已设为 `true`）；用户已在微信「文件传输助手」点击快手商品卡片并等待「快手短视频」小程序窗口出现商品详情页。无需请求体传入聊天内容、窗口句柄、链接或 Cookie。

**调用示例**：

```json
{}
```

成功响应（HTTP 200；`code=0` 只代表接口调用正常，是否读到看 `data.success/status`）：

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "status": "RESOLVED",
    "success": true,
    "platform": "KUAISHOU",
    "message": "已从微信内快手小程序窗口读取到商品信息（本地界面文本）。请在表单核对，并补充 SKU、库存、图片/视频等未提供字段后保存。",
    "retryable": false,
    "nextAction": "REVIEW_AND_SAVE",
    "product": {
      "platform": "KUAISHOU",
      "platformLabel": "快手小店",
      "provider": "微信小程序窗口读取",
      "dataSource": "微信小程序窗口读取（快手短视频，本地 UI Automation）",
      "title": "冬季时尚老人加绒奶奶加厚保暖女士针织毛线帽妈妈中老年帽子",
      "listingTitle": "冬季时尚老人加绒奶奶加厚保暖女士针织毛线帽妈妈中老年帽子",
      "shopName": "锤子龘犇",
      "price": 7.58,
      "description": "加绒加厚柔软包裹\n冬季锁温神器",
      "sourceUrl": "",
      "externalId": "",
      "mainImageUrl": null,
      "detailImages": [],
      "videoUrls": [],
      "attributes": {
        "分享来源": "微信小程序窗口读取（快手短视频）",
        "价格类型": "券后价",
        "已优惠": "2元",
        "已售": "已售332件",
        "近30天好评率": "100%",
        "浏览热度": "2.7万+人逛过",
        "店铺销量": "50万+",
        "可选款式": "4款可选",
        "页面图片数": 10,
        "服务保障": "破损包退；7天无理由退货；晚发立赔；资质保障",
        "发货时效": "预计36小时内发货 12月29日送达",
        "发货地": "浙江省金华市发出",
        "运费": "包邮",
        "货期状态": "现货",
        "店铺": "锤子龘犇",
        "店铺体验": "优秀",
        "店铺粉丝与总销量": "粉丝数 1.0万·总销量 50.1万",
        "客服表现": "平均45秒回复",
        "商品参数": { "主材质": "醋酯纤维", "帽顶款式": "圆顶", "帽檐款式": "短檐", "适用人群": "通用", "款式细节": "磨边" },
        "卖点": "加绒加厚柔软包裹；冬季锁温神器"
      },
      "warnings": ["…本地 UI Automation，未调用快手官方接口…"],
      "resolvedAt": "2026-12-26T10:39:13Z",
      "goodsFolder": null,
      "assets": [],
      "downloadWarnings": []
    }
  }
}
```

字段/行为约定：

- **真实读取来源**：后端启动同机 Windows PowerShell UI Automation 助手，查找 `WeChatAppEx` 进程的「快手短视频」窗口，收集当前可见 `ControlType.Text` 节点（实测 77 条，约 0.8 秒）后解析；不调用快手开放接口、不发起 HTTP 外网请求、不读取聊天记录/微信数据库/剪贴板、不发送键盘/鼠标输入。该端点不能跨机器使用：后端在服务器/容器/Linux 时返回 `CAPTURE_DISABLED` 或 `CAPTURE_FAILED`。
- **`product` 形状**：与其他分享来源相同的 `HotLinkProduct`。`price` 为页面参考价（样例 7.58 为券后价）；`description` 为卖家卖点文本；`shopName`/`attributes` 含店铺信息。`sourceUrl`、`externalId` 为空字符串，`mainImageUrl=null`，`detailImages[]`、`videoUrls[]`、`assets[]`、`downloadWarnings[]` 为空，`goodsFolder=null`。**不包含**图片/视频二进制或 URL、具体 SKU 规格/条码/库存/每款价格、品牌/标准类目/平台规格、商品编号、公开链接。`可选款式: "4款可选"` 只是页面选项数量提示，不表示生成了 4 条 SKU。
- **`warnings`**：至少 5 条，明确：字段来自微信小程序窗口本地 UI Automation、未调用官方接口；`券后价`为页面参考、实际以下单页为准（缺价时提示手工填写）；仅知道可选款数、未读取具体 SKU/条码/价格/库存且不自动生成多条 SKU；页面轮播显示 N 张图但未抓取文件/未生成 Goods；没有编号/公开链接/类目/规格、不保证自动合并、手动保存不自动发布。
- **新增失败状态**（均 HTTP 200、`success=false`、`product=null`、带可操作中文 `message`）：`CAPTURE_DISABLED`（默认关闭/非 Windows/缺少助手；nextAction=`USE_PASTE_OR_MANUAL_INPUT`）；`CAPTURE_WINDOW_NOT_FOUND`（没有 WeChatAppEx 的「快手短视频」窗口；nextAction=`OPEN_KUAISHOU_MINI_PROGRAM`，retryable=true）；`CAPTURE_PAGE_NOT_RECOGNIZED`（窗口存在但不是可识别商品详情，缺标题/购买区域；nextAction=`OPEN_PRODUCT_DETAIL_IN_WECHAT`）；`CAPTURE_FAILED`（助手启动失败/超时/无效 JSON/其他异常；retryable=true，nextAction=`RETRY_LATER`）。原有 `INVALID_LINK` 等状态仍用于 `/resolve`，窗口入口不返回产品/原始窗口文本。
- **配置**（仅服务端环境变量）：`APP_WECHAT_CAPTURE_ENABLED`（默认 false；本地 .env 与安装版生成 .env 为 true）、`APP_WECHAT_CAPTURE_POWERSHELL`、`APP_WECHAT_CAPTURE_SCRIPT`、`APP_WECHAT_CAPTURE_WINDOW_TITLE`、`APP_WECHAT_CAPTURE_PROCESS`、`APP_WECHAT_CAPTURE_TIMEOUT_SECONDS`（默认 20）、`APP_WECHAT_CAPTURE_MAX_TEXT_NODES`（默认 5000）。不返回 Cookie、令牌或原文。无新数据库迁移，仍 V1–V9。
- **验证摘要**：后端全量 `mvn -B test` **83 tests / 22 类**全通过（新增 `KuaishouWindowCaptureParserTest` 5 例、`WechatKuaishouWindowCaptureServiceTest` 1 例）；默认实例真实接口 200 / RESOLVED / price 7.58 / rawLeaked n/a（不返回原文）；真实窗口 UI E2E **4/4**，原纯文字 E2E **4/4** 回归。证据见 [VERIFICATION.md](./VERIFICATION.md)、细节见 [WECHAT_KUAISHOU_WINDOW_PLUGIN.md](./WECHAT_KUAISHOU_WINDOW_PLUGIN.md)。
- **边界**：仅在作者当前 Windows 微信版本上对真实文件传输助手卡片验证；依赖 WMPF UI Automation 树，可能随微信/小程序改版失效；销量/价格/好评等自述未复核；不自动监听新消息或自动打开卡片。勿将此端点当作跨机抓取、通用小程序读取或快手开放平台鉴权能力的替代。

### 16.5 v0.19.0：窗口读取新增主图、详情图、视频原文件下载（同一端点）

**接口路径、权限、请求体与成功/失败状态枚举均不变**：`POST /api/share-import/window/kuaishou`（`product:write`，无请求体）现在在 v0.18.0 文本草稿基础上：

1. helper 从当前 H5 Document URL 只提取数字 `pageProductId` / `pageSellerId`（**不返回/不保存 `shareToken` 等票据**）；`product.externalId=pageProductId`（实测 `27285310105456`），`attributes["平台店铺ID"]=pageSellerId`（实测 `2122877456`）。
2. 后端只读本机微信 WebView 缓存 `%APPDATA%\Tencent\xwechat\radium\web\profiles\webview_*\Cache\Cache_Data\data_*`（可用 `APP_WECHAT_CAPTURE_WEBVIEW_CACHE_ROOT` 指定 Cache_Data/父 profiles 目录），按当前 sellerId（即 `paramSellerId`）提取允许的快手 CDN 媒体 URL：`ITEM_IMAGE-*`→主图、`ITEM_DETAIL_IMAGE-*`→详情图、`kwaishop-product-manage-video/video/*.mp4`→视频；图片 URL 去掉 webp 转换 query 取原对象，视频规范为无签名 `?ss=vps`。`SKU_IMAGE` 不当作主图/详情图，不生成 SKU。
3. 用页面文本 `1/N` 的 N 做防错配：当前 sellerId 的 MAIN 数或 MAIN+VIDEO 数等于 N 才接受全部；超过 N（可能混有同店铺其它商品缓存）则本请求不下载任何媒体并追加 warning；少于 N 时采用已找到部分并 warning。缓存被清理/无匹配/未加载完全时仍返回 RESOLVED 文本草稿，`assets=[]`、warning 说明原因，绝不伪造文件。
4. 通过既有 `GoodsMediaService` 媒体管道（SSRF/私网/端口/逐跳重定向/大小/魔数校验）下载到 `Goods/<标题片段_hash>/`：`main-01..`（可多张 MAIN）、`detail-01..`、`video-01..`。返回 `HotLinkProduct.mainImageUrl`（首张主图原 CDN URL）、`detailImages[]`（详情图原 CDN URL）、`videoUrls[]`（视频原地址）、`goodsFolder`、`assets[]`、`downloadWarnings[]`；`attributes` 新增/保留 `平台店铺ID`、`媒体来源`、商品参数等（实测 22 个 attributes）。

**v0.19.0 真实响应关键字段示例（节选）**：

```json
{
  "status": "RESOLVED", "success": true, "platform": "KUAISHOU",
  "message": "已从微信内快手小程序窗口读取商品信息并保存 20 张图片、1 个视频到 Goods/冬季时尚老人加绒奶奶加厚保暖女士针织毛线帽妈妈中老年帽子_e3b0c44298；请在表单核对并补充 SKU、库存等缺失字段后保存。",
  "product": {
    "externalId": "27285310105456",
    "price": 7.58, "shopName": "锤子龘犇",
    "mainImageUrl": "https://p66-ec.becukwai.com/bs2/image-kwaishop-product/ITEM_IMAGE-2122877456-343f0d112d5046ffbe17cd3db386bfc1.jpg",
    "detailImages": ["https://p66-ec.becukwai.com/bs2/image-kwaishop-product/ITEM_DETAIL_IMAGE-2122877456-5c06b789002842888367c111db765764.jpg", "…其余 10 张"],
    "videoUrls": ["https://v4-ec.ecukwai.com/mediacloud/kwaishop-product-manage-video/video/332e67ebf92bb2cc-f6e9788ce20f80bad0f7636bb34d01e7-mp4_720p.mp4?ss=vps"],
    "goodsFolder": "冬季时尚老人加绒奶奶加厚保暖女士针织毛线帽妈妈中老年帽子_e3b0c44298",
    "assets": [
      {"kind": "IMAGE", "role": "MAIN", "fileName": "main-01.jpg", "relativePath": "…/main-01.jpg", "url": "/api/goods/files/…/main-01.jpg", "sourceUrl": "https://p66-ec.becukwai.com/…", "sizeBytes": 145517},
      {"kind": "IMAGE", "role": "MAIN", "fileName": "main-05.png", "url": "/api/goods/files/…/main-05.png", "sizeBytes": 867548},
      {"kind": "IMAGE", "role": "DETAIL", "fileName": "detail-01.jpg", "url": "/api/goods/files/…/detail-01.jpg", "sizeBytes": 80199},
      {"kind": "VIDEO", "role": "VIDEO", "fileName": "video-01.mp4", "url": "/api/goods/files/…/video-01.mp4", "sizeBytes": 9530263}
    ],
    "downloadWarnings": [],
    "attributes": {"分享来源": "微信小程序窗口读取（快手短视频）", "平台店铺ID": "2122877456", "价格类型": "券后价", "已售": "已售336件", "…": "…", "商品参数": {"主材质": "醋酯纤维"}, "媒体来源": "微信 WebView 缓存定位，快手 CDN 原文件"}
  }
}
```

- `assets` 21 项：`IMAGE/MAIN` 9、`IMAGE/DETAIL` 11、`VIDEO/VIDEO` 1；文件名 `main-01..09`、`detail-01..11`、`video-01.mp4`；图片按实际字节保存（示例 `main-05.png`、`detail-04.png` 原始 URL 为 .jpg 但 CDN 返回 PNG 字节，按魔数保存 .png，未转码）；视频 9,530,263 字节 `video/mp4`（`ftypisom`），21 个 Goods 文件与独立原对象下载 SHA-256 21/21 相同，总 13,798,738 字节。响应/前端不返回缓存原始数据、Cookie 或分享票据；`sourceUrl` 记录的是无签名 CDN 原地址。
- **下载相关 warning**：`Goods` 管道对每个失败文件记 `downloadWarnings: ["素材未下载（ROLE）：原因"]`，已成功的仍保留；`WechatKuaishouWindowMediaService` 对下载关闭（`APP_GOODS_DOWNLOAD_ENABLED=false`）、无缓存/无媒体/数量不足/数量超轮播位/下载异常等追加 `warnings`；状态仍可为 RESOLVED。`下载媒体会发起对快手公开 CDN 的 HTTPS 请求（不是访问快手商品 API）；不下载 SKU 图或其它非指定路径。`
- **新配置**：`APP_WECHAT_CAPTURE_WEBVIEW_CACHE_ROOT`（可选；默认空自动取 `%APPDATA%\Tencent\xwechat\radium\web\profiles\webview_*\Cache\Cache_Data`；可指向 Cache_Data 目录或其上级 profiles 目录）。其余 `APP_WECHAT_CAPTURE_*` 同 §16.4。无数据库迁移；端点总数仍 **61**（57 业务+4 系统；13 公开/48 需鉴权）。
- **v0.19.0 验证**：全量 `mvn -B test` **87 tests / 23 类**全通过（新增 `WechatWebViewCacheMediaLocatorTest` 4 例）；后端真实接口 200 / RESOLVED / 3,564 ms / assets 21 / downloadWarnings 空；v0.19.0 真实窗口 UI E2E **4/4**（本地预览、20 张图片·1 个视频、应用后主图/视频/19 行图库）；v0.17.1 纯文字 UI E2E 回归 **4/4**。证据 [VERIFICATION.md](./VERIFICATION.md)，细节 [WECHAT_KUAISHOU_WINDOW_PLUGIN.md](./WECHAT_KUAISHOU_WINDOW_PLUGIN.md)。
- **仍有限制**：仅同机 Windows；缓存格式/位置会随微信版本变化；当前商品归属依赖 sellerId + 轮播位数量启发式，同店铺多商品缓存混合时可能拒绝媒体或（数量恰好相同）不够确定；未覆盖其它微信版本、其它 Windows 缩放、其它媒体 host/多清晰度；具体 SKU 规格/条码/分款库存/价格、品牌、类目、平台规格不提供；不自动保存/发布。§16.4 中“不下载图片/视频、图片视频为空”的描述属于 v0.18.0 历史基线，v0.19.0 以本节为准。

## 17. v0.20.0：下发商品复制本地 + 商品列表摘要/聚合读取

### 17.1 `POST /api/products/{id}/copy-local` — 复制为本地可编辑草稿

- **路径/权限**：`POST /api/products/{id}/copy-local`，无请求体、无查询参数；`product:write`（未登录 401，缺权限 403）。`id` 为源商品主键（路径参数）。
- **可见性/错误**：源商品须在当前用户汇报链数据范围内，或已直接下发给当前用户；否则 404 `商品不存在或无权访问`。已归档源返回 400 `已归档商品不能复制为本地商品`。
- **成功响应**：HTTP 200 / `code=0`，`data` 为 `ProductDetailResponse`（新副本）：新 `id`/新 `productNo`（`P<UTC日期>-<8位>`）、`ownerId=当前用户`、`ownerName=当前用户显示名`、`orgId=当前用户组织`、`status="DRAFT"`、`manageable=true`、`distributed=false`、`distributedByName=null`。
- **复制内容**：`title / listingTitle / listingQuantity / subtitle / categoryName / brand / description / stockCode / mainImageUrl / promoVideoUrl / images[] / attributes{} / platformSpecs{DOUYIN|WECHAT|KUAISHOU} / listingPlatform / sourcePlatform / sourceProductId / skus[]`（skuCode、name、price、stock、attributes；新主键）与 `wechatInfo` 的可见字段。`wechatInfo` 中 `_` 开头的内部上传/复用缓存不会复制（副本首次同步时可能需重新上传素材）。媒体 URL 原样引用，不复制/转码 Goods 文件。
- **不复制**：`product_distribution` 记录（副本不自动再授权）、`publish_task`、`product_listing`、`wechat_sync_job`、网络传输身份 `networkUid/origin*/received*`。**不调用微信同步**；复制成功后用户随后显式调用既有 `PUT /api/products/{id}` 保存副本时，仍按当前商品保存流程处理（默认异步 enqueue/同步模式直接 sync）。
- **原商品不变**：不修改源标题/价格/版本/更新时间，不改变源下发关系。副本是独立商品，不跟随源更新也不回写源。
- **权限边界**：MEMBER 有 `product:write` 但无 `product:delete`：可复制并编辑自己的副本，但不能删除；UI「复制本地」按钮只显示在 `distributed=true`、未归档且有 `product:write` 的行，API 支持任何可见未归档商品。
- **前端流程**：确认框「复制为本地商品」/按钮「复制为本地草稿」→ `POST` 成功 toast `已复制为本地草稿 <productNo>，现在可修改并保存` → `load()` 后自动 `openEdit` 打开副本编辑弹窗。取消不调用接口。

```http
POST /api/products/27285310105456/copy-local
Authorization: Bearer <token>

200 OK
{
  "code": 0,
  "message": "ok",
  "data": {
    "id": 123,
    "productNo": "P20261226-1A2B3C4D",
    "title": "原商品标题",
    "listingTitle": "原上架标题",
    "listingQuantity": 37,
    "status": "DRAFT",
    "ownerId": 5,
    "ownerName": "一组组员",
    "manageable": true,
    "distributed": false,
    "distributedByName": null,
    "skus": [{"id": 456, "skuCode": "SKU-A", "name": "红色 S", "price": 99.50, "stock": 3, "attributes": {"颜色": "红色"}}],
    "wechatInfo": {"title": "微信可见标题"}
  }
}
```

### 17.2 `GET /api/products`（同一路径、响应契约不变；v0.20.0 读取优化）

- 响应仍 `PageResponse<ProductSummaryResponse>`：`items[]` 与之前一致的 id/productNo/title/listingTitle/listingQuantity/stockCode/stockQuantity/categoryName/brand/mainImageUrl/promoVideoUrl/status/listingPlatform/skuCount/minPrice/maxPrice/ownerId/ownerName/orgId/orgName/createdAt/updatedAt/manageable/distributed/distributedByName；分页/筛选/排序参数不变。
- 后端现在只投影 16 个摘要列，不把 description(TEXT)/images/attributes/platformSpecs/wechatInfo 等大字段读入内存；SKU 统计改 `ProductSkuRepository.summarizeByProductIds`（count/min/max/sum，一次 GROUP BY）不加载 SKU 实体；`visibleProductsSpec` 把直接下发用 `ProductDistribution.productId` 子查询并入 OR 条件；下发记录按当前页商品 ID 查询；用户/组织显示名按当前页涉及的 ID 批量查询。`GET /api/products/{id}` 等详情名称也按需查询。
- 无新参数、无新权限、无迁移；老调用方/字段兼容。夹具实测见 [VERIFICATION.md](./VERIFICATION.md) §4.2：同页 50 条重数据 实体加载 1068→18、集合 52→2、中位 70.0→40.5 ms（非生产压测）。

### 17.3 计数与验证

- 端点总数 **62 = 58 业务 + 4 系统；13 公开 / 49 需鉴权**；Flyway **V1–V9** 无新迁移；`frontend/src/data/apiList.ts` 新增第 62 条 `POST /api/products/{id}/copy-local` 条目的权限/响应/语义说明。前端不新增依赖。
- 验证：`mvn -B test` **90 tests / 25 类**全通过（新增复制集成 2 例与列表效率 1 例）；`pnpm run build` 1759 modules / 7.49s；隔离测试库真实浏览器 E2E **7/7，browserErrors=0**；默认 v0.20.0 smoke **8/8**，纯文字 UI 回归 4/4；安装包 `ProductWarehouse-Setup-0.20.0.exe` 118,792,538 B / SHA-256 `f0aca4a7ce2c728a6fc5d5d842e7cac0e1c881304a19263947da1b2c9c751b21`（仅构建/哈希核对，未安装交互验收）。详见 [VERIFICATION.md](./VERIFICATION.md) §1–§4。

## 18. v0.21.0：单管理员 admin/123456、去快捷登录与用户修改/删除

### 18.1 初始账号与登录页

- 初始/升级后的单机默认库**只保留管理员账号** `admin`（显示名系统管理员，登录名不可改）密码 `123456`，角色 ADMIN（受保护）；全新库只创建「总部」组织、15 权限、4 角色与 admin，不种演示店铺/商品/下发。
- 登录页删除演示账号数组、快捷登录函数与一键登录卡片，用户名/密码输入框默认空，不再预填/硬编码旧演示密码；`POST /api/auth/login` 仍需 `{ "username": "admin", "password": "123456" }`。旧密码 `Admin@123456` 在升级后的默认库返回 401。
- 旧默认库若恰好有 `supervisor/leader/leader2/member/member2` 这 5 个演示账号（加 admin），首次 v0.21.0 启动执行一次性归并：其商品/店铺/发布任务 owner/org 转给 admin，删除涉及它们的商品/店铺下发关系与账号，admin 密码重置为 `123456`。只精确匹配旧五账号集合，避免重启误删管理员新建的账号。升级前默认库已备份（本地 logs/backup）。
- `GET /api/users` 不变（`user:read`）；新库首启仅一条 `admin`、roles=["ADMIN"]、status="ACTIVE"。PW-LAN 网络账号目录的“仅填登录名”仍只在网络模式显示。

### 18.2 `PUT /api/users/{id}` — 修改成员资料（单机）

- 权限：`user:manage`（ADMIN/SUPERVISOR/TEAM_LEAD；MEMBER 403）。路径 id 为目标成员主键。
- 目标必须在当前用户的可见汇报链范围；不能修改自己（409 `不能修改当前登录账号`）；不能修改管理员（403 `管理员账号受保护，不能修改或删除`）；不可见/不存在 404 `成员不存在或无权管理`。网络模式返回 400（认证助手/网络管理端处理）。
- 请求体 `UpdateUserRequest`：
  - `displayName` string 必填（@NotBlank，≤60）；
  - `password` string 可省略/空串/null（不修改）；非空须 `^(?=.*[A-Za-z])(?=.*\d).{8,64}$`，弱密码/长度不符返回 400。
- 仅更新 displayName 与（可选）BCrypt 密码 hash；登录用户名、角色、直属上级、归属组织不能在此改。响应 HTTP 200 / `code=0` 的 `UserSummaryResponse`（id、username、displayName、orgId、orgName、status、roles、parentId、parentName、createdAt）。密码重置后旧密码立即失效，已签发 JWT 到期前仍可能有效。

```http
PUT /api/users/12
Authorization: Bearer <token>
Content-Type: application/json

{ "displayName": "张三（运营主管）", "password": "NewPass@456" }

200 OK
{ "code": 0, "message": "ok",
  "data": { "id": 12, "username": "zhangsan", "displayName": "张三（运营主管）",
            "orgId": 1, "orgName": "总部", "status": "ACTIVE",
            "roles": ["SUPERVISOR"], "parentId": 1, "parentName": "系统管理员" } }
```

### 18.3 `DELETE /api/users/{id}` — 删除成员账号（单机）

- 权限/可见性/管理员/自己保护同 §18.2：`user:manage`；不能删除自己（409 `不能删除当前登录账号`）或管理员（403）；不可见 404；网络模式 400。
- 依赖保护（依次检查，命中任一项返回 HTTP 409 并说明数量，不修改/转移任何业务资产）：
  1. 仍有下级账号：`该成员名下仍有 N 个下级账号，请先删除或处理下级账号`；
  2. 名下仍有商品：`该成员名下仍有 N 个商品，请先删除或转移这些商品后再删除账号`；
  3. 名下仍有店铺：`该成员名下仍有 N 家店铺，请先删除或转移这些店铺后再删除账号`；
  4. 名下仍有发布任务：`该成员名下仍有 N 条发布任务，请先处理这些任务后再删除账号`。
- 通过后：删除该成员作为 from/to 的 `product_distribution` 与 `shop_distribution`（相关下发授权），删除 sys_user（角色关联级联；network_account 由数据库外键级联）；返回 HTTP 200 / code=0 / data=null。被删账号不能登录，名下业务被前置保护不会被静默删除。若只想禁止登录保留记录，用既有 `PATCH /api/users/{id}/status` 停用（级联停用下级；启用需上级全活跃；不能停用自己/管理员）。

### 18.4 前端人员管理与安全边界

- `PUT/DELETE` 两个新端点在 `frontend/src/data/apiList.ts` 有独立条目（组织与用户组）；`api/user.ts` 对应 `update/remove`。`UsersView.vue` 在可管理成员行（非自己、非 ADMIN、单机、user:manage）显示「编辑」「停用/启用」「删除」；「编辑成员」弹窗显示只读用户名/上级、可改姓名和可选新密码+确认新密码；删除有二次确认（提示不可恢复、依赖保护）。管理员/当前账号行只显示「当前账号」或「受保护」，无操作。
- 端点总数 **64 = 60 业务 + 4 系统；13 公开 / 51 需鉴权**；无新增迁移（V1–V9）。与本版无关的 v0.20 复制本地/列表优化接口保持：`POST /api/products/{id}/copy-local`（product:write）、`GET /api/products` 响应契约不变。完整操作步骤见 [USER_GUIDE.md](./USER_GUIDE.md)。
- 验证（v0.21.0）：后端子全量 **92 tests / 26 类**；新增 `UserManagementIntegrationTest` 2 例覆盖改名不改密码仍可登录、重置后旧密码 401/新密码 200、弱密码 400、自改/自删 409、管理员 403、MEMBER 403、下级/商品依赖 409、ADMIN 处理资产后可删。默认库升级后仅 admin、旧密码 401、新密码 200、5 商品/4 店铺归 admin（smoke **8/8**）。浏览器 E2E **9/9，browserErrors=0**。详见 [VERIFICATION.md](./VERIFICATION.md) §1/§4；安装包 v0.21.0 只看构建/哈希/manifest（未重复安装验收）。
