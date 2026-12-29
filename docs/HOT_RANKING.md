# 官方商城选品、链接解析与关键词查找（v0.16.0）

> **v0.14.0 更新（2026-12-24，优先于下文旧契约）**：拼多多关键词查找的整个客户端已替换为用户指定移动商城的网页搜索结果，不再调用多多进宝 `pdd.ddk.goods.search`、不再签名或使用 DDK 凭据。服务端以 `GET {APP_PINDUODUO_BASE_URL:https://mobile.yangkeduo.com}/search_result.html?search_key=...` 读取页面 SSR `window.rawData.stores.store.data.ssrListData.list`，配置私密 `APP_PINDUODUO_H5_COOKIE` 及可选 `APP_PINDUODUO_H5_USER_AGENT`。只提供首屏（`hasMore=false`，无网页版加载更多），过滤 `needAdLogo=true` 的显式广告；真实价格字段 `price` 分、`priceInfo` 页面展示价文本，销量为 `salesTip` 原文，佣金保持 null，不补造店铺名、图集、视频、品牌、类目。用户指定门户 URL 仍作 `sourceUrl`/商城入口，搜索实际请求移动商城搜索页。登录过期返回配置指引；安全验证/重定向明确报错，不自动破解或绕过。真实 Chrome 人工核验了页面返回结果，但默认服务端无有效 H5 会话、未完成真实后端联调；以下 §9.3 的 DDK 字段与签名是 v0.13 历史基线，不再适用。
>
> **v0.16.0 更新（当前，先读此处）**：对应用户指定移动商城主页，采集弹窗新增第四个「拼多多移动商城」入口；`POST /api/hot-products/resolve-link` 现在可读取复制的拼多多移动商品详情链接或分享文案，由服务端使用 `APP_PINDUODUO_H5_COOKIE` 读取公开 SSR 信息并将页面真实返回的主图/详情图/视频下载到 Goods 独立目录。该入口仅供采集，`sourcePlatform=null`，不新增拼多多发布平台或适配器。缺会话/安全验证页明确提示，不绕验证码。默认真实会话未配置、线上验证边界与 v0.14 相同；当前架构见 [ARCHITECTURE.md §23](./ARCHITECTURE.md)、验证见 [VERIFICATION.md](./VERIFICATION.md)。以下 v0.14 及更早说明为历史基线。

> **v0.13.1 更新（2026-12-24）**：拼多多关键词候选 `sourceUrl` 与诊断 `storefrontUrl` 从通用主页改为用户指定的 `https://mobile.yangkeduo.com/portal.html?page_id=10002_1798110694639_mhv3fwa564&is_back=1&bsch_is_search_mall=&bsch_show_active_page=`；前端关键词面板增加「打开拼多多商城入口」。该门户匿名访问是推荐流，搜索会跳登录，因此仅作来源入口，**不作为关键词搜索结果接口**；关键词仍由多多进宝开放 API 获取并需真实凭据。目录哈希继续使用旧内部身份以保持唯一与向后兼容，不使用新门户 URL。当前运行/测试以 [VERIFICATION.md](./VERIFICATION.md) 与 [ARCHITECTURE.md §21](./ARCHITECTURE.md) 为准。

> **v0.13.0 更新（2026-12-24）**：新增 `GET /api/hot-products/search/providers`，在真正搜索前可查询快手/拼多多哪个渠道已配置、缺少哪些服务端环境变量及安全基础 URL；只报告状态，不返回任何密钥。搜索仍只经官方开放平台客户端与凭据配置；未提供真实凭据时明确提示，不把本地契约桩当线上联调成功。保存后的微信异步同步/重试属于商品仓库流程（见 [ARCHITECTURE §20](./ARCHITECTURE.md)），不改变关键词查找、来源主页或批量带入规则。运行态、测试与边界以 [VERIFICATION.md](./VERIFICATION.md) 为准；下文 §9 保持 v0.11/v0.12 搜索契约说明并继续适用。

> 本文原先描述 v0.5.0 的「实时榜单 Feed / OKDATA / DEMO 降级」方案。v0.7.0 改为**商城主页入口 + 复制官方公开商品链接解析**；旧实时榜单接口、OKDATA / normalized Feed 适配器、`APP_HOT_MODE` 与各平台的 `APP_HOT_*_URL` 已从代码移除。v0.10.x 加强公开页 Goods 下载与微信同步（§3.3 与 [ARCHITECTURE.md §17](./ARCHITECTURE.md)）。v0.11.0 新增快手小店 / 拼多多关键词直接查找、跨页多选、批量采集素材并逐件带入新建商品表单（§9）。**v0.12.0 将搜索结果来源改为对应商城主页，Goods 目录身份与展示地址解耦，并落地搜索公共 HTTP 边界、gzip、轮询合并与批量列表刷新；性能审计见 [PERFORMANCE_AUDIT.md](./PERFORMANCE_AUDIT.md)。** 关键词查找走官方开放平台接口并需要服务端凭据，与三平台公开链接解析相互独立。当前架构与边界以 [ARCHITECTURE.md §19](./ARCHITECTURE.md) 和 [VERIFICATION.md](./VERIFICATION.md) 为准。**真实快手 / 拼多多凭据与线上响应尚未验收，只用本地契约桩 / 隔离 Edge E2E；不是实时榜单，也不保证平台素材字段齐全。**

## 1. 现在到底做什么

```text
打开官方商城主页（抖音 / 微信 / 快手）
        ↓ 用户自己搜索、进入商品详情
复制浏览器地址栏链接 / App 分享链接或分享文案
        ↓ 前端粘贴（可点「粘贴剪贴板」）
POST /api/hot-products/resolve-link
        ↓ 后端校验官方域名、公网地址、重定向与响应上限
GET 官方公开商品 HTML → 解析公开字段与可见媒体候选
        ↓ 服务端安全下载白名单主图 / 详情图 / 视频到 Goods/<标题片段_来源短哈希>/
返回 HotLinkProduct（含目录、assets、warnings；不保存商品业务数据）
用户核对 →「应用到新建表单」或编辑时「导入素材到当前商品」→ 补全价格 / 库存 / SKU → 自行保存商品
```

- **不是实时热榜**：系统不再聚合销量榜、排名、热度指数，不接入 OKDATA、不轮询第三方数据源。
- **不是爬虫绕过**：不登录平台账号、不携带 Cookie、不使用验证码识别、不调用商家后台私有接口；只读取无需登录即可访问的官方公开商品页。
- **不编造商品字段**：页面没有公开的价格、库存、规格、SKU 不自动生成。页面未展示价格时 `price=null`，前端表单留空并提示人工填写；规格 / 库存由用户在上架前核对。
- **不自动保存商品**：解析只在 `Goods/` 保存实际下载成功的素材并生成草稿映射；只有用户点击创建 / 保存后才会写入或修改商品业务数据。编辑态带入只更新当前宣传素材，不自动覆盖 SKU / 规格 / 规则资料。
- **v0.11.0 起双模式（v0.12.0 修订来源地址）**：上述官方链接采集继续用于抖音 / 微信 / 快手；弹窗另一 tab「关键词查找」选择快手小店或拼多多，输入关键词直接获取候选，可跨页勾选最多 30 件并批量采集。两来源使用同一交互 / 会话 / Goods 逻辑，不等于两个平台都能发布；拼多多只做选品素材，不新增 `PlatformType`。新查找的契约、会话、批量和限制集中在 §9，v0.12 的主页来源与目录身份见 §9.5。

## 2. 官方商城入口

```http
GET /api/hot-products/portals
Authorization: Bearer <token>
```

需要 `product:write` 权限（管理员 / 主管 / 组长 / 组员都有分配商品权限，具体以角色种子为准；未登录 401）。

响应 `data` 为数组：

| platform | title | homeUrl | description 摘要 |
| --- | --- | --- | --- |
| `DOUYIN` | 抖音商城 | `https://www.douyin.com/` | 打开抖音官方入口，登录后进入「商城」搜索商品；复制详情页地址或分享链接 |
| `WECHAT` | 微信小店 | `https://store.weixin.qq.com/shop` | 打开微信小店官方商城，搜索并进入商品详情页，公开商品页可直接读取标题、主图与店铺 |
| `KUAISHOU` | 快手小店 | `https://www.kwaixiaodian.com/` | 打开快手电商官方入口，或在快手 App 内进入小店搜索商品，复制商品分享链接 |

每个对象字段：`platform`、`platformLabel`、`title`、`homeUrl`、`description`。前端 `HotCollectDialog.vue` 会把三张卡片都列出来，当前选中平台高亮并对齐输入框下方的解析平台；卡片用 `target="_blank" rel="noopener noreferrer"` 打开主页，由用户自行完成搜索和复制。

## 3. 解析官方商品链接

```http
POST /api/hot-products/resolve-link
Content-Type: application/json
Authorization: Bearer <token>

{ "url": "【商品分享】我推荐… https://store.weixin.qq.com/shop/a/xxxxxxxx 复制链接打开" }
```

- 请求字段 `url`：必填字符串；整段粘贴内容 ≤4000 字符；后端提取第一个 `http(s)://` 链接（或开头是无 scheme 的官方地址则自动补 `https://`），并去掉末尾常见中英文标点；提取后的链接 ≤2000 字符。
- 前端会把粘贴内容 trim 到 4000 字符内；空内容、无链接、非官方链接在前端或后端都会显示中文原因。
- 该接口不保存商品业务数据，但 v0.10.0 会在 `Goods/` 下写入实际成功下载的素材目录与文件；不要求用户在服务端保存采集平台账号。

### 3.1 响应 `HotLinkProduct`

| 字段 | 说明 |
| --- | --- |
| `platform` / `platformLabel` | `DOUYIN` / `WECHAT` / `KUAISHOU` 及中文名 |
| `provider` | 固定 `官方商城公开商品页` |
| `dataSource` | 固定 `OFFICIAL_LINK`（不是 `LIVE` / `DEMO` 热榜） |
| `sourceUrl` | 最终解析的官方页面 URL |
| `externalId` | 微信公开数据中的商品标识（如存在）；不存在则 `null` |
| `title` / `listingTitle` | 公开商品标题；同时作为仓库名称与上架名称初始值，用户可改 |
| `shopName` / `brand` / `categoryName` / `description` | 页面公开时返回；未展示为 `null` |
| `price` | 页面 JSON-LD 等明确公开的价格数字；未公开展示为 `null` |
| `mainImageUrl` / `detailImages` | 公开主图 / 图集 URL（http/https 或站内相对转绝对）；不生成不存在的图 |
| `videoUrls` | 公开页面中实际存在的直接视频文件 URL（去重；没有则空数组） |
| `attributes` | 公开附加属性（例如 `微信小店商品标识`）；没有时为空对象 |
| `warnings` | 人工核实提示数组（如未公开价格、规格库存需核对） |
| `resolvedAt` | 后端解析时间（Instant，UTC） |
| `goodsFolder` | 成功创建 / 复用的独立素材目录名（标题前 28 个 code point + `_` + 来源 URL 的 SHA-256 前 10 hex）；无素材时可能为 `null` |
| `assets` | `HotLinkAsset[]`：已落盘成功项，每项 `{kind,role,fileName,relativePath,url,sourceUrl,sizeBytes}`；`kind=IMAGE|VIDEO`，`role=MAIN|DETAIL|VIDEO`；`url` 为 `/api/goods/files/<folder>/<file>` |
| `downloadWarnings` | 个别下载 / 校验失败原因、无可用素材时的明确提示；失败不影响已成功素材 |

> 该结构不是 `HotProductCandidate`：没有热度、排名、销量或 SKU 草稿；未公开的字段保持空。v0.10 的 `assets` 只列实际成功下载并验证过的文件，不编造视频或详情图。前端 `HotCollectDialog` 与 `ProductsView.applyOfficialLink()` 已适配；不是可配置实时榜单接口。

### 3.2 解析优先级与平台边界

- **微信小店**：解析公开页面内嵌的公开商品数据（`window.data` 的 `resp/productInfo/posterImageUrl` 等形态），可得到标题、店铺、主图、标识；未公开价格时为 `null`。2026-12-22 对 `store.weixin.qq.com/shop/a/...` 的公开样例可读标题 / 店铺 / 主图；**v0.10.0 再次实测的公开响应只给一张 poster，未暴露详情图或视频**，本版尊重实际响应并给导出提示，不绕登录、不执行页面 JS、不读取商家私有商品接口。带 `window.data` 多图 / 视频 / 封面 / HTML 媒体 / 图标排除的情况由脱敏本地夹具与 `OfficialProductParserTest` 覆盖；不能保证任意链接都有完整详情媒体。
- **通用兜底**：`schema.org` JSON-LD（`Product` / `Offer`，含 `offers.price`、`image`、`brand`、`category` 等）与 Open Graph / `<title>` / meta 描述；非法或 `javascript:` 等图片 URL 会被过滤。
- **抖音 / 快手**：仅允许官方域名；解析走公开 meta / JSON-LD 等通用路径以及平台可解析结构；如果页面由客户端渲染、需要登录、需要验证码或没有可用公开字段，会返回 422 的明确解析失败，不猜测。**本机未对真实抖音 / 快手商品页进行外网联调**；单测覆盖了模拟 HTML、坏数据回退与泛化标题拒绝。
- 反例：仅返回登录页 / 验证页 / 脚本壳或只有泛化站点标题的 HTML 不视为解析成功；微信响应里已下架 / 无效商品按官方错误提示返回 422。

### 3.3 Goods 素材下载与安全边界（v0.10.0）

- **独立目录**：`GoodsMediaService.download(HotLinkProduct)`（由 `HotProductLinkService` 在解析后调用）在 `app.goods.storage-dir`（默认相对后端 cwd `../Goods`，一键启动即项目根 `Goods/`；`APP_GOODS_STORAGE_DIR` 可覆盖）创建 `<清理后的标题前 28 个 code point>_<SHA-256(sourceUrl) 前 10 hex>/`。每个不同商品链接有自己的目录；同一链接重复解析复用并先清理该目录内本服务生成的旧 `main|detail|video-NN.<ext>` 文件，不删除其他目录或用户文件。Windows 非法字符 / 控制字符会被替换，目录名从不使用原始 URL / 用户文件名直接拼路径。
- **命名与限制**：主图保存为 `main-01.<ext>`；其余详情图保存为 `detail-01…`，最多保留前 50 张（主图也计入总图预算）；视频保存为 `video-01…`，最多 5 个。已下载成功字节不改写；返回原字节大小。主图 / 详情 / 视频逐个处理，个别失败写 `downloadWarnings`（“素材未下载（ROLE）：原因”），不因一个坏链接废止全部成功项；完全无可用项时返回 `assets=[]` 并明确 warning，不冒充成功。
- **只读公开可见媒体**：解析器对微信结构化数据按图片 / 视频相关键递归并有界收集（排除头像 / Logo / 图标 / 二维码 / 表情 / 徽章），对 HTML `<img>` / `<video>` 只接受内置可信微信 CDN 域名；通用路径从 Open Graph / JSON-LD 取图与直接文件视频。不调用需要登录的卖家后台，不下载页面脚本中动态拼接的不可见素材，不绕过防盗链 / 付费或登录。
- **SSRF 与目标校验**：下载 URL 只允许 `http` / `https`、无 userinfo / `@` authority；生产只允许默认 / 80 / 443 端口，DNS 解析出的每一个地址都拒绝回环、私网、链路本地、CGNAT、多播 / 保留段；手动跟随重定向最多 `app.goods.max-redirects=3` 跳并逐跳重新验证；JDK `HttpClient` 不自动重定向、不发送认证 Cookie 或商家凭据。`app.goods.allow-private-hosts=true` 仅用于自动化夹具访问本地 HttpServer，生产必须关闭。下载本身没有额外“仅微信 CDN”白名单，故以 DNS / IP / 端口 / 大小 / 类型等边界防 SSRF 与资源滥用。
- **大小与文件类型**：超时 `app.goods.timeout-seconds=45`；图片上限默认 30MB（`APP_GOODS_MAX_IMAGE_BYTES=31457280`），视频上限默认 300MB（`APP_GOODS_MAX_VIDEO_BYTES=314572800`）；声明 Content-Length 或实读超限拒绝；拒绝 HTML / JSON 响应；读取头 16 字节魔数核对 PNG / JPEG / GIF / WEBP / BMP / MP4 / MOV / WEBM，且必须与期望图片 / 视频类别一致（伪装视频的 PNG 会拒绝）。写同目录临时 `.part`，流式读完并核对后再原子替换；失败清理临时文件。最终扩展名由检测结果决定，不用远端文件名。
- **静态读取与复用**：`GoodsResourceConfig` 把只读公开资源 `/api/goods/files/**` 映射到 Goods 根（7 天缓存），`SecurityConfig` GET 允许公开读取（不列目录、不写入）。`GoodsMediaService.resolveLocalFile(url)` 只接受该前缀下的 `<folder>/<file>` 两段，拒绝 `?` / `#` / 编码后路径分隔符或 `..`，规范化后必须仍在 Goods 根且是普通文件。微信图片同步与头图视频上传仅通过该解析方法读取 Goods 内的本地文件，拒绝任意路径；外部 URL 不会被服务器直接当文件读取。
- **微信图片 / 视频使用**：Goods 下载支持 GIF / BMP 等，但微信图片官方上传为 BMP / JPG / PNG / WEBP；同步时 GIF 用首帧转 PNG（仅内存、Goods 原件不改、不保留动画），其他按魔数校验与尺寸读取后上传。商品级宣传视频仅接受本机媒体库或 Goods 的 MP4；由 `WeChatProductSyncService` 调官方视频分片上传换临时 `video_url`，细节及未线上验证边界见 [ARCHITECTURE.md §17.5](./ARCHITECTURE.md)。下载的图可来自公开页，但上架前仍须确认授权与真实商品 / 价格 / 规格。

## 4. 允许的官方域名

| 平台 | 允许域名（含任意子域，例如 `www.douyin.com`） |
| --- | --- |
| 抖音商城 | `douyin.com`、`jinritemai.com` |
| 微信小店 | `store.weixin.qq.com` |
| 快手小店 | `kwaixiaodian.com`、`kwaishop.com`、`kuaishou.com` |

- 只在**域名点边界**后缀匹配：`evil-douyin.com`、`douyin.com.evil.example` 不匹配；末尾根点会归一化。
- 输入 URL 的平台由域名决定；前端当前选中的平台只用于提示，不改变解析出的 `platform`。
- 仅支持 `http` / `https`；拒绝带 `user:pass@` 用户信息、无 host、非标准端口（仅允许默认 / 80 / 443）；仅允许公网地址，解析出回环、私网、链路本地、CGNAT、组播、保留地址、IPv6 ULA 或 IPv4-mapped 内网地址均拒绝（SSRF 防护）。
- `APP_HOT_ALLOW_PRIVATE_HOSTS=true` 是仅供自动化测试访问本地 HTTP 夹具的逃逸开关，生产必须为 `false`。

## 5. 重定向、超时与大小

- 使用 JDK `HttpClient`，不自动跟随重定向；手动最多跟随 `app.hot.max-redirects=3` 次；每个 `Location` 都重新做域名、平台一致性、端口、用户信息、公网 IP 校验。跨平台、非官方跳转直接停止解析。
- 连接 / 请求超时 `app.hot.timeout-seconds=8`；响应内容仅 HTML / XHTML（无 Content-Type 时按内容解析）；空响应 422。
- 响应体最大 `app.hot.max-response-bytes=2097152`（2MB）；声明或实际超出返回 413。
- 请求头为普通浏览器公开页面 GET（UA / Accept HTML / Accept-Language 中文）；不发送 Cookie / Authorization。域名通过 DNS 解析后再检查 IP，存在 DNS rebinding 的理论残余风险，生产建议出站白名单 + 固定解析或反向代理防护。

### 环境变量

| 变量 | 默认 | 说明 |
| --- | --- | --- |
| `APP_HOT_TIMEOUT_SECONDS` | `8` | 抓取超时（秒） |
| `APP_HOT_MAX_REDIRECTS` | `3` | 最大重定向次数 |
| `APP_HOT_MAX_RESPONSE_BYTES` | `2097152` | 响应体上限（2MB） |
| `APP_HOT_ALLOW_PRIVATE_HOSTS` | `false` | 测试逃逸开关；生产保持 false |

Goods 下载另用 `app.goods.*`：`APP_GOODS_STORAGE_DIR`（默认 `../Goods`）、`APP_GOODS_TIMEOUT_SECONDS`（45）、`APP_GOODS_MAX_IMAGE_BYTES`（31457280）、`APP_GOODS_MAX_VIDEO_BYTES`（314572800）；`app.goods.max-redirects` 默认 3、`allow-private-hosts` 默认 false 为 Spring 属性（后者仅测试使用）。详见 README §7。

旧 `APP_HOT_KUAISHOU_*`、`APP_HOT_DOUYIN_*`、`APP_HOT_WECHAT_*`、`APP_HOT_MODE`、`APP_HOT_FALLBACK_TO_DEMO`、`OKDATA_API_KEY` 已彻底不再使用；如仍存在于本机 `.env`，不会被读取，可清理。

## 6. 错误码与示例

| HTTP | 场景 | 示例信息 |
| --- | --- | --- |
| 400 | 空请求 / 无链接 / 超长 / 格式错 / scheme 非 http(s) / 非官方域名 / 内网地址 / 非标准端口 / 重定向跨平台 | `仅支持抖音商城、微信小店、快手小店的官方商品网页链接，当前域名不在官方范围内。`、`商品链接指向内网或保留地址，已拒绝访问。` |
| 401 / 403 | 未登录 / 缺少 `product:write` | 统一鉴权错误 |
| 413 | 页面超过 2MB | `官方页面内容过大，无法解析。请粘贴具体商品详情页链接。` |
| 422 | 404/410、非 HTML、空页面、页面已下架 / 无效 / 没有可解析商品字段 | `该链接返回的不是官方商品网页，无法解析。请复制商品详情页的网址。` 等 |
| 502 | 无法连接、DNS 失败、重定向过多 / 无效、上游其他非 2xx | `无法访问官方商城页面，请检查网络或稍后重试。` |
| 504 | 读取超时 | `读取官方商城页面超时，请稍后重试。` |

```powershell
$login = Invoke-RestMethod -Method Post -Uri 'http://127.0.0.1:8080/api/auth/login' `
  -ContentType 'application/json' -Body (@{ username='admin'; password='Admin@123456' } | ConvertTo-Json)
$h = @{ Authorization = 'Bearer ' + $login.data.accessToken }
Invoke-RestMethod 'http://127.0.0.1:8080/api/hot-products/portals' -Headers $h
$body = @{ url = 'https://store.weixin.qq.com/shop/a/<商品公开标识>' } | ConvertTo-Json
Invoke-RestMethod -Method Post 'http://127.0.0.1:8080/api/hot-products/resolve-link' -Headers $h -ContentType 'application/json' -Body $body
```

响应统一外层 `{ code, message, data, timestamp }`；`data` 为上面的 `HotLinkProduct`。

## 7. 前端交互

- 商品仓库顶部按钮 **「热门采集」** → `HotCollectDialog.vue`（标题“热门商品采集 · 官方商城选品”）。
- 第 1 步三张商城主页卡片；第 2 步粘贴链接 / 分享文案或点「粘贴剪贴板」→「解析商品链接」；失败显示红色原因框。
- 第 3 步展示解析结果的公开字段与警告；v0.10.0 优先用已下载的本地主图做预览，显示图片 / 视频数量、绿色“商品素材已保存”目录 `Goods/<goodsFolder>/`、各角色已下载数量；个别失败与限制显示在 `downloadWarnings`。无素材时明确提示需手工上传，不伪造成功。解析成功后自动滚动到结果区。
- 新建路径按钮「应用到新建商品表单」：填标题（仓库 / 上架）、主图 / 图库优先本机 Goods 素材、宣传视频取首个 Goods 视频、品牌 / 分类 / 描述 / 属性 / 公开价格（若有），并将本机图片同时带入 `wechatInfo.headImagesText`（前 9）与 `descriptionImagesText`（前 50）；上架数量默认 100 由用户改，上架前须补足官方主图 3–9 张等校验。
- 编辑路径：在编辑已有商品的弹框内点「采集链接素材」打开采集窗，解析后点「导入素材到当前商品」。只更新当前主图、图库、宣传视频及微信对应主图 / 详情图字段，不重置已有标题、SKU 编码 / 价格 / 库存、类目规则值、账号绑定与账号模板售后；最终仍要用户点击保存修改才会入库 / 同步。
- SKU / 库存 / 规格等未公开字段需手工补；本机 Goods 文件通过系统静态路由读取，不依赖原站 CORS 或签名有效期。Goods 是服务器生成的商品图片 / 视频，不是可任意上传下载的共享盘；公开静态读意味着知道 URL 者能读取，目录哈希不当作权限控制。保存 / 导出后请遵守素材来源授权，不将受限素材用于再分发。
- **v0.11.0 关键词模式**：`HotCollectDialog.vue` 顶部切至「关键词查找」，`HotSearchPanel.vue` 默认快手小店，可切拼多多；关键词空时按钮禁用。结果为可滚动卡片（缩略图、标题、价格 / 原价、佣金率约数、店铺、销量、分类、字符串 ID、来源链接、warnings）；可跨「加载更多」保留勾选，全选已加载 / 清空已选 / 单项取消 / 达到 30 提示；底部显示 `已选 N / 30` 与「批量采集并带入表单 (N)」。搜索或采集失败保留当前界面和已选并给中文原因；未配凭据提示去 `.env` 配置后重启，不需要用户把密钥填进页面。
- **带入表单**：批量采集成功后关闭搜索窗并打开新建商品；顶部绿色「批量采集 1 / N」条显示当前标题、已创建 / 已跳过数。第一件自动映射参考价、标题、描述、属性与 Goods 本地图 / 视频；快手 `sourcePlatform=KUAISHOU`（仅素材来源，不代表真实发布），拼多多 `sourcePlatform=null` 且界面明示仅采集。保存当前件成功才自动载入下一件并递增已创建数；可「跳过此件」；「退出批次」/ 取消不保存当前编辑并说明其余未保存数，已创建商品保留。队列仅前端内存，关闭 / 重开 / 编辑或普通新建立即清空，无后台草稿。微信 3–9 主图、类目规则、额外服务、SKU 价格 / 库存 / 编码仍需人工补齐并走原校验，不自动创建或发布；编辑已有商品时关键词 tab 只显示使用说明，不覆盖已有规格，请取消编辑后用新建，或切官方链接采集只改素材。快手 / 拼多多真实发布仍不在本轮已实现或已验收范围。

## 8. 验证与测试证据

- `OfficialProductParserTest`（**11**，纯单测）：既有 10 项保持；新增微信 `window.data` 图集 / 视频 / 封面 / 分享图 / HTML 媒体收集与品牌图标排除且不编造价格 / 库存 / SKU。
- `GoodsMediaIntegrationTest`（**3**，SpringBootTest + 本地 HttpServer）：独立 `Goods/<folder>/` 落盘、PNG/JPG/WEBP/MP4 原字节与角色命名、静态 GET、去重 / 跳过坏素材及 warning、同来源重下清理旧生成文件与不同来源分目录、完全无可用素材 warning、生产模式拒绝私网 / 非默认端口、`resolveLocalFile` 拒绝路径穿越；测试根目录在隔离临时目录。
- `OfficialHotProductLinkIntegrationTest`（3，真实宿主后端测试）：`GET /portals` 三平台与 URL 正确；未登录 401；`resolve-link` 对空 / 无链接 / 非官方 / 伪造域 / userinfo 等返回 400 且不发起外部请求。
- 真实外网（历史）：本机 2026-12-22 用微信小店公开商品页 `https://store.weixin.qq.com/shop/a/<id>` 实测可解析标题 / 店铺 / 主图等；v0.10.0 再次查看的公开响应只返回一张 poster，未见详情图或视频，不能依赖真实公网页验证完整提取。历史截图 `docs/screenshots/hot-collect-portals.png`、`hot-collect-rejected.png`、`hot-collect-resolved.png`、`hot-collect-applied.png`；v0.10.0 新卡片截图 `docs/screenshots/v0.10-goods-result.png`。
- v0.10.0 隔离 Edge headless E2E（20/20 checks、browserErrors=0，脚本 `logs/verification/e2e-v010/ui-e2e.mjs`、结果 `ui-e2e-result.json`）：用本地官方公开页夹具（3 图 + 1 MP4）解析并实际写入隔离 `Goods/e2e-goods/` → 结果卡显示目录与数量 → 新建自动带入通用字段与微信字段 → 动态规则 / 条件必填校验并创建 → 编辑态再采集只更新宣传素材、保留 SKU / 类目 / 属性 → 保存仅更新所选账号。E2E 使用隔离库、隔离端口、测试用假凭据；**微信端是自写本地契约桩，不是线上验收**。真实后端 / 图片 / 视频同步见 [VERIFICATION.md](./VERIFICATION.md)。
- v0.11.0（2026-12-23）新增 `HotSearchIntegrationTest` 3 例 + 隔离 Edge E2E **24/24 checks、browserErrors=0**。测试契约桩锁定：快手毫秒时间戳、排序 param JSON、MD5 canonical / 小写签名、分页 `pageIndex` 游标、官方错误摘要、分元换算 / 千分比→%，并验证 collect 后 Goods 原字节静态访问与复用；拼多多 form-urlencoded 无 secret、秒时间戳、大写 MD5、`list_id` 翻页、64 位 ID 字符串、价格 / 佣金映射及 Goods 下载；会话过期 410 / 错误平台或关键词 / 未认证 / 非法 externalId 零下载。HMAC_SHA256 分支按 SDK 契约实现但本轮自动测试只覆盖默认 MD5。E2E 路径与截图见 [VERIFICATION.md](./VERIFICATION.md) 及 [ARCHITECTURE.md §18.7](./ARCHITECTURE.md)。这些**只是自写本地契约桩验证，不是快手或拼多多真实线上联调**。
- v0.12.0 在同一隔离栈复验并扩展到 **26/26 checks、browserErrors=0**（`logs/verification/e2e-v012/ui-e2e-result.json`）：搜索来源均为对应商城主页，两个不同商品 ID 的主图保存在不同 Goods 目录，批量保存与库存 / 详情读取、退出后保留已创建商品。最终后端仍为 53 tests / 15 类，默认入口 gzip 实测见 [VERIFICATION.md](./VERIFICATION.md) 与 [PERFORMANCE_AUDIT.md](./PERFORMANCE_AUDIT.md)；真实平台仍未联调。
- 抖音、快手真实页面未做外网验证；不声称已支持全部页面结构。任何页面结构变化都可能导致 422，应按平台新增脱敏 HTML 夹具测试后扩展解析器。
- 未使用用户账号 Cookie / 未绕过登录 / 未调用第三方实时榜单；旧榜单方案和配置已从代码、前端 API 列表与文档中删除。

## 9. 快手小店 / 拼多多关键词查找（v0.11.0）

### 9.1 接口与会话

| 方法与路径 | 权限 | 说明 |
| --- | --- | --- |
| `POST /api/hot-products/search` | `product:write` | 关键词搜索。新搜索 body：`{platform:"KUAISHOU"|"PINDUODUO", keyword, pageSize?}`；加载更多：再带上一响应 `searchId` 与 `nextPageToken` 原值作为 `pageToken`，keyword / platform 必须一致。返回 `searchId / platform / keyword / items / nextPageToken / hasMore / total / warnings / fetchedAt`。 |
| `POST /api/hot-products/search/collect` | `product:write` | 采集已选。body `{searchId, platform, externalIds:[...]}`，最多 30 个且必须为同一搜索会话已缓存的 ID；返回所选顺序的 `HotSearchItem[]`，补充 `goodsFolder / assets / downloadWarnings`，已有 assets 时复用；不创建商品 / 不发布。 |

搜索会话默认内存保留 30 分钟、最多 50 个、每会话最多 200 件、默认每页 20 且最大 50 件、单次批量最多 30 件。会话只存在当前后端进程；过期 / 重启 / 多实例不共享，客户端收到 410 需重新搜索。前端在搜索输入 / 平台变化后过期响应不会覆盖新结果；已勾选只在当前 dialog 生命周期保存，关闭 dialog 清空；批量采集成功后外层 dialog 关闭。任何来自前端的未知 ID、修改后的媒体 URL、其他会话 ID 都不被信任。平台错误：缺凭据 400；非法页码 token / 跨 keyword / platform 400；会话不存在或过期 410；上游业务或网络错误 502；参数不合法 400。

### 9.2 快手小店：CPS 精选列表

- 官方 method：`open.distribution.cps.kwaimoney.selection.item.list`，默认 GET `https://openapi.kwaixiaodian.com/open/distribution/cps/kwaimoney/selection/item/list`。公共参数 `appkey / access_token / signMethod / timestamp(ms) / version=1 / method / param / sign`；`param` 为 ASCII key 排序后的 JSON（`keyword / pageSize / planType`，首页无 `pageIndex`，续页来自上次响应）。`signMethod` 支持 `MD5`（小写）或 `HMAC_SHA256`（Base64），key 是独立 `APP_KUAISHOU_SIGN_SECRET`；token 由部署者自行取得，本系统不代办授权。
- `planType` 默认 1（可经 `APP_KUAISHOU_PLAN_TYPE` 改）；公开 SDK 列出的 2/4/5/6/7 等不自动设置，实际账号能搜索的渠道由平台权限决定。当前适配未暴露排序、价格 / 佣金区间、包邮、等级、卖家 / 频道筛选。关键词必填且 trim 后非空，按用户关键词查询。分页游标 `data.pageIndex` 为不透明字符串；`result=1` 成功，其他从 `error_msg / error_code / sub_msg / sub_code` 摘要给用户，不能假设所有真实响应字段如桩一致。
- 典型 `itemList` 字段：`goodsId, goodsTitle, goodsDesc, goodsPrice, zkGoodsPrice, goodsImageUrl, goodsGalleryUrls?, categoryId/Name, mallId/Name/FullName, promotionRate, promotionAmount, salesTip, goodsType…`。价格 / 佣金金额单位分 → 元，费率千分比 → 百分比；折扣价作现价，原价仅在更高时展示；佣金金额缺省时用现价×费率估算并标明约数。搜索列表通常只有 `goodsImageUrl` 一张图，详情 / 视频仅在响应实际带对应数组时收集。v0.11 历史 `sourceUrl` 曾用 `https://www.kwaixiaodian.com/zone/goods/detail?goodsId=<encoded>`；**v0.12 起统一为商城主页 `https://www.kwaixiaodian.com/`，商品 ID 保留在 `externalId` 与属性中，见 §9.5**。快手查找不改变快手发布适配器的 MOCK 范围。

### 9.3 拼多多：多多进宝商品搜索

- 官方 operation：`pdd.ddk.goods.search`，默认 POST `https://gw-api.pinduoduo.com/api/router`，`application/x-www-form-urlencoded; charset=UTF-8`。参数 `type=pdd.ddk.goods.search / client_id / timestamp(Unix 秒) / data_type=JSON / keyword / page / page_size`，续页带 `list_id`，可按权限带可选 `APP_PINDUODUO_ACCESS_TOKEN`；`client_secret` 只参与签名、绝不发送。按 ASCII 参数 key 升序拼 `client_secret + k1v1 + k2v2 + … + client_secret` 后 MD5 大写 32 hex。对外分页 token 是无 padding Base64URL，内含 page 与 list_id；客户端不解析，只原样回传。错误取根 `error_response.error_msg / error_code`（回退 sub）；成功取 `goods_search_response.goods_list / list_id / total_count`。实际响应是否要求 access_token、PID 或其它权限由多多进宝应用决定；本版只配置上述凭据。
- 映射：`goods_id` 存十进制字符串完整保留 64 位；`goods_name / goods_desc / goods_image_url（回退缩略图）/ goods_gallery_urls / video_urls / mall_name / brand_name / category_name / sales_tip`；`min_group_price`（或 `group_price`）与 `min_normal_price` 分→元，原价只在更高时展示；`promotion_rate` 千分比→百分比并估算佣金；完整保留可验证的 HTTP(S) 图 / 视频列表去重。拼多多 `salesTip` 可能是「已拼 x 万件」文本而非数字；库存未提供，必须人工补。v0.11 历史 `sourceUrl` 曾用 `https://mobile.yangkeduo.com/goods.html?goods_id=<id>`；**v0.12 起统一为商城主页 `https://mobile.yangkeduo.com/`，商品 ID 保留在 `externalId` 与属性中，见 §9.5**。拼多多仅用于选品与素材预填：不新增发布枚举，`sourcePlatform` 不带 `PINDUODUO`。

### 9.4 Goods 下载与验证边界

- 所有新搜索候选只存内存；只有 `search/collect` 选中后，服务端才对缓存项的官方媒体 URL 调用 `GoodsMediaService.download`（继承 §3.3 的公开访问 / 私网 / 端口 / 重定向 / 大小 / 魔数 / 临时 `.part` / 独立目录规则）。v0.11 历史按标题前 28 字符 + `_` + 详情形态 `sourceUrl` 前 10 位 SHA-256 区分目录；**v0.12 由 `goodsFolderIdentity` 提供与对外主页解耦的内部身份（沿用历史身份格式以兼容已有目录），不要让不同商品因同一商城主页共用目录，详见 §9.5**。文件仍由系统命名 `main-01.* / detail-01.* / video-01.*`。搜索不会预先下载所有结果；同项重复采集复用已有 assets，单项失败记入该条 `downloadWarnings` 并继续。
- 最终产物：后端 **53 tests / 15 类 / 0 failures / 0 errors / 0 skipped**（相对 v0.10.1 的 50 新增 3 个契约测试）与 `logs/verification/frontend-v011-build.log`；隔离 Edge **24/24 checks / browserErrors=0**（`logs/verification/e2e-v011/ui-e2e-result.json`）。配置变量表与排障见 [API_LIST.md](./API_LIST.md) §12.3.3 / §12.7；详细源码与限制见 [ARCHITECTURE.md](./ARCHITECTURE.md) §18。**真实快手 / 拼多多 API 未实测**：签名实现与字段映射依据公开 SDK 声明 / 文档整理，开放平台可能变更字段、要求不同权限、频控、类目或应用资质；没有访问真实商家数据、未绕过登录，也未把桩结果当线上可用性。快手仅列表主图可能不满足微信 3–9 张，拼多多视频 / 图集按实际响应，销量 / 佣金不等于结算。会话不持久化，退出批次丢弃未保存内容，使用者应补齐并逐件确认后再创建。

### 9.5 v0.12.0 来源主页、内部目录身份与验证

- **对外来源**：`OfficialMallCatalog.storefrontHome(HotSearchPlatform)` 是快手 / 拼多多搜索展示来源的唯一来源。快手结果为 `https://www.kwaixiaodian.com/`；拼多多自 v0.13.1 起为 `https://mobile.yangkeduo.com/portal.html?page_id=10002_1798110694639_mhv3fwa564&is_back=1&bsch_is_search_mall=&bsch_show_active_page=`（此前为通用主页）。两平台搜索响应 `sourceUrl`、采集回执与前端「打开商城首页」使用该来源；`/api/hot-products/search/providers` 的 `storefrontUrl` 同步返回入口，未配置凭据时关键词面板也可打开它。商品 ID 仍保留在 `externalId` 与 `attributes`，不拼未经确认的详情链接。商城入口不表示直接展示该商品，公开推荐页不提供关键词结果，搜索数据仍来自官方开放平台。
- **Goods 目录相容且不混用**：`ProductKeywordSearchService.goodsFolderIdentity(item)` 仅作为下载器内部身份，沿用手快官方站点详情形态与商品 ID 的旧身份参与目录哈希，因此 v0.12 仍可复用 v0.11 已采集同来源目录，同来源重采也延续清理旧生成文件；对外 `withGoods` 回执保持主页 `sourceUrl`。不同商品 ID 各自独立目录由 `HotSearchIntegrationTest` 回归。此内部身份不自动拼接成用户可点链接。
- **共享 HTTP 与性能**：`SearchApiHttp` 收敛两个搜索客户端的连接 / 请求超时、禁跳转、响应上限、中断恢复与安全错误边界，签名和字段映射仍由各客户端负责；网络被动目录刷新受 `APP_NETWORK_REFRESH_THROTTLE_MS`（默认5000ms）限制；服务开启 gzip（默认 true）。这些属于通用服务端优化，不改变搜索结果契约。完整审计与后续路线见 [PERFORMANCE_AUDIT.md](./PERFORMANCE_AUDIT.md)。
- **v0.12 验证**：最终后端 **53 tests / 15 类 / 0 failures / 0 errors**，前端构建成功；Edge 隔离 E2E **26/26 checks / browserErrors=0**（`logs/verification/e2e-v012/ui-e2e-result.json`），覆盖主页链接、搜索 / 翻页 / 跨页多选、Goods 落盘后分目录、逐件保存与退出、编辑保护。真实平台仍未联调，验证使用本地契约桩与伪造凭据，不能把本页测试当作官方服务器验签或线上可用性证明。
