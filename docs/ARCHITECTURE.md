# 产品仓库管理系统 · 架构设计说明

> 适用版本：**v0.25.5（Windows 原生 MySQL-only 运行版，LAN 认证助手随包/自动启停）**（后端构件 `product-warehouse-backend-0.25.5.jar`；`info.app.version=0.25.5`；认证助手 `pw-auth-agent.jar` 0.25.5）· 最后更新：2027-01-02
>
> **v0.25.5 当前素材目录口径（优先于下方历史）**：`GoodsMediaService.downloadWithRoles`（小程序/窗口商品多角色素材）每次调用使用 `downloadSnapshot` → `allocateSnapshotDirectory`，以 `Files.createDirectory` 原子新建 `Goods/<LocalDate.now(), yyyy-MM-dd>/<完整商品标题清理片段>/`；同日同名 ` (2)`…` (9999)`，旧快照不清理不覆盖。`fullProductName` 清理 Windows 非法/控制字符、去尾点空格、保护保留设备名；`fitDirectoryName` 在NTFS单段255 UTF-16单元内截断并保后缀且不拆代理对。`downloadInto` 成为新建快照的写入器，`urlOf` 与 `resolveLocalFile` 支持旧 Goods 下一层与新日期/商品两层（Goods下共2或3段），逐段URL编码/解码并做根目录约束和遍历拒绝。普通公开网页 `download(product)`/`downloadInternal` 沿用 `<短标题>_<来源哈希>` 的幂等刷新；仅小程序抓取是每次不可变快照。无API路径、数据表、Flyway或运行栈变更；下方v0.25.4运行架构仍有效。
>
> **v0.25.4 当前架构口径（优先于下方历史）**：Windows 安装版为 Spring Boot 3.5 / Java 21 / **MySQL 8.4.11** / Vue 3 + Element Plus，JRE、Node、MySQL、VC++ app-local runtime 随包；默认无 Docker/WSL/Redis/PostgreSQL/管理员依赖。Flyway V1–V11 含 JWT token_version 与 LAN 表。可选受控 LAN（默认 `APP_NETWORK_ENABLED=false`）现由安装包自带独立 `app\pw-auth-agent.jar` 与随包 JRE 的 `jdk.httpserver` 运行；`one-click-start.ps1` 自动注入随机控制token、校验端口/URL、启动并等待 `/control/health`，`stop-installed.ps1` 一并停止。两套独立 Win10 VM、独立 MySQL/媒体目录经私有 LAN+mTLS 完成发现/邀请/目录/传输/确认导入/媒体字节校验（v0.25.4）。下文 §15 等保留原始设计及 v0.8.0 历史实现状态，凡与这里关于安装依赖、Redis/PostgreSQL、手动认证助手或“未实测局域网”的表述不一致，以本段与 [VERIFICATION.md](./VERIFICATION.md) 顶部为准；本版边界仍为可信私有 LAN，不是公网/WAN穿透或安装即自动开放防火墙。
>
> **v0.21.0 更新（当前权威见 §29）**：登录页默认单机移除演示账号快捷登录/预填/硬编码旧密码；初始种子只创建 `admin / 123456`（1 个总部、权限与 4 个角色，不播演示商品/店铺）。旧默认库若恰好是 5 个旧演示账号，首次启动将商品/店铺/发布任务归属转给 admin，清理下发关系与 5 个旧账号并重置 admin 密码；非该精确集合不自动清理。新增 `PUT /api/users/{id}`（改显示姓名、可选新密码；`user:manage`，单机）与 `DELETE /api/users/{id}`（有下级/商品/店铺/发布任务时 409 保护；不静默转资产），前端人员页增加编辑成员弹窗与删除确认。接口 **64（60 业务+4 系统；13 公开/51 鉴权）**、V1–V9；后端 **92 tests / 26 类**、前端 **1759 modules / 8.65 s**、默认实例 E2E **9 / 9**、smoke **8 / 8**、全新空库只种 admin 与重启保留临时用户均实测通过。新增用户说明 [USER_GUIDE.md](./USER_GUIDE.md)，安装包旁同目录放 `mdview-setup-2.0.45.exe`（官网下载；公示哈希与实际字节不一致已记录）。证据见 [VERIFICATION.md](./VERIFICATION.md) §4。
>
> **v0.20.0 历史摘要（§28；当前权威见 §29）**：保持 `product_distribution` 的只读授权关系不变，新增 `POST /api/products/{id}/copy-local`（`product:write`）把可见未归档商品复制为当前账号名下的新 `DRAFT` 商品；接收人随后可按普通商品编辑自己的副本。复制内容/SKU/媒体地址/可见微信字段，剥离 `wechatInfo` 的 `_` 内部上传缓存；不复制下发关系、发布/上架记录、同步任务，复制本身不触发微信同步，原商品不变。列表读取改为 `ProductSummaryView` 摘要投影（不装载大 JSON/TEXT）、SKU 聚合统计、下发可见性子查询、当前页级下发标记与名称批量查找。接口 **62（58 业务+4 系统；13 公开/49 鉴权）**、V1–V9；后端 **90 tests / 25 类**、前端 **1759 modules / 7.49 s**、隔离测试库复制本地 E2E **7 / 7**、默认实例 smoke **8 / 8**。列表重数据夹具：实体加载 1068→18、集合 52→2、中位耗时 70.0→40.5 ms（非生产压测）。
> **v0.19.0 历史摘要（§27；插件能力仍生效，当前权威见 §28）**：在窗口文本读取之上新增真实媒体抓取：helper 从 H5 Document URL 只提取数字 `pageProductId`/`pageSellerId`（不保留 shareToken），`WechatWebViewCacheMediaLocator` 只读本机微信 WebView `Cache_Data/data_*` 中当前 sellerId 的 `ITEM_IMAGE`/`ITEM_DETAIL_IMAGE`/`kwaishop-product-manage-video` URL（去 query 取原始对象/无签名视频地址，轮播位校验防混缓存），`WechatKuaishouWindowMediaService` 经新增的 `GoodsMediaService.downloadWithRoles` 保存多张 MAIN 主图 + DETAIL 详情图 + VIDEO 视频原文件到 Goods，前端预览并映射新建表单主图/图库/宣传视频。实测 9 主图 + 11 详情图 + 1 视频（9,530,263 B），21 个 Goods 文件与原对象 SHA-256 全部一致；不用官方商品接口、不读聊天/剪贴板、不发送输入。接口当时 61 端点、V1–V9；后端 **87 tests / 23 类**、前端 **1759 modules / 7.41 s**、真实窗口媒体 UI E2E **4 / 4**；下载媒体会访问快手公开 CDN。细节见 [WECHAT_KUAISHOU_WINDOW_PLUGIN.md](./WECHAT_KUAISHOU_WINDOW_PLUGIN.md)。
>
> **v0.18.0 历史摘要（§26；v0.19.0 已解除无媒体限制并新增下载，当前见 §27）**：新增 Windows 桌面微信小程序窗口读取插件。用户在微信「文件传输助手」打开真实快手商品卡片后，WMPF 以独立 `WeChatAppEx` 窗口「快手短视频」加载商品详情；后端经同机 PowerShell UI Automation 只读该窗口可见 `Text` 节点，`KuaishouWindowCaptureParser` 归一化标题、券后参考价、店铺、已售/好评、款式数、卖点、发货与商品参数为 `HotLinkProduct`，前端在「微信分享导入」弹窗以新按钮触发并带入新建表单。仅同机 Windows、手动触发、默认关闭；不调用快手接口、不读聊天记录/剪贴板/数据库、不发送输入、不下载图片/视频、不补造 SKU/库存。新增接口 `POST /api/share-import/window/kuaishou`，总数 **61 端点（57 业务+4 系统；13 公开/48 鉴权）**，无新迁移；后端 **83 tests / 22 类**、前端 **1759 modules / 7.47 s**、真实窗口 UI E2E **4 / 4**；安装包已重建（未重复整轮安装交互验收）。详见 [WECHAT_KUAISHOU_WINDOW_PLUGIN.md](./WECHAT_KUAISHOU_WINDOW_PLUGIN.md)。
>
> **v0.17.1 摘要（能力仍生效；历史验证归档为 [VERIFICATION_v0.17.1.md](./VERIFICATION_v0.17.1.md)）**：在 v0.17.0 独立 `com.productwarehouse.shareimport` 模块内新增快手 App 纯文字商品分享的本地解析 `KuaishouPlainTextShareParser`。无网址文案在 URL resolver 之前被识别：仅提取文案实际出现的标题、参考价、卖家文案、销量/好评提示，尾部口令不返回/不保存/不入日志；不访问外网、不生成 Goods 素材、不补造 SKU/库存/类目/规格。前端区分本地解析与公开网页读取，编辑已有商品时禁止应用纯文字结果。v0.17.1 交付时接口/数据库契约不变（当时 **60 端点、V1–V9**；后端 **77 tests / 20 类**、前端 **1759 modules / 7.15 s**、默认实例无头 Edge 纯文字 E2E **4 / 4**）。
>
> **v0.17.0 历史摘要（原权威 §24，现归档见 [VERIFICATION_v0.17.0.md](./VERIFICATION_v0.17.0.md)）**：独立 `com.productwarehouse.shareimport` 模块和 `POST /api/share-import/resolve`，只读手动粘贴分享文案里的公开官方 http(s) 链接；快手/拼多多已有独立 resolver，微信小店仅预留入口。微信私有小程序卡片前置拒绝（`NEEDS_PUBLIC_LINK`、零外网），结果人工确认后映射现有新建表单并复用 Goods 下载，不自动保存/发布。§24 中“只读公开链接”的描述在 v0.17.1 扩展为“公开链接或快手纯文字本地解析”；其余模块边界/SPI 继续有效。接口仍 **60 端点（56 业务+4 系统）**、无新迁移 V9；§24 的测试/构建计数（72 tests / 19 类、1759 modules / 5.78 s、隔离 Edge E2E 7 / 7）属于 v0.17.0 历史。拼多多/快手真实线上与本系统有效会话仍未验收；历史 §23 及更早平台专属段落不是当前计数依据。
>
> **v0.16.0 历史摘要（原权威 §23）**：拼多多支持复制移动商品链接读取 SSR 资料并下载 Goods 素材，再带入新建/编辑素材映射；发布弹窗先选上架平台并只拉该平台启用店铺，再填平台专属规格和本次 SKU，确认时先 PUT 保存后创建任务。v0.16 曾为 59 端点、V9；后端 62 tests / 18 类、前端 1756 modules / 6.92 s、隔离 Edge E2E 16 / 16。记录归档 [VERIFICATION_v0.16.0.md](./VERIFICATION_v0.16.0.md)。
>
> **v0.15.0 历史摘要（当时实现；上架弹窗流程现扩展为 §23.2）**：商品新增独立可空 `listingPlatform`（PostgreSQL/MySQL V9），仅允许 DOUYIN/WECHAT/KUAISHOU；`sourcePlatform` 仍仅记录采集出处。库存可保存为未选平台；`POST /api/tasks/publish` 未选平台 HTTP 400，已选平台只向匹配的已启用店铺建任务，其他店铺进入 skipped。商品表单/详情/列表/发布弹窗已贯通；HTTP 路由/权限总数仍 59/13 公开/46 鉴权。后端最终 **61 tests / 18 类**、前端最终 **1756 modules / 7.91 s**、隔离 Edge E2E **14 / 14**。当前验证以 [VERIFICATION.md](./VERIFICATION.md) 为准。v0.14.0 / v0.13.x 的 §21 与 §18 拼多多搜索描述为历史基线（DDK 已退役）；v0.14.0 原文摘要见 §22.1，真实验收边界与当前不同处以 §22.2 为准。
>
> **v0.14.0 历史摘要**：拼多多关键词搜索不再采用 §21/§18 所述的多多进宝开放 API、MD5 签名、client_id/client_secret/access_token 或数字分页游标，而是由 `PinduoduoProductSearchClient` 在服务端 GET `mobile.yangkeduo.com/search_result.html?search_key=...`，解析真实 HTML 内 `window.rawData.stores.store.data.ssrListData.list`。仅读首屏 SSR，不调用私有分页 API、不生成反爬参数、不绕过登录/验证；拼多多 `hasMore=false`、`nextPageToken=null`、`total=null`。候选映射真实字段 `goodsID / goodsName / imgUrl / price(分) / priceInfo(显示价文本) / salesTip / mallEntrance.mall_id / needAdLogo`；过滤 `needAdLogo=true` 的显式广告，不补造店铺名、图集、视频、佣金、品牌或类目。用户指定门户 URL 保留为展示 `sourceUrl`/`storefrontUrl`。服务端配置 `APP_PINDUODUO_BASE_URL`、`APP_PINDUODUO_H5_COOKIE`、`APP_PINDUODUO_H5_USER_AGENT`；旧 PDD DDK 搜索配置/客户端已退役。真实登录 Chrome 已人工确认目标页面返回保温杯商品及真实 rawData 字段；默认服务未配置有效网页会话，直接 HTTP 请求只得到登录壳，不能假称真实后端联调成功。v0.14.0 归档见 [VERIFICATION_v0.14.0.md](./VERIFICATION_v0.14.0.md)。
>
> **v0.13.1 以 §21 为准**：在 §20（异步 outbox、校验定位、并发下载与真实凭据边界）和 §19 / §18（来源主页、关键词查找、gzip、SKU 批量加载、目录投影、刷新去重）之上，只将拼多多搜索来源入口/候选 `sourceUrl`/供应商 `storefrontUrl` 替换为用户指定门户，并增加界面入口链接与版本 0.13.1。v0.13.0 及更早的 §4.3、§8–§16 中旧端点计数、手填模板、42 tests、V1–V7、同步保存等属于历史基线。真实拼多多网页不提供匿名关键词结果；搜索数据源仍是官方开放平台 API，真实凭据未配置、未线上验收。当前验证以 §21 与 [VERIFICATION.md](./VERIFICATION.md) 为准。
> 
> 本文描述当前**已实现**的架构、边界与扩展方式。**v0.12.0 以 §19 为准（历史）**：在 §18（v0.11 快手 CPS 精选 / 拼多多多多进宝关键词查找、会话翻页、批量 Goods 与逐件表单）之上，将候选 `sourceUrl` 改为对应商城主页、Goods 目录使用独立内部身份，并落地 gzip、SKU 批量加载、目录投影、网络被动刷新节流、搜索 HTTP 公共边界、前端轮询合并与批量刷新。**平台搜索仍只经本地 HTTP 契约桩、隔离库、伪造凭据与 Edge headless 验收；没有真实快手 / 拼多多凭据，也没有真实线上联调。** §18 中“来源地址为带 goodsId 的详情链接”“Goods 以 sourceUrl 哈希”等是 v0.11 历史实现，现由 §19.2 / §19.3 取代；§4.3、§8–§16 的更早端点计数、手填模板、42 tests、无视频等同样是历史基线。性能与模块化审计及未实施路线见 [PERFORMANCE_AUDIT.md](./PERFORMANCE_AUDIT.md)，当前验证以 [VERIFICATION.md](./VERIFICATION.md) 为准。真实视频生成、USB 加密狗与 GitHub 集成为预留；「热门采集」不提供实时榜单。
>
> **v0.8.0 的可选 PW-LAN 局域网协作保留**（默认 `APP_NETWORK_ENABLED=false`）。每台设备保留本地后端 / 数据库 / 媒体目录，独立认证助手提供 mTLS 1.3、邀请码、账号目录、短时登录断言与隔离收件箱；接收方确认后才生成本地 DRAFT 副本。完整设计见 **§15**；v0.8.0 当时只验证本机回环双独立节点。**v0.25.4 已完成两套独立 Win10 VM 在隔离私有 LAN/真实虚拟网卡与防火墙条件下的端到端复验，安装器随包并自动管理认证助手；最新状态见顶部。**

## 1. 目标与范围

产品仓库系统面向约 100–500 人的电商运营团队：统一沉淀自己的商品资料，维护多渠道上架信息，按汇报链逐级开户、管理成员，把商品和店铺下发给下辖成员，让其发布到获授权的店铺。系统默认 Docker Compose 部署，适合局域网 / 内网使用。

### 1.1 已交付能力

- **统一商品仓库**：标题、上架名称、上架数量、库存代码、库存数量、分类、品牌、副标题、描述、主图、图集（最多 20 张）、宣传视频、JSON 属性、SKU（编码 / 名称 / 价格 / 库存 / 属性）、关键词与状态筛选、分页。
- **多渠道上架信息**：`platformSpecs` 按平台保存通用规格维度；v0.9.0 新增 `wechatInfo` JSON 保存微信小店专有商品字段，微信 SKU 行扩展条码 / 规格图；微信官方商品字段、图片映射和同步状态见 §16。
- **媒体上传**：主图 / 图库 / 宣传视频上传到本地目录，按扩展名与文件头魔数校验，返回公开读取地址；前端表单直接上传回填。
- **AI 素材工坊（DEMO / 可选真实图片）**：默认生成内置 SVG 海报与动画 WEBM 短片；配置 `APP_AI_API_KEY` 后图片可调用 OpenAI 兼容接口，真实视频生成预留。
- **官方商城选品（v0.7.0，v0.10.0 / v0.11.0 增强）**：采集弹窗现有「官方链接采集」与「关键词查找」两种模式，入口卡片仍覆盖抖音商城 / 微信小店 / 快手小店。链接模式只读官方公开页；v0.11.0 关键词模式由服务端以配置凭据调用快手小店开放平台 CPS 精选列表与拼多多多多进宝 `pdd.ddk.goods.search`，可跨页多选最多 30 件，先批量采集所选素材到各自 `Goods/` 目录，再逐件带入新建商品表单。价格、佣金、销量为平台返回或费率估算，不能替代人工确认 SKU、库存、品牌和规则；不自动保存或发布。两种模式与数据边界详见 §17、§18、`docs/HOT_RANKING.md`。
- **逐级开户与汇报链**：管理员独立设立；`ADMIN → SUPERVISOR（主管）→ TEAM_LEAD（组长）→ MEMBER（组员）`。无注册接口，只能由直属上级创建下一级；可查询本人及下辖、启用 / 停用（停用级联下辖）。
- **基于汇报链的数据范围**：由 `sys_user.parent_id` 递归子树决定；管理员可见全部。
- **商品下发**：上级可把可见商品下发给自己下辖成员；接收人获得查看与发布 / 下架权，不复制、不转移归属、不可编辑删除。
- **店铺下发与绑定**：对齐商品下发——上级可把可见店铺下发给自己下辖的 ACTIVE 成员；接收人可在「店铺管理」看到该店铺并作为目标店铺发布 / 下架，不可编辑、删除原店铺，归属不变。
- **发布任务**：一键发布或下架到多个已授权店铺；数据库任务队列 + 定时 Worker；幂等防重、每店每日配额、失败重试与手动重试。
- **平台适配器 SPI**：三个平台适配器同一接口；WECHAT 在店铺有稳定版凭据且启用时走官方商品 API 路径，其余仍为 MOCK；抖音、快手业务适配器仍只返回 MOCK 结果。
- **RBAC**：15 个权限码、4 个内置角色，方法级 `@PreAuthorize` 与请求时实时加载权限；`shop:distribute` 授予管理员 / 主管 / 组长。
- **接口一览仅管理员**：左侧菜单仅 ADMIN 显示「接口一览」，路由守卫直接访问也会重定向；非管理员显示 403 / 无菜单。该页面是前端只读静态清单，不是后端业务数据。
- **微信小店稳定版接口凭据与官方商品同步（v0.6.0 → v0.9.0）**：微信小店可配置 AppID / AppSecret；服务端校验格式后用 AES-256-GCM 加密保存，并实际调用官方 `POST /cgi-bin/stable_token` 检测。接口不回显 AppSecret 或 access_token，内部访问令牌过期前刷新。v0.9.0 起该凭据还用于已启用 WECHAT 店铺的官方商品新增 / 更新 / 删除、图片上传、发布 / 下架，以及审核中撤回重试；**验收只到本地契约桩，未使用真实商家凭据**。2026-12-23 的 v0.8 补丁修复真实微信网关 HTTP 412：请求使用 HTTP/1.1 + 固定 Content-Length（非 chunked）；非真实测试凭据曾得到业务错误 `40013 invalid appid`。
- **PW-LAN 局域网协作（v0.8.0，可选）**：每设备本地节点 + 独立认证助手；建网成为信任根或持一次性邀请码入网；mTLS 1.3 双向认证；`用户名@节点码` 跨节点密码校验并换发本地 JWT；网络与设备页；管理员 / 成员按权限查看设备、邀请、同步目录与收件箱；选择本机商品发送到其他已信任设备，签名快照进入对方隔离收件箱，对方确认导入为本地 DRAFT 草稿副本（媒体随包复制，不覆盖原商品、不自动上架）。仅同网可信环境，不是零信任或公网方案。详见 §15。
- **运维与移植**：Flyway PostgreSQL 16 / MySQL 8 双语脚本（V1–V7；V6 为网络表，V7 为微信资料 / 同步列；v0.10 / v0.11 均无新迁移）、Docker Compose（历史 v0.4 单机栈，未编排 agent）、Nginx SPA + 反代 + IP 白名单、健康检查、OpenAPI、接口一览页面（v0.11.0 共 **56 个端点**：52 业务 + 4 系统；在 v0.10 的 3 个 `/api/wechat/*` 与 1 个 `/api/goods/files/*` 基础上，新增 `POST /api/hot-products/search` 与 `POST /api/hot-products/search/collect`）。

### 1.2 明确预留 / 未实现

| 事项 | 当前状态 |
| --- | --- |
| 微信小店 / 抖店 / 快手小店真实商品 API | 微信小店已接入官方商品写接口、实时类目 / 规则 / 账号资料读取、视频分片由本地契约桩验证（§16–§17）；未用真实商家凭据 / 真实线上验收。快手发布 / 抖店仍只走既有 MOCK 路径；v0.11 的关键词查找另走快手 CPS 列表只读接口（不是发布）。订单 / 平台库存 / 物流未接入 |
| 官方商品采集 / 平台关键词搜索 / 实时热榜 | 旧实时榜接口（`GET /api/hot-products`、OKDATA / normalized Feed、DEMO 回退）已在 v0.7.0 移除。现提供官方公开页链接解析（3 平台，见 §17.4）以及 v0.11 官方开放平台关键词查找（仅快手 / 拼多多，见 §18）；**不含平台登录 Cookie、验证码绕过、抓包逆向搜索接口或第三方榜单**。无真实快手 / 拼多多凭据及线上验收；拼多多仅用于采集素材，不新增 `PlatformType` 或发布适配器 |
| 微信小店真实线上验收 / 审核回执 | 配置稳定版凭据并启用的 WECHAT 店铺已切到官方商品 add/update/delete、图片上传、listing/delisting（§16）；官方接口结果按当前返回处理，未实现审核事件同步、主动状态轮询或真实线上验收。未配置 / 停用店铺和抖音 / 快手仍为 MOCK |
| 真实视频生成 | 仅内置演示动画；可接真实视频服务 |
| 对象存储 / CDN / 图片治理 | 本地上传目录（单实例）；生产需共享卷或替换存储层 |
| MySQL 8 实机验证 | MySQL 脚本更新到 V7（新增 `wechat_info` 与 listing 同步列），但本机验证仍只有 PostgreSQL 16，MySQL 未实机回归 |
| 平台凭证存储 | 仅微信小店支持加密保存 AppSecret / access_token（AES-256-GCM）；其它平台仍使用 `ShopContext.credentials` 预留位，未扩展；无明文密钥落库 |
| 账号治理增强 | 管理员重置密码、换绑上级、首次登录强制改密、登录失败锁定、下发撤回 / 通知尚未实现 |
| USB 物理密钥 / 自加密、GitHub 账号与 CI | 按需求预留，不在当前模板内 |
| 微信同步未覆盖范围 | 无真实商家凭据 / 真实微信验收；v0.10 已可按账号实时选择类目、运费模板、地址、售后文本及规则驱动参数（v0.9 仅 ID 输入的描述见历史基线），品牌仍主要靠 ID / 规则；灰度属性 ID、复杂规则与资质未全部覆盖；仍存在旧无 sourceShopId 数据的 fan-out 或跨店部分成功无补偿；Goods 只下公开可见素材且非全类型；未实现审核结果事件或轮询自动回填；视频与 GIF 仅本地桩验证；MySQL V7 未实机 |
| PW-LAN 未覆盖范围 | v0.8.0 局域网协作基础闭环保留（§15.11），本机回环双独立节点曾实测。未验证跨物理机 / 真实网卡 / 防火墙 / 跨网段 / 断线重连；未实现自动发现、NAT 穿透、安装器 / 自启动服务、证书吊销与设备移除 UI、邀请码撤销、持续多主同步、离线队列合并、跨节点远程改密。容器仍为旧 v0.4.0 单机镜像 |

## 2. 架构风格与技术选型

| 层 | 选型 | 说明 |
| --- | --- | --- |
| 架构 | 模块化单体（Modular Monolith），按业务特性分包 | 部署简单，模块边界为将来拆分留空间 |
| 后端 | Java 21、Spring Boot 3.5.16、Spring Security、Spring Data JPA + Specification、Bean Validation | `/backend/pom.xml` 版本 `0.12.0` |
| 数据库 | PostgreSQL 16（默认）；MySQL 8（可移植脚本） | Flyway `{vendor}` 选择目录 |
| 迁移 | Flyway V1 初始化、V2 汇报链与商品下发、V3 商品资料增强、V4 店铺下发、V5 微信小店凭据、V6 局域网网络表、V7 微信商品资料与 listing 同步字段 | 仅追加迁移 |
| 微信商品同步 | `platform.wechat` 下 JDK `HttpClient`（HTTP/1.1、固定 Content-Length）、访问令牌提供器、商品同步服务；WECHAT 适配器在启用且有凭据时委派 | 仅配置凭据且启用的 WECHAT 走官方接口；未配置 / 停用及其他平台仍 MOCK；仅本地契约桩实测 |
| 局域网协作 | 独立 Java 认证助手 `auth-agent`（JDK `HttpsServer` + mTLS 1.3 + BouncyCastle 1.81 本地 CA） + 后端 `network` 包 | 可选；默认关闭；需手动启动 agent；不共享数据库 |
| 任务队列 | 数据库 `publish_task` + `@Scheduled` Worker | 无额外消息中间件依赖 |
| 媒体 | 本地磁盘 `app.media.storage-dir`（默认 `./data/uploads`，容器 `/app/data/uploads` 挂卷） | 零外部依赖；生产可替换对象存储 |
| 官方商品链接解析 | JDK `HttpClient`（手动跟随重定向、禁止自动重定向） + 纯 Java HTML 解析 | 超时默认 8 秒；响应上限 2MB、最多 3 跳，每跳重新做官方域名 / 公网地址校验 |
| 前端 | Vue 3.5、TypeScript 5.9、Vite 7、Pinia 3、Vue Router 4、Element Plus 2.14、Axios | 组合式 API + 类型提示 |
| 部署 | Docker Compose：PostgreSQL 16 + Redis 7 + 后端 + Nginx 前端；LAN 模式为每节点宿主人工启动 agent + 本节点后端 / 前端 | Compose 未编排 agent，旧镜像 v0.4.0；Redis 当前预留给后续缓存 / 锁 |
| 文档 | SpringDoc OpenAPI + `docs/API_LIST.md` + 前端接口一览页 | 三处同步 |

## 3. 后端模块地图

```
backend/src/main/java/com/productwarehouse
├─ common/        统一响应 ApiResponse、分页 PageResponse、异常与全局异常处理
├─ config/        AppProperties；媒体静态资源映射 MediaResourceConfig
├─ security/      SecurityConfig、JwtService、JwtAuthenticationFilter、UserPrincipal
├─ identity/      sys_user / sys_role / sys_permission；登录、逐级开户、启停、HierarchyService
├─ organization/  sys_org 组织架构展示与目录
├─ product/       Product、ProductSku；仓库接口、可管理性判定
├─ distribution/  商品下发 ProductDistribution + 店铺下发 ShopDistribution、各自 Controller/Service/DTO/Repository
├─ shop/          店铺档案、可见/可管理/上级下发标记、微信 stable_token 客户端、AES-GCM 凭据加密与服务
├─ publish/       发布 / 下架任务、ProductListing、TaskService、Worker、Processor
├─ platform/      PlatformProductAdapter SPI、PlatformRegistry、三个平台适配器；wechat/{WeChatAccessTokenProvider,WeChatProductApiClient,WeChatProductSyncService}
├─ media/         上传存储、演示素材、AI 素材生成、HotProductLinkService / OfficialProductParser / OfficialMallCatalog（官方商城选品与链接解析）
├─ dashboard/     按数据范围聚合的工作概览
└─ network/       PW-LAN：NetworkController、NetworkService / NetworkProjectionService、NetworkTransferService、agent/AgentControlClient、网络实体与仓库

auth-agent/src/main/java/com/productwarehouse/agent  （独立进程 / 独立 jar，无 Spring 依赖）
├─ AgentMain       解析参数 / 环境变量并启动 / 停止
├─ AgentServer     127.0.0.1 控制 HTTP 服务；对等 HTTPS/mTLS 服务（节点口监听网卡）
├─ AgentStore      本地 CA、节点证书、信任设备、邀请码、目录、收件隔离区与审计
├─ Crypto         EC P-256（secp256r1）节点密钥、ECDSA/SHA-256 签名、AES-256-GCM 私钥落盘保护、SHA-256、Base64、JSON
├─ Models         控制 API / 对等协议的记录类型
└─ PeerClient     mTLS 对等调用（邀请入网、目录同步、登录断言、收件投递等）
```

- 特性包按 `entity / repository / service / dto / api` 或 `spi / adapter` 分层；Controller 只做绑定与委派，事务在 Service。统一响应 `{code,message,data,timestamp}`；参数校验、业务异常、权限 / 未知路由由 `GlobalExceptionHandler` / Security Handler 转成同一 JSON 外壳。
- JPA 实体的 `createdAt/updatedAt` 由 `BaseEntity` 维护；关键表带 `@Version` 乐观锁（店铺下发记录继承同一模式）。

### 3.1 请求链路

```
Browser / Postman ──(Nginx 8088 / Vite 5173 代理)──▶ Spring Security Filter Chain
  JwtAuthenticationFilter：解析 Bearer JWT → 用 sub 查询数据库 → 组装 UserPrincipal（角色/权限/数据范围）
  ──▶ Controller（@PreAuthorize 权限码）──▶ Service（业务规则、DataScope、@Transactional）──▶ Repository ──▶ DB
```

- JWT HS256 无状态，默认 8 小时（`app.security.token-ttl`）；权限每次请求从数据库加载，修改角色立即生效。
- 密码 BCrypt；无注册 / 忘记密码入口；创建账号只能由具备 `user:create` 的直属上级完成。

### 3.2 汇报链与数据范围

- `sys_user.parent_id` 指向直属上级；演示数据 `admin → supervisor → {leader → member, leader2 → member2}`。
- `HierarchyService` 提供 `selfAndDescendantIds(userId)` / `descendantIds(userId)` / `isStrictDescendant(ancestorId,userId)`。
- `DataScopeService.resolve(user)`：带 `ALL`（仅管理员）→ `unrestricted=true`；否则 `TEAM_SUBTREE` 为本人 + 递归下辖 ID；`SELF` 仅本人。
- `DataScopeSpecs.visible(scope)` 对 `ownerId` 生成可见用户集合条件；直接管理判定使用 `scope.allows(ownerId)`。
- 访问单个不可见资源统一 404「…不存在或无权访问」，不泄露存在性；越权写接口返回 403。
- `sys_org` 仍用于归属展示；新账号 `orgId` 继承创建人。

### 3.3 逐级开户（身份治理）

| 创建人角色 | 可创建的目标角色 | 约束 |
| --- | --- | --- |
| ADMIN | SUPERVISOR | 管理员由种子 / 数据库初始化产生，不能通过 API 创建 |
| SUPERVISOR | TEAM_LEAD | 只能给自己创建直属下级，`parentId=自己` |
| TEAM_LEAD | MEMBER | 只能给自己创建直属下级 |
| MEMBER | —（403） | 无 `user:create` 权限 |

- `POST /api/users` 只含 `username / displayName / password`；目标角色由服务端推导，客户端不能指定角色、上级或组织。
- `PATCH /api/users/{id}/status`：不能停用自己；ADMIN 受保护；非管理员只能管理严格下辖成员，否则 404；停用级联全部下辖；启用前所有上级必须 ACTIVE，否则 409。停用立即影响后续请求。

### 3.4 商品下发（`product_distribution`，V2）

- 字段：`id, product_id, from_user_id, to_user_id, note(<=500), created_at, updated_at`；唯一键 `(product_id, to_user_id)`，外键 `product_id → product`（级联删除）、`from/to → sys_user`。
- `POST /api/distributions`（`product:distribute`）：`productIds[]` × `recipientIds[]`（各 1–100，去重），逐项 `created[]` 或 `skipped[]`，单项跳过不回滚整批，参数非法整批 400。
- 可下发商品：当前用户可见且未归档（含收到的商品，有权限者可继续向下授权）。接收人：存在、ACTIVE、非自己、非 ADMIN、在当前用户下辖范围内（管理员可对任意此类成员）；recipient 已可直接管理或有记录则跳过。
- `ProductService`：可见性 = 汇报链范围 **或**下发给当前用户。`manageable = scope.allows(ownerId)`；下发记录使 `distributed=true`、返回 `distributedByName`。
- 接收人可创建发布 / 下架任务，但 PUT / DELETE 返回 403；归属、SKU、删除权仍属原创建人及其上级。种子：`leader → member` 下发 `P-DEMO-0001 秋季加绒卫衣`。

### 3.5 商品资料增强与平台规格（V3）

- `Product` 新字段：`listing_title`、`listing_quantity`、`stock_code`、`stock_quantity`、`promo_video_url`、`platform_specs`（`Map<PlatformType, List<SpecGroup>>`）。
- `PlatformSpecGroup`：`name`（非空 ≤60）、`values`（1–20 项，每项 ≤60，去重非空）；前端可用 `valuesText` 输入提交转 `values`；服务端校验平台键、每平台最多 10 组、维度名不重复；可空。
- `ProductRequest` 与 `ProductSummaryResponse/ProductDetailResponse` 对应返回新字段；`ProductSnapshot` 传给适配器包含全部上架信息与平台规格。
- 演示迁移将主图为空的演示商品指向 `/api/media/demo/{hoodie,cup,warmer}/main` 及演示视频；DEMO 发布成功消息追加「（已应用<平台>规格：<维度…>）」。

### 3.6 店铺下发（`shop_distribution`，V4）

- 表：`shop_distribution(id, shop_id, from_user_id, to_user_id, note <= 500, created_at, updated_at)`；`UNIQUE(shop_id, to_user_id)`；FK `shop_id → shop` **ON DELETE CASCADE**，`from_user_id/to_user_id → sys_user`；记录带 `@Version` 乐观锁。Flyway `V4__shop_distribution.sql` 在 PostgreSQL / MySQL 各一份，并新增 `shop:distribute` 权限（授予 ADMIN、SUPERVISOR、TEAM_LEAD）。
- `POST /api/shop-distributions`（`@PreAuthorize("hasAuthority('shop:distribute')")`），请求 `{ shopIds:[Long] (1–100), recipientIds:[Long] (1–100), note?:String (<=500) }`；返回 `{ created: ShopDistributionResponse[], skipped: SkippedShopDistribution[] }`；`ShopDistributionResponse` 为 `{id,shopId,shopName,fromUserId,fromUserName,toUserId,toUserName,note,createdAt}`；`skipped` 为 `{shopId,recipientId,reason}`。
- 管理规则与商品下发同构：`ShopDistributionService.distribute(actor, request)` 先清空并过滤 null 项，过滤后为空抛 400「请至少选择一个店铺和一名接收成员」。逐项校验操作者可见店铺；接收人存在且为操作者下辖（管理员可给任意非 ADMIN 下辖成员）、ACTIVE；接收人已能直接管理该店铺（店铺 owner 或 owner 的严格下级）或已有记录则跳过；不合法项进入 skipped，不阻断其他项。跳过原文：`店铺不存在或无权访问`、`成员不存在或不在您的下辖范围内`、`成员账号已停用`、`成员已可直接管理该店铺`、`该店铺已下发给此成员`。已有绑定记录的接收人可继续转发（是否可调用仍取决于其角色是否具有 `shop:distribute`；MEMBER 没有）。
- 可见 / 可管理：`ShopService` 对店铺的列表、详情与任务选店均支持「汇报链范围或已绑定」。`ShopResponse` 增加 `manageable`（可直接管理）、`distributed`（通过下发绑定可见而非直接影响）、`distributedByName`。`PUT/DELETE /api/shops/{id}` 对仅被下发的接收人返回 403（上级下发的店铺仅可查看并用于发布/下架，不能编辑或删除）；店铺归属、平台 ID 等保持不变。
- 发布任务：`TaskService.create` 的目标店铺校验从「scope.allows(shop.ownerId)」扩展为「直接可见或已绑定给当前用户」，因此接收人可把自己的商品上架 / 下架到上级绑定的店铺；任务仍记录操作者本人为 owner，接收人自己的发布权限、SKU、配额、防重规则不变。商品可见性与店铺可见性分别独立校验，需两者都满足。
- 演示种子**不预置**店铺绑定，初始 `shop_distribution=0`；管理员 / 组长通过 UI 或接口建立；V4 在既有演示库只建表与加权限，不改动店铺归属。

## 4. 媒体上传、演示素材、AI 素材工坊与热门采集

### 4.1 媒体上传

- `POST /api/media/upload`（multipart，需 `product:write`）：字段 `file`（以及可选的 `kind`）；服务读取文件头魔数核对真实类型，不信任扩展名 / Content-Type 声明，不使用原始文件名拼路径。允许 PNG/JPEG/GIF/WEBP 与 MP4（`ftyp`）/WEBM（EBML）；SVG 不能上传（演示素材由受控模板生成）。图片 ≤10MB、视频 ≤200MB（`app.media.*`）；超限统一错误。
- `MediaStorageService` 以 `UUID + 推断扩展名` 写入 `app.media.storage-dir`；返回 `{url:"/api/media/files/<uuid>.<ext>", fileName, originalName, mediaType, contentType, size, kind, message}`。
- `GET /api/media/files/{fileName}` 公开读取；随机文件名降低猜测但不能替代权限控制。
- 前端 `api/media.ts` + `http.ts`：`FormData` 请求时删除手动 `Content-Type`，由浏览器生成带 boundary 的 multipart 头；支持主图、图库多图、宣传视频上传与预览。

### 4.2 AI 素材工坊（DEMO + 可选真实图片）

- `POST /api/media/ai/generate`（JSON，需 `product:write`）：`{kind:"IMAGE"|"VIDEO", prompt(必填 ≤600), aspectRatio?, style?}`。
- `APP_AI_API_KEY` 为空 → DEMO：图片生成内置海报 SVG（`mode:"DEMO"`），视频始终为 `/api/media/demo/video`（`mode:"DEMO_VIDEO"`）；结果可应用到表单。
- 配置 Key 且 `IMAGE`：调用 OpenAI 兼容 `POST {baseUrl}/images/generations`，`gpt-image-1`、`size=app.ai.image-size`、`timeout-seconds=90`；将 `b64_json` 写入媒体存储返回文件 URL（`mode:"OPENAI_COMPATIBLE"`）；失败返回明确业务错误、不泄漏密钥。真实视频生成预留。

### 4.3 官方商城选品与公开商品链接解析（v0.7.0）

- **入口**：`HotProductController`（均需 `product:write`）：
  - `GET /api/hot-products/portals` → `HotPortal[]`，分别给出抖音商城、微信小店、快手小店的 `platform` / `platformLabel` / `title` / `homeUrl` / `description`，前端渲染为可点击的官方主页卡片。
  - `POST /api/hot-products/resolve-link`，请求 `{ "url": "..." }`（≤4000 字符；可整段粘贴分享文案，提取其中首个 http/https 链接，链接 ≤2000 字符）→ `HotLinkProduct`。旧的 `GET /api/hot-products` 实时榜、OKDATA / normalized Feed 与 DEMO 候选端点均已删除；旧 `HotRankingClient` / `HotProductService` / `HotCollectResponse` 等不再存在。
- **返回模型 `HotLinkProduct`**：`platform, platformLabel, provider("官方商城公开商品页"), dataSource("OFFICIAL_LINK"), sourceUrl, externalId, title, listingTitle, shopName, brand, categoryName, description, price, mainImageUrl, detailImages, attributes, warnings, resolvedAt`。页面未公开的价格为 `null`、未公开的字段为空；`warnings` 明示未公开项与“上架前人工核对素材、规格、库存、价格”等。后端不编造库存、SKU、规格、视频，也不回传 access_token 等任何凭据。
- **官方入口**（`OfficialMallCatalog`）：抖音商城 `https://www.douyin.com/`；微信小店 `https://store.weixin.qq.com/shop`；快手小店 `https://www.kwaixiaodian.com/`。链接只允许对应平台官方域（点边界匹配）：抖音 `douyin.com` / `jinritemai.com`；微信 `store.weixin.qq.com`；快手 `kwaixiaodian.com` / `kwaishop.com` / `kuaishou.com`。前端按当前平台只高亮 / 提示对应主页；若粘贴的官方链接属于另一平台，会切换到对应平台后再解析（相关域名 / 平台不匹配则 400）。
- **抓取边界 `HotProductLinkService`**：使用 JDK `HttpClient`（HTTP/1.1，连接与请求超时 `timeoutSeconds` 默认 8 秒，禁止自动重定向），手动跟随 `Location` 最多 `maxRedirects`（默认 3）跳且**每一跳**重新校验协议（仅 http/https）、不允许 userinfo、仅标准端口 80/443（测试模式例外）、官方域名和解析后的公网 IP；响应上限 `maxResponseBytes`（默认 2MB，超出 413）。未自动执行 JavaScript，不发送 Cookie、不带用户凭据、不绕过登录 / 验证码；4xx/5xx、非 HTML、登录页 / 空页会转为明确业务错误而不会生成伪造商品。完整错误码与文案见 `docs/HOT_RANKING.md` 与 `docs/VERIFICATION.md`。
- **SSRF / 地址防护**：手工检查目标 IP，拒绝 loopback、site-local / 私有网段、link-local、multicast、CGNAT（100.64/10）、0.0.0.0、198.18/15、文档保留段、≥224 及 IPv6 ULA / link-local / multicast / IPv4-mapped 私有与环回等；`app.hot.allow-private-hosts` 默认 `false`，仅测试夹具显式打开用于回环 HTTP 服务器，生产必须保持 `false`。
- **解析器 `OfficialProductParser`**：只解析 HTML 原文，优先级：微信公开页面内嵌公开数据 → schema.org JSON-LD（`Product` 含 `offers`、`AggregateOffer`、`AggregateRating`）→ Open Graph / Twitter / `<title>` / `meta description` / `<img>` 等公开元数据回退；处理 meta 的 name/property 与 content 属性顺序、HTML 实体解码；对“商品已下架 / 已删除 / 不存在 / 不支持 / 登录 / 验证”等无效页或没有可识别商品信号返回 422，避免把错误页标题当作商品。外部 JSON / JS 字段只作为公开页面数据读取，不执行脚本、不读取本地文件。
- **配置 `AppProperties.Hot`**：`timeoutSeconds=8`、`maxRedirects=3`、`maxResponseBytes=2097152`、`allowPrivateHosts=false`；对应环境变量 `APP_HOT_TIMEOUT_SECONDS`、`APP_HOT_MAX_REDIRECTS`、`APP_HOT_MAX_RESPONSE_BYTES`、`APP_HOT_ALLOW_PRIVATE_HOSTS`。旧 `APP_HOT_MODE` / `APP_HOT_FALLBACK_TO_DEMO` / `APP_HOT_*_URL` / `APP_HOT_KUAISHOU_API_KEY` / `OKDATA_API_KEY` 不再读取。
- **前端 `HotCollectDialog.vue`**：① 三张官方商城入口卡片（带平台标识、当前平台高亮、站外链接 `target="_blank" rel="noopener noreferrer"`）；② 可整段粘贴官方链接或分享文案的文本框（≤4000 字符）、当前平台提示、剪贴板粘贴按钮、解析按钮、前端格式拦截与 loading；③ 解析结果卡展示主图缩略图、标题、平台、店铺 / 品牌 / 分类 / 参考价（未展示则标“页面未展示”）、图片数、官方来源链接与 warnings，「应用到新建商品表单」才映射；解析后弹窗自动滚动到结果完整可见。映射 `ProductsView.applyOfficialLink(product)`：重置为空表单，填充仓库名称 / 上架名称、上架数量=100、可展示的分类 / 品牌 / 价格 / 主图 / 图集 / 描述 / 属性（含“官方来源”“微信小店商品标识”等，不编造规格或 SKU）、状态 READY；提示用户核对并补充价格、库存、SKU、规格，只有点击「创建商品」才会落库。按钮文案仍为「热门采集」，弹窗标题“热门商品采集 · 官方商城选品”，说明已切换为官方商城入口搜索、复制链接方式。
- **现实约束**：微信小店有可公开访问的 HTML 商品页（如 `https://store.weixin.qq.com/shop/a/...`，2026-12-22 用真实公开商品链接解析成功，公开页仅暴露标题、店铺、主图、微信小店商品标识等，参考价 / 型号 / SKU 不在 HTML 中）；抖音商城与快手小店的页面为登录 / 客户端渲染，未实测，可能返回 422。本功能不是实时榜单、不是平台官方搜索 API、不是爬虫绕过；需要榜单或完整 SKU 数据请走正规授权开放接口或手动维护。详见 `docs/HOT_RANKING.md`。

### 4.4 微信小店稳定版接口凭据（v0.6.0）

- **入口**：`POST /api/shops/wechat-credential/check`（`@PreAuthorize("hasAuthority('shop:write')")`，只检测不落库）；保存通过 `POST /api/shops` 或 `PUT /api/shops/{id}` 的 `ShopRequest.wechatCredential` 字段。`ShopService.create/update` 调用 `WeChatCredentialService.prepareChange`，先完成格式校验和远端检测，成功后才在同一事务中保存店铺与 `shop_wechat_credential`；失败抛业务 400，不改数据库。非 WECHAT 平台不能配置该凭据。
- **请求 `WeChatCredentialRequest`**：`appId`（trim 后必须匹配 `^wx[0-9A-Za-z]{16}$`）、`appSecret`（trim 后必须为 32 位十六进制 `[0-9A-Fa-f]{32}`）、`forceRefresh`（可空，默认 false）。保存时已有凭据且 AppSecret 留空：AppID 未变且不强制刷新则保留原凭据；更换 AppID 必须填新 secret；`forceRefresh=true` 且 secret 留空会用已保存凭据重新向微信请求；保存新凭据必须同时提供 AppID 与 AppSecret；不提供单独清除凭据的端点（店铺改为非微信平台时会删除旧凭据）。
- **官方调用 `WeChatStableTokenClient`**：默认 `POST {app.wechat.stable-token-url}` = `https://api.weixin.qq.com/cgi-bin/stable_token`，JSON 请求体 `{grant_type:"client_credential", appid, secret, force_refresh}`。**2026-12-23 起传输层使用 `JdkClientHttpRequestFactory` + JDK `HttpClient`（HTTP/1.1，不跟随重定向，连接 / 读取超时各 `app.wechat.timeout-seconds` 秒，默认 10，不是查询超时 8）**；用 `ObjectMapper.writeValueAsBytes(payload)` 得到字节数组后发送，`.contentLength(requestBody.length)` + `.contentType(MediaType.APPLICATION_JSON)` + `.accept(MediaType.APPLICATION_JSON)` + `User-Agent: ProductWarehouse-WeChatStableToken/1.0`，**固定 Content-Length、不使用 chunked**。真实微信网关对旧的 `SimpleClientHttpRequestFactory` chunked 请求返回空体 HTTP 412；若上游代理仍改写传输编码导致 412，会返回 `HTTP_412` 并提示检查 Content-Length / chunked。对 HTTP 200 与 HTTP 异常响应都解析 `errcode/errmsg`；只有 `errcode` 为 0（或缺失）且 `access_token` 非空、`expires_in>0` 才判成功。使用 `force_refresh=false` 时遵守微信稳定版接口的普通调用额度与缓存规则（文档约定 `expires_in` 通常 7200 秒）；`force_refresh=true` 受微信官方限制（每天最多 25 次且间隔 ≥30 秒），后台不绕过。错误码映射提示：40013 AppID、40125 AppSecret、40164 IP 白名单、45009 每日上限、45011 频率等；网络异常 / 非 JSON / 缺少字段各自返回错误码，异常消息绝不包含 secret 或 token。嵌入夹具 `WeChatCredentialIntegrationTest` 会拒绝 chunked / 缺少 Content-Length 的 POST（返回空体 412），用于防回归。
- **加密存储**：`shop_wechat_credential(id, shop_id UNIQUE FK shop ON DELETE CASCADE, app_id, app_secret_cipher, access_token_cipher, token_expires_at, verified_at, created_at, updated_at)`（Flyway V5 PG/MySQL）。`CredentialCipher` 使用 AES-256-GCM，`app.wechat.credential-key` 来自 `APP_WECHAT_CREDENTIAL_KEY`，密文带随机 IV + 认证标签；更换主密钥会使旧密文无法解密，必须重新录入。仅 `check` 不落库：成功时 token 只在服务端内存返回给调用方并且不写响应 / 日志 / DB；保存凭据成功后 AppSecret 与 access_token 才以密文落库。
- **响应**：`WeChatTokenCheckResponse{success, message, errCode, errMsg, solution, expiresIn, checkedAt, tokenValidUntil, endpoint, apiMode}`；失败 `success=false` 时 `errCode` 是微信 errcode 或 `HTTP_<status>` / `CONFIG_ERROR` / `NETWORK_ERROR` / `INVALID_RESPONSE`，`errMsg` 是微信 errmsg，`solution` 给处理建议（可能为 null）。**任何响应绝不包含 appSecret / access_token**。`ShopResponse.wechatCredential` 仅对有管理权 (`manageable=true`) 的 WECHAT 店铺返回，字段 `WeChatCredentialInfo{appId, configured, verified, apiMode:"STABLE_TOKEN", verifiedAt, tokenValidUntil, tokenValid}`；没有凭据返回 `configured=false, verified=false, appId=null`；非微信或非可管理返回 null。`tokenValid = tokenValidUntil > now`，`API 未接入` 在未配置或 token 过期时展示。
- **前端 `ShopsView.vue`**：店铺编辑 / 新增弹窗对微信平台展示凭据区块，AppID、AppSecret（password）初始为空、不回显已保存密钥；可勾选强制刷新；说明展示官方 endpoint、POST、`grant_type`、`force_refresh` 与有效期约定。点击「检测凭据（调用微信 stable_token）」仅 `POST /api/shops/wechat-credential/check`，不保存；保存修改才提交 `wechatCredential`。前端格式校验通过才发请求；失败面板展示 `检测未通过 · errcode <code>`、errmsg、处理建议；成功面板展示 `检测通过 · STABLE_TOKEN`、`expires_in`、token 有效至、检测时间。店铺列表显示 API 状态标签，未配置店铺示例「齐步供应链」显示 `API 未接入`；已配置但 token 过期为 `token 已过期`。
- **安全边界**：微信凭据输入仅在管理员 / 有 `shop:write` 的管理者编辑框出现；下发绑定店铺的接收人调用 list API 时不会得到 `wechatCredential` 字段（后端按 `manageable` 脱敏）。日志 / Result / 文档 / 前端 localStorage 不保存 AppSecret 或 access_token。**本机未存任何真实凭据；测试使用测试进程内的模拟微信 HTTP 夹具，以及 2026-12-23 用格式合法但故意虚构的测试凭据调用真实微信接口的阴性验证：修复传输层后得到 HTTP 200 业务 `errcode 40013 invalid appid`（不再是 412），未落库，响应脱敏证据见 `logs/verification/wechat412-after-fix.json`；未验证真实商家凭据下的 token 成功签发。为了让「齐步供应链」真正接入，用户必须在编辑弹窗填入微信小店后台的真实 AppID / AppSecret 并保存成功。**

## 5. 领域模型与数据库

### 5.1 表清单（Flyway V1–V7，PostgreSQL 与 MySQL 各一份）

| 表 | 说明 |
| --- | --- |
| `sys_org` | 组织（`id,parent_id,name,path,sort_order,...`），仅归属展示与目录 |
| `sys_user` | 用户（`username` 唯一、`password_hash`、`display_name`、`org_id`、`status`、`parent_id` 自关联；parent_id V2 增加） |
| `sys_role` / `sys_permission` | 角色（code/name/data_scope）与权限码字典（15 个权限） |
| `sys_user_role` / `sys_role_permission` | 用户-角色、角色-权限关联 |
| `product` / `product_sku` | 商品与 SKU；V3 增加上架名称 / 数量 / 库存代码 / 库存数量 / 视频地址 / 平台规格 JSON；`sku_code` 在商品内唯一；V6 增加跨节点来源 / 接收溯源列；**V7 增加 `wechat_info` JSON（非空，默认 `{}`）保存微信小店专有商品要素**。SKU 的微信条码 / 规格图保存在 `wechat_info.skuBarcodes` / `skuImages`（按 `skuCode` 映射），不另改 SKU 表 |
| `product_distribution` | 商品下发记录（V2；唯一 `(product_id,to_user_id)`） |
| `shop` | 店铺（平台、平台店铺 ID、状态、owner_id、org_id；凭证字段预留未存明文） |
| `shop_distribution` | 店铺下发绑定（V4；唯一 `(shop_id,to_user_id)`；店铺删除级联） |
| `shop_wechat_credential` | 微信小店稳定版凭据（V5；`shop_id` 唯一、删除店铺级联；AppSecret 与 access_token 为 AES-256-GCM 密文，另有 `token_expires_at / verified_at`） |
| `publish_task` | 发布 / 下架任务（类型、状态、商品 / 店铺快照、重试次数、下次执行时间、结果等） |
| `product_listing` | 商品在某店铺上架状态（`ON_SALE/OFF_SALE`、平台商品 ID；唯一 `(shop_id,product_id)`）；**V7 增加 `sku_map` JSON（本地 SKU 编码 → 官方 `sku_id`）、`last_synced_at`、`last_sync_action`、`last_sync_error`**，也供官方首次同步新建 OFF_SALE 记录 |
| `network_account` | V6 网络账号目录投影 / 归属记录（账号标识、用户名、节点码、归属节点、角色、状态等；详见实体 `NetworkAccount`） |
| `network_transfer_out` | V6 本节点发出的商品快照记录（transferId、目标节点、发送人、状态、清单哈希、收件时间等） |
| `network_import` | V6 收件包本地导入台账（来源 transferId / 商品唯一标识、导入后的本地商品 ID 与时间，用于幂等与追踪） |
| `network_audit_log` | V6 网络操作审计（建网、加入、邀请、同步、发送、导入等；不存密码 / 私钥 / 素材明文） |

> 迁移目录 `backend/src/main/resources/db/migration/{postgresql,mysql}/`：`V1__init.sql`、`V2__hierarchy_and_distribution.sql`、`V3__product_info_enhancement.sql`、`V4__shop_distribution.sql`、`V5__wechat_shop_credential.sql`、`V6__lan_network.sql`、`V7__wechat_product_sync.sql`。`platform_specs` / `wechat_info` 在 PG 为 `jsonb`、MySQL 为 `json`。V6 的 `network_account` 只投影目录，不保存密码散列；节点证书、私钥、信任设备、邀请码、隔离收件包在各自 agent 数据目录，不写业务数据库。V7 已在 PostgreSQL 测试库及隔离验收库由 Flyway 实际迁移；MySQL V7 未实机。

### 5.2 迁移与兼容

- 只追加迁移，Flyway `ddl-auto=none` 不自动改表。V2 为旧演示账号回填 parent 并加 leader2 / 权限 / 商品下发；V3 补齐演示商品新字段与演示媒体 / 规格；V4 建 `shop_distribution` 并授予 `shop:distribute`；V5 建 `shop_wechat_credential`；V6 加网络表与商品溯源列；**V7 只加 `product.wechat_info` 与 `product_listing.sku_map / last_synced_at / last_sync_action / last_sync_error`，不回填任何远端 ID、不改既有本地图片 / 通用字段或抖音 / 快手 platformSpecs**。已有商品新列 `wechat_info` 为 `{}`，同步仅在 UI 填好微信必填要素并保存时发生。
- 新库：先跑 V1–V5，再由 `DemoDataInitializer` 写入演示数据：6 个账号（admin/supervisor/leader/leader2/member/member2，统一密码 `Admin@123456`）、组织树、15 个权限、4 个角色、4 家店铺（微信小店 `WX-TEST-001`「齐步供应链」未配置凭据）、3 个商品、1 条商品下发、0 条店铺绑定、0 条微信凭据、0 个任务 / 上架记录。已有用户时不重复 seed。
- `PostgreSQL 16` 上 V5、V6、V7 均已实际迁移并通过测试；V7 的验收库仅使用独立 scratch 数据库，默认开发库 / 生产库未写入同步测试数据。MySQL V7 脚本已同步编写但未实机验证。

## 6. 发布任务与异步处理

1. `POST /api/tasks/publish` 或 `/delist` 在事务内完成校验并写 `PENDING` 任务，返回 `{created[], skipped[]}`，不等待平台调用。
2. Worker 默认每 2 秒轮询到期任务（启动延迟 5 秒、每批 10 条）；`PublishTaskProcessor.process(id)` 短事务认领 `PENDING → RUNNING`（`attempts+1`），事务外调用适配器 `publish()/delist()`。
3. 成功后新事务：任务 `SUCCESS`，写 `platformProductId/resultMessage/finishedAt`；上架 upsert `ProductListing=ON_SALE`，下架改 `OFF_SALE`。对已配置稳定版凭据且启用的 WECHAT，`WechatPlatformAdapter` 将上架 / 下架委托给 `WeChatProductSyncService`：上架先确认 / 写官方 `listing=1` 草稿提交审核并写本地 `ON_SALE`（表示已提交，并不表示线上审核通过），下架调用 `delisting`；上架任务前需先在本地新建 / 编辑商品时完成官方草稿同步。细节见 §16。
4. 失败记录截断错误；`attempts<maxAttempts`（默认 3）回 `PENDING`，`nextRunAt=now+retryBackoffSeconds×attempts`（默认 5 秒线性退避）；否则 `FAILED`。
5. 只有 `FAILED` 可由具备 `task:retry` 的用户调用 `POST /api/tasks/{id}/retry` 重置 `PENDING`、`attempts=0`、`nextRunAt=now`。前端在有进行中任务时约每 4 秒轮询。
6. 幂等：同一商品在同一店铺已有 `PENDING/RUNNING` 任务则跳过（带 `existingTaskId`）；每店每 UTC 自然日发布 + 下架任务达到 `app.publish.daily-limit-per-shop`（默认 100）返回 429 并回滚整批。
7. 下架要求该店存在 `ON_SALE` 上架记录；快照携带 `platformProductId`。下线店铺建议改 `DISABLED` 而非删除，以保留任务记录（外键保护）；删除店铺时 V4 绑定记录级联清理。
8. 发布 / 下架权限 `product:publish`；商品需可见（汇报链内或下发给本人）且非 `ARCHIVED`、至少一个 SKU；**目标店铺需在操作者汇报链内（自己的或下辖的）或已通过 `shop_distribution` 绑定给操作者**。绑定的店铺只读其用于任务，不赋予修改店铺权。

### 6.1 任务执行流（数据流）

```
POST /api/tasks/publish|delist ─▶ TaskService: 商品与店铺可见性/防重/配额事务 ─▶ publish_task(PENDING)
                                                                                    │
                         @Scheduled PublishTaskWorker ◀── 每 2s 读取到期 PENDING 批次 ─┘
                                          │
                                 PublishTaskProcessor.process(id)
                                   ├─ 短事务1：claim → RUNNING, attempts+1
                                   ├─ 事务外：PlatformRegistry → adapter.publish()/delist()（mock 或 WECHAT 官方商品接口）
                                   └─ 短事务2：成功→SUCCESS + ProductListing 更新 / 失败→重试或 FAILED
```

## 7. 平台适配层

- SPI：`PlatformProductAdapter`（`platform()`, `fetch()`, `publish()`, `delist()`）；记录 `ShopContext`、`ProductSnapshot`（含全部上架信息与平台规格）、`PublishCommand`、`DelistCommand`、`FetchCommand`、`PlatformPublishResult`、`PlatformProductSnapshot`。
- `PlatformRegistry` 收集适配器 Bean；`DouyinPlatformAdapter` / `WechatPlatformAdapter` / `KuaishouPlatformAdapter`。
- `AbstractMockPlatformAdapter`：`app.platform.mock-enabled=false` 时抛 `PlatformApiException`（开放平台 API 尚未接入），Worker 按重试策略处理；开启时 `publish()` 返回 `MOCK-<PLATFORM>-<shopId>-<productNo>`、消息「模拟发布成功」并追加已应用规格维度；`delist()` 沿用原 ID 返回「模拟下架成功」；`fetch()` 仅占位。
- **`WechatPlatformAdapter`（v0.9.0）**：注入 `WeChatProductSyncService`；`publish(ShopContext, ProductSnapshot...)` 仅在 `hasCredential(shopId)` 为真（店铺启用中 WECHAT 且 `shop_wechat_credential` 有记录）时走官方商品路径，否则调用父类 MOCK。`delist` 同样按 hasCredential 分流。`ProductSnapshot`、`PublishCommand`、`DelistCommand` 通过兼容重载携带 `wechatInfo` / 现有 `platformProductId` / `productId`；`PlatformPublishResult` 可携带 SKU 映射。抖音、快手适配器未改。
- 接入真实平台：其余平台仍需实现真实 `publish/delist/fetch`（签名、鉴权、类目映射、SKU 规格、素材转存、限流、幂等）和凭据接入；`ShopContext.credentials` 仍是预留 Map，真实微信凭据只在服务端加密表使用，没有明文凭证列 / 前端存储。

## 8. 前端结构与管理界面

```
frontend/src
├─ main.ts / App.vue / styles/main.css
├─ api/        http.ts（axios 实例、统一错误、401 清理登录态）、auth/product/shop/task/dashboard/user/meta/distribution/media/network.ts
├─ stores/     auth.ts（Pinia：token、user、hasPerm、hasRole）、network.ts（网络模式、本机节点、账号目录）
├─ router/     index.ts（登录守卫、权限 meta、requiresAdmin 守卫）；router/meta.ts
├─ layout/     MainLayout.vue（深色侧栏、顶栏、管理员专属接口一览菜单、网络/设备与收到的商品入口、网络 chip）
├─ views/      LoginView、DashboardView、ProductsView、ShopsView、TasksView、ApiListView、UsersView、SetupView、NetworkView、InboxView
├─ components/ AiGenerateDialog.vue、HotCollectDialog.vue（链接 / 关键词双模式采集外壳）、HotSearchPanel.vue（平台搜索、跨页多选和批量采集）、SendProductsDialog.vue、WechatProductFields.vue（微信小店商品要素表单）
├─ data/       apiList.ts（v0.12 仍为 56 个端点元数据，管理员接口一览页面数据源）
├─ types-ui.ts 前端展示辅助类型
└─ utils/      dict.ts（中文标签与颜色、格式化）
```

- **登录页 v0.8.0**：单机模式显示 6 个演示账号快捷卡片（统一密码 `Admin@123456`）和演示提示；没有任何注册入口。局域网模式下切换为「用户名@节点码」登录，若本机目录可用则以网络账号卡片只填登录名（不填密码）；跨节点密码由归属节点验证。首次设置 `/setup` 在单机模式下会重定向到 `/dashboard`，网络未初始化且未配置邀请时不提供可绕过的入口。
- **管理员专属接口一览**：`auth.hasRole('ADMIN')`（或等价角色检查）决定侧栏是否显示菜单；路由 meta `requiresAdmin` + `beforeEach` 拒绝非管理员直接跳转（重定向 `/dashboard`）；页面显示 v0.11 的 56 个端点（52 个业务 + 4 个系统，12 个展示模块）并带搜索、模块筛选、展开参数 / 请求体 / 响应说明；v0.7–v0.9 历史为 50 个、v0.10 为 54 个。其它角色的面板无此入口。
- **商品仓库 v0.9.0**：表格显示主图缩略图、标题 / 编号、下发标记、分类 / 品牌、状态、SKU / 价格、归属、更新时间、操作（下发、发布、下架、编辑、删除按权限与 `manageable` 显示）；顶部按钮依次为「刷新」「下发所选商品」（有 `product:distribute` 时显示）「发送到设备（N）」（`canSendNetwork` 时显示）「官方商城采集」（有 `product:write` 时显示）「新建商品」；支持多选批量下发、接收人选择、结果反馈。新建 / 编辑表单含基础信息、上架信息、媒体上传 / 预览 / AI 工坊、仓库属性、SKU 动态行、通用平台规格编辑器，以及**微信小店专属的官方商品要素区**（`WechatProductFields`：标题 / 短标题 / 品牌 / 三级类目 / 主图与详情图 / 详情文本 / 属性 / 发货与运费 / 服务与售后 / 限购 / 首页隐藏）；SKU 动态行新增**微信商品条码**与**微信规格图**。下发只读商品展示“由 XX 下发 · 仅可查看与发布 / 下架”，操作只剩发布、下架；网络导入的草稿为本地新建商品，归属本机网络管理员，可继续编辑或上架。底部模式提示区分「适配器 MOCK 模式」与「微信小店官方接口已启用（其他仍 MOCK）」，仅提示总体能力，不逐店保证同步成功。
- **PW-LAN 页面（v0.8.0）**：`SetupView` 三步式首次设置（创建网络 / 邀请码加入，管理员账号在本机网络初始化时创建）、`NetworkView` 显示本机节点 / 网络角色 / 已信任设备 / 同步目录 / 网络审计，管理员可生成邀请码、同步目录，成员可刷新状态；`InboxView` 显示待确认的隔离收件包、来源节点、清单 / SKU / 媒体数量与说明，确认后显示成功横幅与「去商品仓库查看草稿」，空态可刷新收件箱；`SendProductsDialog` 从已选商品生成发送清单，选择其他已信任设备、填写 ≤500 字留言，发送成功后显示已送达隔离收件箱提示与查看发件记录。单机模式下不显示「网络与设备」「收到的商品」「发送到设备」，既有导航与登录不变。
- **店铺管理 v0.6.0**：列表顶部 / 行内提供「下发」操作（基于 `shop:distribute` 显示）；支持勾选批量下发、接收人只显示当前操作者下辖且 ACTIVE 的成员（可全选 / 取消全选）、可选说明 ≤500 字、确认弹窗、成功 / 跳过数量与原因结果；接收人在列表看到绑定店铺，带有「上级下发」徽标和“由 XX 下发 · 可查看并用于发布”提示，操作没有编辑 / 删除，绑定店铺在发布 / 下架选店时可选。管理员 / 主管 / 组长仍可新增、编辑、删除有权店铺（规则见后端）。
- **微信小店凭据**：编辑 / 新增微信店铺时展示 API 接入表单与 stable_token 合约提示，可只检测（不保存）或随店铺保存；列表显示 `API 未接入` / `API 已接入` / `token 已过期`；AppSecret 不回显，凭据只对有管理权者可读。详见 4.4。
- **热门采集（官方商城选品，v0.7.0）**：`HotCollectDialog` 提供三平台官方商城主页入口，用户自行搜索并点开商品后复制网页链接或含链接的分享文案；粘贴解析后显示官方公开字段、未公开提示与官方来源链接，再应用到新建表单。没有实时 / 演示榜单切换，也不再展示任何 DEMO 热榜候选。
- **AI 素材工坊**：生成演示图片 / 视频并应用，明确标注 DEMO 与配置提示。
- **人员管理**：层级图、逐级开户按钮（文案随角色变化）、成员表（角色 / 状态 / 组织 / 直属上级 / 创建时间）、新增成员弹窗（用户名、初始密码、固定角色说明）、启用 / 停用（带级联说明）。
- **其他页面**：工作概览（统计卡片、快捷入口、最近任务、当前账号权限；接口一览快捷按钮也仅管理员可见）、发布任务（筛选、结果消息、失败重试、自动刷新）、接口一览（仅管理员）。
- **字典**：`utils/dict.ts` 统一中文标签与颜色；页面文案中文。

## 9. 配置说明

配置集中在根 `.env` / `.env.example`（Compose 读取）、`backend/src/main/resources/application.yml`、`application-test.yml`；环境变量可覆盖 yml。`.env.example` 为模板，**不得提交真实密钥**。修改 `.env` 后宿主需重启后端，Compose 需重建 backend（`--force-recreate` 确保新环境变量生效）。

| 配置 / 环境变量 | 默认值（开发） | 说明 |
| --- | --- | --- |
| `POSTGRES_PORT` / `REDIS_PORT` | `15432` / `16379` | 宿主机映射端口，避开本机常见端口 |
| `POSTGRES_DB` / `POSTGRES_USER` / `POSTGRES_PASSWORD` | `management_system` / `pw_admin` / `pw_dev_password` | 开发口令，生产更换 |
| `REDIS_PASSWORD` | dev 示例 | 仅基础设施预留；后端当前不依赖 Redis |
| `DB_URL` / `DB_USERNAME` / `DB_PASSWORD` | `jdbc:postgresql://127.0.0.1:15432/management_system` / 同上 | 宿主连接串；切 MySQL 改 URL 与驱动 |
| `APP_JWT_SECRET` | 开发示例（≥32 字节） | HS256 密钥，生产更换 |
| `APP_CORS_ALLOWED_ORIGINS` / `BACKEND_CORS_ORIGINS` | 5173 / 8088 两个本地来源 | 浏览器 Origin 白名单；局域网 IP 访问需追加 `http://<IP>:8088`；修改 env 后需重建容器 |
| `APP_SEED_DEMO` | `true` | 仅用户表为空时写入演示数据；生产 `false` |
| `APP_PLATFORM_MOCK` | `true` | 适配器 MOCK 回退开关。WECHAT 且店铺启用并已保存稳定版凭据时 `WechatPlatformAdapter` 直接走官方商品接口，不依赖此开关；其余 WECHAT 与抖音 / 快手仍按此开关（`false` 且无真实实现会报「开放平台 API 尚未接入」） |
| `APP_PUBLISH_WORKER_ENABLED` / `_POLL_MS` / `_INITIAL_DELAY_MS` | `true` / `2000` / `5000` | Worker 开关 / 轮询 / 首次延迟（ms） |
| `APP_PUBLISH_BATCH_SIZE` / `_MAX_ATTEMPTS` / `_RETRY_BACKOFF_SECONDS` | `10` / `3` / `5` | 批次 / 最大尝试 / 线性退避基数（秒） |
| `APP_PUBLISH_DAILY_LIMIT` | `100` | 每店每日（UTC）发布 + 下架总配额 |
| `APP_MEDIA_STORAGE_DIR` | `./data/uploads`（容器 `/app/data/uploads`） | 上传目录 |
| `APP_MEDIA_MAX_IMAGE_BYTES` / `_MAX_VIDEO_BYTES` | `10485760` / `209715200` | 图片 10MB / 视频 200MB |
| `APP_AI_API_KEY` | 空 | AI 素材；留空 DEMO，配置后 OpenAI 兼容图片 |
| `APP_AI_BASE_URL` / `IMAGE_MODEL` / `IMAGE_SIZE` / `TIMEOUT_SECONDS` | OpenAI 默认 / `gpt-image-1` / `1024x1024` / `90` | AI Provider；真实视频未接入 |
| `APP_HOT_TIMEOUT_SECONDS` | `8` | 官方商品 HTML 页连接 / 请求超时秒数 |
| `APP_HOT_MAX_REDIRECTS` | `3` | 手动重定向最大跳数；每跳重新做同平台官网域名与公网地址校验 |
| `APP_HOT_MAX_RESPONSE_BYTES` | `2097152` | 单个官方 HTML 文档最大读取字节数（2MB），超出 413 |
| `APP_HOT_ALLOW_PRIVATE_HOSTS` | `false` | 仅用于自动化测试的本地夹具放行；生产必须 `false`，否则回环 / 私网目标可被请求 |
| `APP_WECHAT_STABLE_TOKEN_URL` | `https://api.weixin.qq.com/cgi-bin/stable_token` | 微信小店稳定版 access_token 官方端点；仅后端服务端调用 |
| `APP_WECHAT_API_BASE_URL` | `https://api.weixin.qq.com` | 微信商品、图片与审核等官方接口基址；**生产必须保持官方 HTTPS 地址**，仅本地契约测试改为受控回环桩。不要配置第三方中转，不记录完整带 token 的 URL |
| `APP_WECHAT_TIMEOUT_SECONDS` | `10` | 调用 stable_token 的连接 / 读取超时秒数（与热门采集超时 8 秒无关） |
| `APP_WECHAT_CREDENTIAL_KEY` | 开发占位密钥（仅开发；生产必须更换） | AES-256-GCM 主密钥材料；更换后已保存密文不能解密，需重新录入凭据。**不得提交真实值** |
| `FRONTEND_PORT` / `SERVER_PORT` | `8088` / `8080` | Compose 端口映射 / 宿主后端端口 |
| `VITE_API_BASE_URL` | `/api` | 前端同源 API 相对路径 |
| `APP_NETWORK_ENABLED` | `false` | PW-LAN 开关；默认不启用。为 `true` 时后端要求本机 agent 已初始化 / 可通信，登录、开户、启停走网络校验；单机流程仍保留 |
| `APP_NETWORK_AGENT_URL` | `http://127.0.0.1:18444` | **本机**认证助手控制口（只走回环）；不是对端节点 URL |
| `APP_NETWORK_AGENT_TOKEN` | 空 | 与 agent 的 `PW_AGENT_TOKEN` 相同，≥24 字符；只用于后端→本机控制口 Bearer |
| `APP_NETWORK_TIMEOUT_SECONDS` | `20` | 后端调用本机 agent 的读超时；AgentControlClient 连接超时取 min(5, 此值) |
| `APP_NETWORK_TOKEN_TTL` | `PT30M` | 后端签发控制令牌有效期（给 agent 控制 API），不是用户 JWT TTL |
| `APP_NETWORK_MAX_TRANSFER_BYTES` | `26214400`（25MB） | 后端构建 / 接收快照包的总字节上限 |
| `PW_AGENT_TOKEN` / `PW_AGENT_DATA_DIR` | 必填 / `./auth-agent-data` | agent 控制 API 密钥（≥24）与本机数据目录（CA、节点证书、信任设备、邀请码、目录、隔离收件箱） |
| `PW_AGENT_PEER_PORT` / `PW_AGENT_CONTROL_PORT` | `18443` / `18444` | agent 节点 mTLS 监听端口（全接口）/ 控制口（仅 127.0.0.1） |
| `PW_AGENT_ADVERTISE_URL` | `https://127.0.0.1:18443` | 写入节点记录供对端连接；真实局域网必须配置为对端可达的 `https://<LAN-IP或域名>:<peer-port>` |
| `PW_AGENT_MAX_TRANSFER_BYTES` | `26214400`（1KB–200MB） | agent 单个收件包上限；与后端默认值独立设置 |

## 10. 部署与运维

### 10.1 本机开发

```powershell
cd "E:\DSH WorkState\Management Syetem"
powershell -NoProfile -ExecutionPolicy Bypass -File scripts\start-infra.ps1    # 确保 WSL Docker 引擎、postgres+redis 健康
powershell -NoProfile -ExecutionPolicy Bypass -File scripts\dev-backend.ps1    # 宿主 8080 后端
powershell -NoProfile -ExecutionPolicy Bypass -File scripts\dev-frontend.ps1   # 宿主 5173 Vite
mvn -f backend\pom.xml test
```

- 需 Java 21、Maven 3.9+、Node 22+（本机 26）+ pnpm 12。宿主前端 `/api` 代理到 `http://127.0.0.1:8080`（`VITE_PROXY_TARGET` 可改，端口 `--port`）；代理规则使用 `^/api/` 前缀，避免吞掉 `/api-list` SPA 路由。Vite 在 Windows 设置了 `watch.usePolling` 避免 EBUSY。局域网模式每节点手动启动认证助手 + 独立数据库 / 媒体目录 / 后端 / 前端，完整命令见 `README.md` §4.3。
- 基础设施用 Compose `postgres` / `redis`；`scripts/start-infra.ps1` 适配本机 WSL Docker；`dev-backend.ps1` 读取根 `.env`。
- 测试库 `management_system_test` 由 Flyway 自动迁移，测试 profile 关闭 Worker、保留演示种子；集成测试共用测试库，不同测试类自建独立数据；开发库应保持演示基线（6 用户、4 店铺、3 商品、1 商品下发、0 店铺绑定、0 任务）。
- 干净重建：删除 / 重建开发库后启动后端由 Flyway V1–V7 + seed 初始化；生产慎用。已有开发库升级由 Flyway 自动追加 V5 凭据表、V6 溯源列与网络表、V7 `wechat_info` 与 listing 同步列，不改既有店铺 / 商品通用内容。启用局域网时 `DemoDataInitializer` 跳过 seed，请通过 `/setup` 建网并初始化管理员。

### 10.2 全容器栈

```powershell
cd "E:\DSH WorkState\Management Syetem"
docker compose --profile full up -d --build --wait
docker compose --profile full ps
docker compose --profile full logs -f backend
# http://localhost:8088 （前端 + /api 反代 + Swagger + Actuator）
docker compose --profile full down            # 停止保留卷；仅重建后端 up -d --build --wait backend
```

- `backend/Dockerfile`：maven:3.9-eclipse-temurin-21 多阶段构建（先 `dependency:go-offline` 缓存，国内网络可能较慢）→ eclipse-temurin:21-jre-alpine；非 root `app`（UID100/GID101），启动前创建并属主化 `/app/data/uploads`；复制 `product-warehouse-backend-0.9.0.jar`；JVM `-XX:MaxRAMPercentage=75 -Duser.timezone=UTC`。**Dockerfile 版本名已改为 0.9.0，但镜像未重建验证**。
- `frontend/Dockerfile`：node:22-alpine + pnpm 12.30.1 构建 → nginx:1.27-alpine。Nginx SPA 回退；`/api/` 反代 `backend:8080` 保留前缀；`client_max_body_size 210m`；默认只允许 127.0.0.1 与私网段访问 `/api/`。
- 命名卷：PostgreSQL、Redis、媒体。不要普通升级用 `down -v`。旧版媒体卷属主问题见 VERIFICATION：升级前确保 `/app/data/uploads` 属主 100:101（v0.5 Dockerfile 已自动创建属主）。
- **版本提示**：v0.9.0 已通过宿主构建、集成测试及本机临时隔离栈（后端 18080 / Vite 5174 / 本地契约桩 19090）的 Edge 浏览器验收；探针结束后验收栈已停，**默认 8080 / 5173 未由本轮重启或写入验收商品**。8088 容器**仍为 v0.4.0 旧镜像**（未重建，也不包含 PW-LAN 认证助手或 v0.9 微信同步），不要把它当作当前版本。要在容器中运行新版本须重新构建并按需设置 `APP_WECHAT_CREDENTIAL_KEY`、`APP_WECHAT_API_BASE_URL`、`APP_NETWORK_*` 等环境变量；Compose 只编排旧单机栈，不含 `auth-agent`。`.env.example` 保留凭据与网络配置位，旧 `APP_HOT_*` 榜单源变量已不被读取。变更 `.env` 后使用 `--force-recreate`。

### 10.3 生产上线检查清单（默认值仅适合开发）

- 更换 `APP_JWT_SECRET`、数据库 / Redis 口令与演示账号；`APP_SEED_DEMO=false`；若用 AI 图片，使用受控密钥与出站白名单。`APP_PLATFORM_MOCK=false` 会禁用无真实实现的平台 MOCK；真实微信店铺需另外配置凭据，未配置凭据的微信店也会报未接入。
- Nginx 收紧 IP 白名单、启用 HTTPS、限制上传体大小与访问日志敏感信息；后端不直接暴露公网。
- 上传目录挂持久卷或对象存储 / CDN，定期备份 `postgres` 与媒体卷。
- 配置 JVM 内存、线程、健康探针、外部监控与日志轮转。
- PW-LAN：生产默认保持 `APP_NETWORK_ENABLED=false`；确需启用时为每个节点独立准备数据库、媒体目录、agent 数据目录与 `PW_AGENT_TOKEN`（高熵随机值、≥24 字符，不提交版本库），后端仅调用 `http://127.0.0.1:<control-port>` 本机控制口；`PW_AGENT_ADVERTISE_URL` 必须是同网络对端可访问的 `https://<LAN-IP或域名>:<peer-port>`，在主机防火墙仅放行受信 LAN 的 peer 端口，不向公网暴露。备份 / 保护 CA 与节点私钥、agent 数据目录；不把密码散列跨节点复制。`PW_AGENT_CONTROL_PORT` 不绑定到非回环地址。当前没有证书吊销 / 设备移除 UI 或跨物理机 / 防火墙实测，上线前按实际 LAN 做双机连通、时钟偏差与断线恢复验收。
- 迁移只追加，不修改既有脚本；v0.9.0 已追加 V7（PostgreSQL / MySQL 各一份）。切换 MySQL 前先在独立环境验证双方言脚本与测试。
- 官方链接采集：生产保持 `APP_HOT_ALLOW_PRIVATE_HOSTS=false`；限制后端出站目标为平台官方域名、关注 DNS rebinding 与重定向风险；只允许读取公开 HTML，不向目标发送后台 Cookie / 凭据，不绕过登录或验证码。详见 `docs/HOT_RANKING.md`。
- 微信商品同步：配置并保护 `APP_WECHAT_CREDENTIAL_KEY`（更换后旧密文无法解密，需要重新录入）；`APP_WECHAT_API_BASE_URL` 和稳定版 token URL 使用官方 HTTPS 端点，仅允许后端出站到微信，不把 access_token 放日志或前端；确认本机 `APP_MEDIA_STORAGE_DIR` 内商品图片合法可读（仅 jpg/jpeg/png/bmp/webp，≤10MB/张且具备可读取尺寸）。保存 / 删除商品会在请求内调用微信；上线前在测试店铺验证类目、品牌 ID、运费模板、售后地址与资质要求，监控微信 `errcode`；官方草稿 / 审核 / 上架状态以微信返回为准，本地 `ON_SALE` 只表示提交审核，生产不得把它误当成线上审核通过。多店铺部分成功没有自动回滚 / 补偿，涉及多个有凭据 WECHAT 店铺时先备份并灰度启用。定期备份 `product_listing.sku_map` 与 `wechat_info`，避免重建后 SKU 映射丢失。

## 11. 数据库移植（PostgreSQL ↔ MySQL）

- 脚本成对维护：`backend/src/main/resources/db/migration/{postgresql,mysql}/V1..V7`。JPA 使用通用类型 `Long`、`Instant`、`BigDecimal`、`String`、`@JdbcTypeCode(SqlTypes.JSON)`（PG jsonb / MySQL json）；SQL 不用专属窗函数或存储过程。V6 新增 `product` 溯源列与 4 张网络表；V7 新增 `wechat_info` JSON 与 listing 同步列（见 §16）。MySQL V7 未实机。
- 切换 MySQL 示例：`docker run -d --name ms-mysql -e MYSQL_ROOT_PASSWORD=... -e MYSQL_DATABASE=management_system -p 13306:3306 mysql:8.4`，设置 `DB_URL=jdbc:mysql://127.0.0.1:13306/management_system?serverTimezone=UTC&allowPublicKeyRetrieval=true&useSSL=false`、`DB_USERNAME=root`、`DB_PASSWORD=...`、`SPRING_PROFILES_ACTIVE=mysql` 启动；`mysql-connector-j` 已在 pom。
- 当前验证：PostgreSQL 16 上 V1–V7 全部集成测试、宿主隔离栈 E2E 通过；MySQL 脚本到 V7 已编写但**未实机回归**。

## 12. 测试与验证策略

- 后端 SpringBootTest + MockMvc / Service，**v0.9.0 历史为 42 tests / 12 个测试类**（旧日志 `logs/verification/backend-v09-package.log`）；**v0.10.0 最终为 50 tests / 14 个测试类**，新增微信实时资料与规则、Goods 下载、解析器媒体 / 视频分片 / 账号换绑保护 / GIF 回归，详见 §17.7、[VERIFICATION.md](./VERIFICATION.md) 与 `logs/verification/backend-v010-final-test.log`。`WeChatProductSyncIntegrationTest` 原 5 tests 在 v0.9 覆盖新增 / 修改 / 提交 / 重提 / 下架 / 删除与失败回滚（见 §16），v0.10 扩展为 8 且继续通过。**v0.8.0 的网络协议 / 故障边界仍主要由 `auth-agent` 的 2 个测试与临时双节点 E2E 覆盖；后端没有 SpringBootTest 级别网络集成测试。**
  - `SecurityIntegrationTest`（5）：未登录 401、JWT 登录、各角色可见性（含汇报链与下发只读）、权限 403、参数 400。
  - `HierarchyDistributionIntegrationTest`（3）：逐级开户与越权禁止、跨团队不可见、商品下发只读 / 重复跳过 / 发布不可编辑。
  - `PublishFlowIntegrationTest`（3）：发布多店 → Worker 成功 / listing；下架；失败重试耗尽 → FAILED → 人工 retry；配额 429。
  - `ProductMediaIntegrationTest`（3）：上传鉴权与 multipart、魔数校验、类型大小拒绝、媒体读取、AI DEMO 边界；旧热榜 DEMO 断言已随功能移除。
  - `ShopDistributionIntegrationTest`（1）：店铺下发绑定与跳过规则、接收人可见并能用绑定店铺发布、不可编辑、无权限 403 / 不可见 404。
  - `OfficialHotProductLinkIntegrationTest`（3）：portals 合约、鉴权、resolve-link 输入校验 / 官方完整性 / SSRF 拒绝（MockMvc 断言不调用外部地址）。
  - `OfficialProductParserTest`（10）：微信公开数据、JSON-LD / OpenGraph 回退、商品标题提取、坏脚本 / 已下架页 / 特殊 IP 分类 / 域名校验等纯单元测试，仅使用合成 / 脱敏夹具。
  - `WeChatCredentialIntegrationTest`（5）：校验格式后调用稳定版接口且不落库 / 不泄漏；保存时仅加密落库并返回安全元数据；检测失败不保存店铺或凭据；空 secret 保持已存密钥、可强制刷新、切换平台清除旧凭据；绑定店铺的接收人看不到凭据元数据也不能调用检测。微信调用指向测试内嵌 HTTP 夹具，不访问真实微信。
  - `WeChatProductSyncIntegrationTest`（5）：内嵌 JDK HttpServer 模拟官方 `img/upload`、`product/add|get|update|delete|listing|delisting` 与审核撤回接口。验证新建商品（3 主图 + 规格图转存；元→分、库存、SKU 官方映射、微信字段与隐藏缓存过滤）、编辑（带 `sku_id` 更新、先暂存 official URL）、发布 / 再提审 / 下架、远程删除与本地清理；审核中编辑 / 删除失败回滚本地并留下可重试状态；缺凭据拦截删除真实 listing；无凭据时期 MOCK 店铺首次真同步后 listing 为草稿 OFF_SALE。**HTTP 契约桩是按官方文档自写的测试夹具，不等于真实微信沙箱或线上验收。**
  - `CredentialCipherTest`（2）：加密 / 解密使用不同随机 IV，能拒绝被篡改或异密钥密文。
- 认证助手（独立 Maven 模块 `auth-agent`）：**2 tests**（`LanAgentIntegrationTest`，JUnit 5 + 临时目录 + 回环随机端口，使用真实 mTLS 握手）：`enrollCrossNodeLoginSyncAndDirectoryProtection`（根节点初始化、邀请码入网、跨节点登录、目录同步、公开目录不泄漏密码材料）；`transferIsSignedQuarantinedIdempotentAndAckable`（邀请码一次性 / 重复 init 拒绝、错误密码、停用账号、同 ID 同内容幂等、同 ID 不同内容冲突、篡改包拒收不落隔离区、确认消包；由该测试方法覆盖网络协议安全断言）。
- 前端 `pnpm run build`（vue-tsc --noEmit && vite build）必须通过；`http.ts` 对 FormData 删除手动 Content-Type。v0.9.0 构建通过（6.86s，日志 `logs/verification/frontend-v09-build.log`）。
- 浏览器 v0.9.0：Edge headless CDP（1440×900），临时脚本 `%TEMP%\pw-v09-ui-e2e.mjs`（验收后已清理）对隔离栈（后端 18080→独立 DB `pw_v09_ui`，Vite 5174，Node 微信契约桩 19090）：管理员登录 → 新建商品打开微信官方要素区，填写标题 / 短标题 / 品牌 / 三级类目 / 三张本地上传主图 / 详情图 / 属性 / 快递与运费 / 基础服务 / 限购 / 售后 / 服务开关、SKU 条码与规格图 → 创建并断言本地商品 + 远程新增草稿、图片转存与元→分；编辑标题保存触发官方 `update`；创建后删除触发官方 `delete` 并清理本地；浏览器错误 0、日志标记 `CI_E2E_PASS`。**发布 / 下架的同步由后端集成测试对 JDK 契约桩覆盖，不在本浏览器脚本中。** 截图 `wechat-product-form.png`、`wechat-product-shipping.png`、`wechat-product-sku.png`、`wechat-product-edit.png`、`products.png`、`wechat-products-synced.png`；日志 `logs/verification/ui-v09-wechat.log`。
- 浏览器 v0.8.0（历史，保留）：`pw-v08-solo.mjs` 单机回归与 `pw-v08-lan-e2e.mjs` 本机回环双节点：邀请 / 目录登录 / 发送 DELIVERED / 确认导入 2 SKU 草稿；截图 `lan-*.png`。旧 `hot-dialog*.png` 已移除。临时验收脚本不纳入产品构建，精确证据见 [v0.8.0 验收归档](./VERIFICATION_v0.8.0.md)。
- 接口冒烟 / E2E 使用真实宿主 8080 与 5173；测试后开发库恢复基线。
- 精确命令、结果与限制以 `docs/VERIFICATION.md` 为准。

## 13. 预留扩展点与路线图

| 方向 | 扩展点 | 说明 |
| --- | --- | --- |
| 真实平台 API / 微信同步增强 | `PlatformProductAdapter.publish/delist/fetch` + `PlatformRegistry` + `platform.wechat` | v0.9.0：WECHAT 有稳定版凭据且启用时已接官方商品 add/update/delete、图片上传、listing/delisting、审核中撤回；抖音 / 快手及所有订单 / 物流接口仍 mock / 预留。后续：把当前部署用真实凭据验证，类目 / 品牌 / 运费模板选择器，官方审核事件 / 状态轮询与线上回填，多店补偿 / 幂等，更多官方高阶字段，远程素材直拉，限流 / 重试队列 |
| 官方商品采集 | `PlatformProductAdapter.fetch` + 归一化 DTO | 平台商品发布 / 同步的 `fetch` SPI 仍无真实实现；当前只有 `OfficialProductParser` + `HotProductLinkService` 的只读公开 HTML 链接解析（与正式商品同步分离） |
| 官方商城链接解析 | `HotProductLinkService` + `OfficialProductParser` + `OfficialMallCatalog` | 已支持三平台官方入口与公开商品 HTML 链接解析；后续可增加更多官方公开页字段 / 平台适配；不内置榜单、不用登录 Cookie / 爬虫，不承诺未实测平台或需登录页面可解析 |
| 真实 AI 视频 | `AiMediaService` 的 Provider 抽象 | 当前仅 DEMO 动画；可接合规真实服务 |
| 对象存储 | `MediaStorageService` 接口层 | 替换为 S3 / OSS + CDN / 签名 URL |
| 消息队列 / 锁 | `publish_task` + Worker + Redis | 高并发可换 MQ 或 Redis 锁，保证至少一次与去重 |
| 账号治理增强 | `identity` | 重设密码、角色配置 UI、换绑上级、登录失败锁定、审计日志 |
| 下发增强 | `product_distribution` / `shop_distribution` | 撤回、有效期、通知、批量查询、绑定历史 |
| 局域网多节点（PW-LAN） | `auth-agent` + `network` 包 + `/api/network/*` + Setup/Network/Inbox/SendProductsDialog | **v0.8.0 已实现基础闭环**：可选启用、mTLS 设备信任、一次性邀请码、跨节点登录、签名商品快照、隔离收件箱确认草稿与拒绝；已完成本机回环双独立节点验收。后续可扩展证书吊销 / 设备移除 UI、邀请码撤销、断线重试队列、真实多机部署向导 / 安装服务、跨节点改密与审计导出。未实现项不得宣称为已支持 |
| USB 物理密钥 / 自加密、GitHub 集成 | 预留 | 按用户要求不实现 |

## 14. 工程约定

- 不手改 `backend/target`、`frontend/dist` 等产物；由 Maven / pnpm 生成。不提交 `.env`、`node_modules`、`target`、`dist`、上传数据、临时测试脚本 / 夹具。
- 构造器注入；Controller 用 DTO record 输入输出；业务错误 `BusinessException(HttpStatus, message)`。
- 数据范围过滤在 Service / Specification；`@PreAuthorize` 不替代数据范围校验。
- 接口变更同步 Controller / DTO、`frontend/src/data/apiList.ts`、`docs/API_LIST.md`；架构变更同步本文、README、HOT_RANKING / VERIFICATION。
- 提交前至少通过 `mvn -f backend/pom.xml clean package`、`mvn -f auth-agent/pom.xml test`、`pnpm --dir frontend run build`；涉及容器或配置时再重建并核对 `/actuator/info` 与健康检查。**版本基线（2026-12-23；当前 v0.12.0 为 53 tests / 15 类并以 §19 与 VERIFICATION 为准，以下保留历史计数）：v0.11.0 为 53 tests / 15 类；v0.9 历史基线为 42 tests / 12 类 + auth-agent 2 tests；v0.10 为 50 tests / 14 类；v0.11 最终为后端 53 tests / 15 类、前端生产构建、隔离 Edge 24/24 checks，auth-agent 本轮未重跑。隔离验收使用独立库与端口，未向默认库写夹具；8088 容器仍为旧镜像；Flyway 仍 V1–V7，MySQL 未实机；微信、快手、拼多多均无真实商家凭据 / 真实线上验收；未做第二台物理机 / 真实局域网验收。**
- 文档版本：`info.app.version`、Maven 构件版本、登录页 / 页脚均为 `0.12.0`（2026-12-23）；历史章节中的 v0.8.0 / v0.9.0 / v0.10.x / v0.11.0 为较早发布记录。
- 当前默认开发库基线（未由本轮验收写入）：`sys_user=6`、`shop=4`、`product=3`、`product_distribution=1`、`shop_distribution=0`、`publish_task=0`、`product_listing=0`；`shop_wechat_credential` 行数 / 真伪凭据不在此断言，不在文档输出任何密钥或 token。**v0.9.0 自动测试用 `management_system_test`，浏览器验收使用隔离库 `pw_v09_ui`，两者均不写入默认库**；v0.8.0 使用 `pw_lan_a` / `pw_lan_b`（历史）。
- 测试夹具清理：`WeChatProductSyncIntegrationTest` 的 `@BeforeEach` 会清理测试库中残留的 `wechat-sync.local`（平台商品前缀 `SYNC-QA`）夹具商品 / 店铺；正常不会触及演示数据或其他测试。`pw_v09_ui` 为一次性验收库，探针结束已停用，不纳入产品脚本。

---

## 15. PW-LAN 局域网协作详细架构（v0.8.0；验收数据为历史记录）

### 15.1 设计目标与运行模型

- **本地优先**：每台设备仍是完整的本地仓库节点（Spring Boot + 本地 PostgreSQL / 媒体存储 + 本地账号投影 + 本地商品 / 店铺 / 发布），断网时本地业务不依赖其他节点。PW-LAN 只负责设备互信、账号目录投影与商品投递。
- **默认关闭**：`APP_NETWORK_ENABLED=false` 时不调用 agent，不展示网络 UI，不改写既有登录 / 开户 / 发品行为；打开后是真实身份网络模式，禁用演示种子且 fail-closed。
- **独立认证助手**：`auth-agent`（artifact `pw-auth-agent`，版本 1.0.0）是独立 Java 21 进程，不与 Spring Boot 共用 JVM / 数据库，仅通过本机回环控制 API 对接后端。agent 保存 CA、节点证书 / 私钥、已信任节点、账号目录（仅密码派生的可验证凭据，不向其它节点复制）、一次性邀请与隔离收件箱；数据目录必须每节点唯一并持久化。
- **可信边界**：设备和节点证书通过 mTLS 互信；账号保留归属节点，登录断言在归属节点验证；商品按签名清单传输，对端只进入隔离收件箱，接收方明确确认才在本机事务中导入为草稿副本。发件与导入不会修改发送方原商品，也不会自动上架。

### 15.2 角色与信任关系

| 角色 | 含义 | 关键约束 |
| --- | --- | --- |
| 网络管理员 / `ROOT` 节点 | 首次 `/setup` 创建网络的根节点设备，并初始化首位管理员账号 | 只能有一个根；根设备可生成邀请码邀请新设备入网 |
| 成员节点 `MEMBER` | 使用根管理员生成的邀请码通过 mTLS 加入的设备 | 入网后与其他已信任节点双相互信；不共享数据库或私钥 |
| 网络账号（`network_account`） | agent 中保留归属节点与上级链的账号，由本地 `sys_user` 投影承载 RBAC | 归属节点负责密码校验与停用状态；跨节点登录时需要本机目录可用且对方在线 |
| 认证助手 agent | 每节点独立运行，管理员用 `PW_AGENT_TOKEN` 保护其控制口 | 控制口只绑 127.0.0.1；peer mTLS 端口供 LAN 内节点连接 |

### 15.3 进程与端口

| 进程 | 默认端口 | 监听 / 协议 | 职责 |
| --- | --- | --- | --- |
| `pw-auth-agent` peer | `PW_AGENT_PEER_PORT=18443` | 全接口 mTLS 1.3，双向节点证书校验 | 入网握手、目录 / 节点查询、目录同步、签名清单与媒体投递、ack |
| `pw-auth-agent` control | `PW_AGENT_CONTROL_PORT=18444` | 仅 `127.0.0.1` HTTPS / HTTP 控制 API，Bearer `PW_AGENT_TOKEN` | 本机后端调用 agent：status / init / join / invite / directory / sync / transfer / inbox / ack |
| Spring Boot 后端 | 默认 `8080`（双节点测试 18080 / 18081） | HTTP（本机 / 反向代理） | 既有业务、网络模式 login / users 切换、`/api/network/*` 受控门面、商品快照与导入、审计落本地库 |
| Vite 前端开发 | 默认 `5173`（第二节点例 5175） | 浏览器访问，`/api` 代理到该节点后端 | SetupView / NetworkView / InboxView / 登录页目录 / 发送商品弹窗 |
| PostgreSQL / 本地媒体 | `15432`（宿主机映射；双节点独立库） | 每节点独立存储 | 网络投影与发件审计、商品草稿与去重记录；媒体目录每节点独立 |

真实局域网部署时 `PW_AGENT_ADVERTISE_URL` 必须是从对端可达的 `https://<本机LAN IP或DNS>:<peer-port>`；节点监听所有网卡，`advertise-url` 写入节点记录用于对端校验证书身份。`APP_NETWORK_AGENT_URL` 始终指向**本机**控制口，不是对端地址。当前没有自动发现 / NAT 穿透；防火墙需放行节点间 peer 端口（不要放行控制口到 LAN）。

### 15.4 关键流程

1. **创建新网络（首次设置）**：管理员在 `/setup` 提交网络名、设备名、管理员用户名 / 姓名 / 密码 → 后端 `POST /api/network/setup/init` → agent 生成本地 CA、根节点密钥与证书、初始化网络与根管理员账号（仅 agent 内保存凭据），协议版本 / 节点码生成 → 后端投影管理员为本地 `sys_user` + 角色 / 数据范围 → 审计 `network_initialized`。重复 init 拒绝。
2. **邀请并加入设备**：根管理员 `POST /api/network/invite`（默认 600s、一次性、60–3600s 夹取）→ 新设备 `/setup` 粘贴邀请码与设备名 → `POST /api/network/setup/join` → agent 验证邀请码并向根发起 mTLS 入网，签发成员节点证书并互信 → 目录同步投影 → 审计 `network_joined`；邀请码重用 / 过期拒绝。根与成员间信任为双向证书校验。
3. **跨节点登录**：登录页 `GET /api/network/directory` 展示已同步的 ACTIVE 账号卡（只含 handle / 显示名 / 角色 / 归属节点，无密码散列）→ 用户只在登录框填 handle → `POST /api/auth/login {username,password}` → 后端将请求交本机 agent → agent 通过 mTLS 询问归属节点校验凭据与账号状态 → 成功后本机投影同步并签发短时本地 JWT（`APP_NETWORK_TOKEN_TTL` 默认 `PT30M`）→ 前端加载该账号的本地角色 / 权限。停用账号不可登录。登录失败不泄漏密码与敏感细节。
4. **目录同步**：`POST /api/network/sync` 或后台定时刷新 → 本机 agent 拉取网络目录（公开身份摘要与状态）→ `NetworkProjectionService.sync` 投影为 `network_account` 和 `sys_user`（停用 / 启用沿上级链级联）→ 不复制密码散列、数据库或私钥。网络模式下 `GET /api/users`、`POST /api/users`、`PATCH /api/users/{id}/status` 由 `NetworkService` 先经 agent 执行（逐级开户、角色推导、越权规则不变），再回显本地投影。
5. **发送商品**：前端 `SendProductsDialog` 从商品仓库已选 / 商品列表选择本地可发送商品 → `POST /api/network/transfers/send` → 后端校验权限、数据范围、目标节点（必须是其他已信任节点）、非空最多 100 件、留言 ≤500、媒体上限 → 生成 `pw-product-bundle` v1 清单（商品字段 / SKU / 规格 / 属性 / 媒体哈希）→ agent 用发送节点私钥签名并保存发件记录 `SENDING` → mTLS 投递到目标 agent 隔离收件箱 → 验证签名 / 哈希后 ack → 后端 `DELIVERED`；失败记 `FAILED` 与 `lastError`。**`DELIVERED` 不是已入库。**
6. **收件箱确认导入**：接收端 `/inbox` 通过 `GET /api/network/inbox` 读隔离区 → 展示来源节点 / 账号、留言、签名清单摘要、SKU / 媒体数量 / 大小；此时 `product` 尚无这些记录 → 用户确认 `POST /api/network/inbox/{transferId}/import` → 后端在同一事务内校验包与清单哈希、按每件 `productUid` 去重、以 `ProductService.create` 新建本地 `DRAFT` 商品（不沿用旧 ID），把包内哈希媒体写入本机媒体库并生成本机 URL、保留外链素材、写入来源与接收字段、写 `network_import` 去重记录与审计 → 全部成功后 `ackInbox` 清除隔离包。重复导入进入 `skipped`，不覆盖已有商品，不自动上架。任一件失败整个导入事务回滚且不 ack。
7. **拒绝收件包**：`POST /api/network/inbox/{transferId}/reject` 仅校验存在并 `ack` 清除隔离包与写 `inbox_rejected` 审计，不创建商品；发件方既有 `DELIVERED` 历史保留。

### 15.5 数据结构、迁移与加密

- **Flyway V6**（`V6__lan_network.sql`，PostgreSQL / MySQL 各一份）：给 `product` 新增 `network_uid`（唯一）与 `origin_node_id`、`origin_node_name`、`origin_product_uid`、`origin_product_no`、`received_transfer_id`、`received_at` 等溯源 / 接收字段（实际列名 / 类型以脚本为准）；新增 4 张表：
  - `network_account`：网络账号本地投影（网络 uid、handle、显示名、角色、归属节点、parent uid、`local_user_id` → `sys_user`，无密码散列）。
  - `network_outgoing`：本机发件记录（transferId、目标节点、actor handle、商品数量 / 标题、留言、status、lastError、manifestHash、时间）。
  - `network_import`：已导入记录，`transfer_id + product_uid` 唯一去重，关联本机 `local_product_id`、来源、contentHash、导入人与时间。
  - `network_audit_log`：网络操作审计（actor uid / handle、action、target、detail、occurredAt）。
- **agent 数据目录**（默认 `./auth-agent-data`）：保存本地 CA、节点证书与私钥、已信任节点、账号目录 / 凭据材料、邀请码、隔离收件箱与确认状态；由 `PW_AGENT_DATA_DIR` 按节点独立指定。私钥等敏感数据用 AES-GCM 保护，节点间 TLS 为 TLSv1.3；CA / 节点私钥和 agent token 不进入仓库或前端。
- **证书与签名**：节点密钥 / 证书基于 EC secp256r1；清单签名使用 SHA256withECDSA；商品清单声明 `manifestFormat=pw-product-bundle, manifestVersion=1`，每件商品 `contentHash` 绑定规范化 JSON（数值规范化后计算）。agent 校验签名、信任节点、媒体哈希 / 媒体类型与大小；篡改或伪造清单拒收且不进入隔离区。
- **媒体**：白名单类型（具体以 agent / 后端实现为准，SVG 不支持）；本地上传媒体以 SHA-256 哈希进包，接收端写入本机媒体库；外部 `http(s)` 与内置 demo 素材保留引用，来自其他节点本地 URL 不被接受。单次上限默认 25MB（后端 `APP_NETWORK_MAX_TRANSFER_BYTES`，agent `PW_AGENT_MAX_TRANSFER_BYTES` 对单个收件包独立生效）；超过返回明确错误。

### 15.6 后端代码地图（`com.productwarehouse.network`）

- `api/NetworkController`：13 个受控端点与权限边界（详见 `API_LIST.md` §13）。
- `api/NetworkDtos`：`PublicStatus`、`InitRequest`、`JoinRequest`、`InviteRequest/Response`、`NodeView`、`DirectoryUser`、`SyncResult`、`TransferRequest`、`OutgoingView`、`InboxProductView`、`InboxView`、`ImportResult`、`RejectResult`、`AuditView`。
- `agent/AgentControlClient`：后端 → 本机 agent 的边界 HTTP 客户端，Bearer token、连接 / 读超时、统一错误映射；不暴露任意路径代理。
- `service/NetworkService`：状态、setup init/join、invite、nodes、sync、directory、网络模式 login / listUsers / createUser / updateStatus、审计、后台同步。
- `service/NetworkProjectionService`：agent 目录 / 节点 → `network_account` 与本地 `sys_user` / 角色 / 组织的投影，含停用级联与刷新。
- `service/NetworkTransferService`：商品快照清单、发送、发件查询、收件箱视图、事务导入 / 去重 / 媒体落盘 / 拒绝、审计；将外部输入当作不可信清单再次校验。
- `entity/*` 与 `repository/*`：`NetworkAccount`、`NetworkOutgoing`、`NetworkImport`、`NetworkAudit` 及 Spring Data JPA 仓库。
- `identity` / `security`：`AuthController.login`、`UserController` 在 `networkService.isEnabled()` 时转交 `NetworkService`；`JwtService.issue(principal, ttl)` 支持网络短时令牌；`DemoDataInitializer` 在启用网络时跳过演示种子；`application.yml` 的 `app.network.*` 绑定上述配置。没有新增独立认证路由，登录 / 开户路径与响应保持不变。

### 15.7 认证助手代码地图（`auth-agent`）

- `pom.xml` / `pw-auth-agent.jar`（Maven Shade，artifactId `pw-auth-agent`，版本 1.0.0，Java 21）；主类 `AgentMain`，入口参数在 `AgentMain` 中解析（v1 不提供 `--help`）。
- `AgentStore`：数据目录持久化（CA / 节点 / 账号 / 邀请 / 信任设备 / 收件箱）；`Crypto`：密钥生成、AES-GCM 私钥加密、EC 签名验证、证书处理；`Models`：记录结构。
- `AgentServer`：peer mTLS 1.3 `HttpsServer`（绑定网卡）与控制 API（仅 `127.0.0.1`）；`PeerClient`：通过 mTLS 调用其他可信节点的协议操作；`AgentException`：边界错误。
- 测试 `LanAgentIntegrationTest`（2）：`enrollCrossNodeLoginSyncAndDirectoryProtection`、`transferIsSignedQuarantinedIdempotentAndAckable`。使用临时目录与回环随机端口，验证真实 mTLS、一次性邀请码 / 重复 init、错误密码 / 停用账号、目录同步不泄漏私密字段、签名传输隔离、幂等重复投递、同 ID 不同内容冲突、篡改包拒收与 ack。

### 15.8 前端接入（`frontend/src`）

- `api/network.ts`：`NetworkStatus`、`NetworkDirectoryUser`、`NetworkNode`、`NetworkInvite`、`NetworkOutgoing`、`NetworkInboxItem`、`NetworkImportResult`、`NetworkRejectResult`、`NetworkAudit` 等接口类型与 `networkApi`（`/network/*` 调用，基于统一 http 的 `getData` / `postData`）。
- `stores/network.ts`：Pinia 网络状态、是否启用 / 已初始化、自己节点码 / 名称、目录 / 节点缓存与刷新动作；单机关闭时不影响既有 auth。
- `views/SetupView.vue`：首次设置三步式界面（创建网络 / 用邀请码加入）；本机 agent 不可达 / 已初始化时给出边界提示，不能绕过网络建号；单机关闭时路由重定向 `/dashboard`。
- `views/LoginView.vue`：单机显示 6 个演示账号卡；网络模式从 `/network/directory` 显示账号卡（只填 handle，不填密码），登录成功后按归属节点校验。页脚版本随构建更新（当前 `v0.9.0`；v0.8.0 验收时为 `v0.8.0`）。
- `layout/MainLayout.vue`：保留既有菜单；仅网络开启时展示网络 chip（网络名 / 本机节点码）及「网络与设备」（管理员可用邀请 / 审计，成员可查看状态与同步）「收到的商品」入口；非管理员仍无「接口一览」。
- `views/NetworkView.vue`：本机节点 / 角色 / advertise URL / 协议版本 / 节点与账号数量，一次性邀请码弹层与复制，已信任设备（本机标记、节点码、角色、advertiseUrl、指纹），已同步账号目录，审计列表，手动同步。
- `views/InboxView.vue`：隔离收件列表、来源 / 留言 / 清单 / 警告、确认导入（ElMessageBox 二次确认）与拒绝、导入成功横幅与「去商品仓库查看草稿」、空态；
- `components/SendProductsDialog.vue` + `ProductsView.vue`：仅 `canSendNetwork` 时显示「发送到设备（N）」、可筛选 / 全选 / 清空已选商品（归档不可选）、只列其他已信任设备、留言 ≤500、发送结果展示送达 / 失败与发件记录刷新；成功只表示进入对方收件箱，UI 文案明确不直接入库。`apiList.ts` 同步 50 条与「局域网协作」分组。
- 路由守卫：网络关闭时 `/setup` `/network` `/inbox` 重定向 `/dashboard`；未初始化但网络开启时允许 `/setup`，已初始化则导航到登录 / 主界面；非管理员访问受限管理视图按角色 / 网络状态重定向。单机模式浏览器 E2E 已断言无网络菜单 / chip。

### 15.9 API 与配置速查

- 网络端点 13 个（`/api/network`：`GET status`、`GET directory`、`POST setup/init`、`POST setup/join`、`POST invite`、`GET nodes`、`POST sync`、`GET audit`、`POST transfers/send`、`GET transfers/outgoing`、`GET inbox`、`POST inbox/{transferId}/import`、`POST inbox/{transferId}/reject`）；均为受控用例，参数 / 响应 / 权限见 `docs/API_LIST.md` §13。原登录 / 账号管理路径复用，不新增外部路由。
- 配置见 §9 表与 `README.md` §4.3：后端 `APP_NETWORK_ENABLED` / `APP_NETWORK_AGENT_URL` / `APP_NETWORK_AGENT_TOKEN` / `APP_NETWORK_TIMEOUT_SECONDS` / `APP_NETWORK_TOKEN_TTL` / `APP_NETWORK_MAX_TRANSFER_BYTES`，前端构建态不需要 agent token，由后端持密钥；agent 进程至少需要 `PW_AGENT_TOKEN`（≥24）、`PW_AGENT_DATA_DIR`、`PW_AGENT_PEER_PORT` / `PW_AGENT_CONTROL_PORT`、`PW_AGENT_ADVERTISE_URL`、`PW_AGENT_MAX_TRANSFER_BYTES`。两套服务必须使用相同共享密钥（backend `APP_NETWORK_AGENT_TOKEN` 与对应节点 agent `PW_AGENT_TOKEN`），不同节点各有独立 token 与数据目录。

### 15.10 安全边界与故障语义

- **身份**：单机模式本地 BCrypt 登录；网络模式要求 handle 与归属节点，停用 / 越权仍按既有规则拒绝；默认 8 小时 JWT 仅单机，网络模式本地 JWT 按 `APP_NETWORK_TOKEN_TTL`（默认 30 分钟）由本机签发。没有开放自助注册接口。
- **传输**：后端仅信任本机 agent 控制口；agent 间 TLS1.3 双向证书校验、邀请码一次性；清单签名与哈希校验防篡改 / 重放混淆；接收物先入隔离区，不自动执行或落商品表。
- **最小暴露**：浏览器 / 前端不持有设备私钥、CA 私钥或 agent token；目录仅返回公开身份字段；审计不写密码 / token / 素材内容；默认 `APP_NETWORK_ENABLED=false` 不扩大既有攻击面。
- **失败处理**：agent 不可达时 `/status` 明确 `agentAvailable=false`、`localLoginEnabled=false` 且受保护网络 / 登录操作 fail-closed，不降级到本地密码；初始化 / 加入后失败可通过 `/sync` 补拉目录；发送失败写入 `FAILED` + `lastError` 不伪造 `DELIVERED`；导入任一件失败整包不导入且不 ack，已导入再次重放进入 `skipped`。浏览器端对于预期冲突（如重复 init / 过期邀请 / 离线目标）给出可读错误提示。
- **未覆盖（诚实边界）**：仅本机回环双节点（独立进程 / DB / 存储 / 端口）实测，未验证两物理机 / 真实网卡 / 防火墙 / 跨网段 / 高延迟 / 时钟偏差 / 断线重连；无自动发现 / NAT 穿透 / 安装器服务 / 证书吊销 UI / 邀请码撤销 / 多主同步 / 离线队列合并 / 跨节点改密；不支持 SVG 传播；`reject` 与后端重复导入幂等没有单独自动化测试，`mvn test` 的网络协议断言主要来自 agent 的 2 个集成测试（后端另有 1 个归档校验单元测试），双节点 UI E2E 为临时脚本。v0.8.0 容器镜像未重建。

### 15.11 验证范围与边界（v0.8.0 历史验收记录）

| 验证 | 结果 / 证据 |
| --- | --- |
| 后端自动测试 | `mvn -f backend/pom.xml clean package`：37 tests（原 35 + `UuidV7Test` + `NetworkTransferServiceTest`），无失败；日志 `logs/verification/backend-v08-test.log` |
| auth-agent 测试 | `mvn -f auth-agent/pom.xml test`：2 tests 通过，覆盖入网 / 目录 / 跨节点登录 / 幂等与篡改包拒收 |
| 前端构建 | `pnpm --dir frontend run build`：vue-tsc + vite 构建通过（6.72s，仅 chunk 体积提示），日志 `logs/verification/frontend-v08-build.log`；接口一览 50 端点由最新构建后的页面截图确认 |
| 默认单机模式 E2E | Edge headless：既有单机登录 / 页面保持，`APP_NETWORK_ENABLED=false` 不显示网络 UI，安全重定向，浏览器错误 0 |
| 双节点本机回环 E2E | 两套独立 agent（19443/19453）、backend（18080/18081）、DB（`pw_lan_a` / `pw_lan_b`）、Vite（5174/5175）：建网 → 邀请 → 加入 → 目录登录 → 发送 → `DELIVERED` → 收件箱确认 → 导入两 SKU 草稿；通过（截图 `docs/screenshots/lan-*.png`） |
| 未验证 / 限制 | 真实第二台机器 / 局域网网卡 / 防火墙 / 跨网段 / 长时间断线恢复未测；MySQL 未实机；真实平台发布与 AI 视频仍预留；Docker 仍 v0.4.0；真实外网仅微信公开商品解析实测过，抖音 / 快手未外网联调（v0.7 范围） |

更细的命令、结果、缺陷与遗留边界见 [v0.8.0 验收归档](./VERIFICATION_v0.8.0.md)，部署 / 手动启动命令见 [`README.md`](../README.md) §4.3，需求背景见 [`LAN_INTERACTION_SYSTEM_DESIGN.md`](./LAN_INTERACTION_SYSTEM_DESIGN.md)。当前版本验证见 [`docs/VERIFICATION.md`](./VERIFICATION.md)。

---

## 16. 微信小店商品要素与官方同步详细架构（v0.9.0 基线；v0.10 增量与冲突处理见 §17）

### 16.1 目标、范围与诚实边界

- 目标：把**微信小店商品新增 / 更新的信息要素**落到仓库商品的填写、修改、查看与官方接口调用；使系统的新建、编辑、删除，以及已有的发布 / 下架任务，对已配置并启用的 WECHAT 店铺调用真实微信官方商品 API。抖音、快手适配器与 `platformSpecs` 编辑语义未改。
- 引导页 `https://store.weixin.qq.com/shop/goods/entry?...` 在未登录时只显示“登录超时”，无法据此读取页面内部要素；**字段契约依据微信开放文档**（[添加商品](https://developers.weixin.qq.com/doc/store/shop/API/channels-shop-product/shop/api_addproduct.html)、[更新商品](https://developers.weixin.qq.com/doc/store/shop/API/channels-shop-product/shop/api_updateproduct.html)、[删除商品](https://developers.weixin.qq.com/doc/store/shop/API/channels-shop-product/shop/api_deleteproduct.html)、[获取商品](https://developers.weixin.qq.com/doc/store/shop/API/channels-shop-product/shop/api_getproduct.html)、[商品管理指南](https://developers.weixin.qq.com/doc/store/shop/product/products/product_guide.html)、[图片上传](https://developers.weixin.qq.com/doc/store/shop/API/apimgnt/resource/api_img_upload.html)），不是从登录页面抓取的字段。
- **已实现并验收的**：微信商品字段表单与持久化、图片转存、官方商品 add/update/get/delete、listing/delisting、审核中撤回重试、SKU 映射持久化、本地失败回滚与旧 MOCK 兼容。验收是 42 个后端自动测试（新增 5 个集成用例）+ 自写本地 HTTP 契约桩的 Edge UI E2E。
- **未实现 / 未验收的**：没有真实 AppID/AppSecret 商家凭据，未请求真实微信商品接口、未在黑盒条件下验证图片尺寸 / 类目 / 品牌 / 资质等真实业务审核；未做审核事件回调、状态轮询或线上版本回填；未覆盖官方所有高阶可选字段；无类目 / 品牌 / 运费模板 / 售后地址在线选择器；远程 URL 图片、SVG / GIF、真实视频上传与 `head_videos` 未接入；无多店补偿事务；无批量或后台重放 UI。官方接口变更或更严格校验可能暴露新问题，生产使用必须先在测试店铺验证。

### 16.2 数据模型与字段映射

- **`product.wechat_info`（V7，JSON）**：仅存微信小店专有要素，不清空 / 覆盖既有通用资料；`ProductRequest` / `ProductDetailResponse` 末尾加 `wechatInfo` 并保留旧构造器重载；`ProductService.applyChanges` 在请求显式提供时替换、`null` 时保留旧值，服务端过滤所有以 `_` 开头的内部缓存键后再回显。缓存键 `_uploadedImagesByShop` 按 `shopId` 分离，因为官方 `mmecimage.cn/p/...` 图片 URL 与 AppID 作用域相关，不能让多个微信店铺共用同一缓存。
- **`frontend/src/api/types.ts`**：`WechatProductInfo` 是发送 / 回显的规范化结构；`WechatProductForm` 是界面模型，`frontend/src/components/WechatProductFields.vue` 负责编辑微信官方要素；`ProductsView.vue` 在新建 / 编辑时在通用基础字段下方展示微信专区、在 SKU 行增加条码与规格图、保存时转换提交并由后端清洗缓存。页面明确提示官方要素、图片 / 字段最终以微信审核为准；**不改抖音 / 快手的规格卡片字段与旧提交流程**。

| 界面 / `wechatInfo`（JSON 结构） | 官方 add/update 字段 | 本地转换与边界 |
| --- | --- | --- |
| `title`；未填时用通用 `listingTitle` / `title` | `title` | 必填；前端与后端均限制 ≤60；真实业务字符规则最终由微信校验 |
| `shortTitle` | `short_title` | 选填，≤20；为空不发送 |
| `headImages`（主图 URL 数组） | `head_imgs` | 要求去重后 **3–9 张**；每张先转官方永久 `img_url`；未填时可由通用 `mainImageUrl` + `images` 回退组成候选，但必须满足数量且可上传 |
| `descriptionImages` / `desc` | `desc_info.imgs` / `desc_info.desc` | 详情图缺省沿用主图；≤50；文案缺省使用商品 `description`，再缺省用标题；主图 / 详情图通过官方接口转存后才写入 payload |
| `categoryIds` `[一级, 二级, 三级]` | `cats_v2` 与旧 `cats` | 必须 3 个数字 ID（例如 10089 / 10123 / 101234）；当前以无 `name` 的 `[{cat_id: 数字}]` 发送两套字段，真实树 / 叶子合法性由微信校验；上线后一级类目是否可改以官方规则为准 |
| `attributes: [{key,value}]` | `attrs: [{attr_key,attr_value}]` | 选填；空省略；官方属性 ID 与类目模板约束由微信校验 |
| 通用 `stockCode`（库存商品代码） | `spu_code` | 非空时发送，裁剪到 64 字符 |
| `brandId` | `brand_id` | 选填，界面默认无品牌 `2100000000`；不验证品牌授权有效性 |
| `deliverMethod` 0 / 1 / 3 选择与 `deliverAcctTypes` | `deliver_method`、`deliver_acct_type` | 只允许 0 快递、1 无需快递·手机号、3 无需快递·可选账号；仅 3 时发送账号类型数组（默认 `[3]`；1 微信 openid / 2 QQ / 3 手机 / 4 邮箱） |
| `freightTemplateId` / `weightGrams` | `express_info.template_id` / `weight` | 仅在 `deliver_method=0` 时发送；模板 ID 纯数字按数字，否则字符串；重量正整数（克），均选填，当前无在线模板列表；最终模板类型 / 重量模版要求以微信校验为准 |
| `sevenDayReturn`、`freightInsurance`、`damageGuarantee`、`fakeOnePayThree`、`exchangeSupport`、`onsiteInstallation` | `extra_service` 各字段 | 每次 save 都发送必填的基础字段 `seven_day_return`（0–3）与 `freight_insurance`（0/1）；其他四个开关只在勾选时发送 `1`（未勾不发送，交给微信默认 / 类目要求） |
| `afterSalesDesc` | `aftersale_desc` | 选填，裁剪到 500 字符（前端计数提示 500） |
| `limitedPeriodType`（1–4 才处理）与 `limitedBuyNum` | `limited_info.period_type/limited_buy_num` | 两者均 >0 才发送；周期上限 4；选“不限购”不发送；真实业务上限由微信校验 |
| `afterSaleAddressId` | `after_sale_info.after_sale_address_id` | 选填，必须纯数字，以 Long 发送；不校验地址是否属于该商家 |
| `hideInWindow` | `hide_in_window` | 开关转换为 0 / 1；每次 save 都发送 |
| 通用 SKU：`skuCode`、`price` 元、`stock`、`attributes`；`wechatInfo.skuBarcodes[skuCode]`、`wechatInfo.skuImages[skuCode]` | `skus[]`：`sku_id` / `out_sku_id`、`thumb_img`、`sale_price`、`stock_num`、`sku_code`、`bar_code`、`sku_attrs` | 至少 1 个 SKU；有已存官方 `sku_id` 时带 `sku_id` 更新，否则 `out_sku_id=skuCode`（≤128）；`sale_price` 由元 ×100 HALF_UP 转整数分，>1,000,000,000 分拒绝；库存必须 ≥0 且 ≤ Integer.MAX_VALUE；条码裁剪到 64 字符；`sku_attrs` 来自通用 SKU `attributes`（非 `skuAttrs` 键）；规格图选填，未填 / 无映射时用首张官方主图；`status`、`sku_deliver_info` 等未单独暴露 |

> 说明：上表是当前实现的映射，不等同于宣称平台全部规则只在本地已经完整校验。官方对审核中的编辑 / 删除、资质、食品生鲜图数、标题合法性、SKU 数量 / 异步阈值、部分类目硬性必填等有更复杂规则；本地错误处理会把微信 `errcode/errmsg` 回传前端，用户可修正或等待审核。官方页面链接超过 4000 字或含特殊符号等输入边界由前端限制，后端只存清洗后的结构。

### 16.3 何时走真实微信、何时仍 MOCK

- **WECHAT 真实路径**：`WechatPlatformAdapter.publish/delist` 检查 `WeChatProductSyncService.hasCredential(shopId)`，它只检查 `shop_wechat_credential` 是否存在；`syncOnSave` 在 WECHAT + `ShopStatus.ACTIVE` 且存在凭据的店铺中逐个调用；`syncOnDelete` 只处理本地 listing 中 `platformProductId` 非空且不以 `MOCK-` 开头的 WECHAT 店铺。`shop.getStatus()` 的停用 / 缺失会在配置店铺查询时排除保存同步；发布任务原有校验仍要求店铺可见且 ACTIVE。
- **未配置凭据的 WECHAT、抖音、快手**：适配器走 `AbstractMockPlatformAdapter`，保留 MOCK ID 与「模拟发布成功」文案。即使 `platform.mock-enabled=false`，WECHAT 有凭据时仍走真实；无凭据则会得到「开放平台 API 尚未接入」（而不是静默降级为假成功）。
- **首次真同步会接管旧 MOCK listing**：若旧版曾在 WECHAT 店做 mock 发布，`product_listing.platform_product_id` 可能是 `MOCK-...` 且状态 ON_SALE；`hasRealPlatformId` 判定为 false，因此新建 / 编辑保存时在线创建的真实微信草稿会替换成官方 product_id，强制把 listing 置 `OFF_SALE`，不会把 MOCK 状态伪装为已上架。之后点击发布任务才会 `listing=1` 提交审核。
- **凭据移除属于未完善的运维边界**：若某商品存在真实 listing / 官方 ID 但后来凭据被移除，删除会被 `syncOnDelete` 预检阻止并给出「凭据不可用，无法删除远端商品」，保留本地数据。当前没有针对「真实已同步店铺在凭据被移除后继续发布 / 下架」的自动隔离或专门回归测试；上线时应固定维护真实店铺凭据，不把移除凭据当成关闭同步的受支持开关。

### 16.4 凭据与请求安全

- `WeChatAccessTokenProvider` 读取 `shop_wechat_credential` 的 AES-GCM 加密 AppID / AppSecret / token；当前 token 尚未到刷新窗口时直接解密使用，过期不足 300 秒或遇到 token 错误时调用 `WeChatStableTokenClient.fetch(appId, appSecret, forceRefresh)`，将新 token / expiresAt 重新加密保存；不向浏览器或日志泄露明文。
- `WeChatProductApiClient` 使用 JDK `HttpClient`、HTTP/1.1、JSON 字节体与显式固定 `Content-Length`，避免真实网关对 chunked POST 返回 412；图片上传为自建 multipart/form-data，字段名 `media`，`upload_type=0&resp_type=1&height=..&width=..`。`WeChatProductSyncService.withToken` 普通请求失败若为 40001 / 40014 / 42001，会强制刷新 token 后重试一次。
- 请求基址来自 `AppProperties.WeChat.apiBaseUrl`（env `APP_WECHAT_API_BASE_URL`，默认 `https://api.weixin.qq.com`）；stable_token 地址独立配置。生产只允许官方 HTTPS 端点；本地契约测试把两者都指向回环桩，**不应把测试桩配置带入生产**。token 只放在服务端请求 query / 内存，不在 API 响应；错误消息仅反馈 `errcode/errmsg` 与必要的安全描述，不打印请求 URL 或密文。

### 16.5 图片转存、缓存与尺寸

- 前端「上传主图 / 上传详情图 / 上传规格图」仍调用既有 `POST /api/media/upload`，保存到本机 `app.media.storageDir` 后得到 `/api/media/files/<文件名>`；微信不接受站内相对地址或普通外网任意 URL，因此 `WeChatProductSyncService.uploadOrReuse` 在后端读取本机文件、读取像素尺寸并调用官方图片接口转存。
- 图片类型：本机扩展名 / 字节须为 JPG / JPEG / PNG / BMP / WEBP（SVG / GIF 不接入），前端微信字段上传会先检查 JPG / PNG / BMP / WEBP 且单张 ≤10MB（官方 `resp_type=1` 同样为 10MB 上限，真实超限以微信返回为准）；尺寸由 `ImageIO` 或 WebP 头解析（VP8 / VP8L / VP8X），解析失败时有明确错误。官方响应取 `pic_file.img_url`（兼容 `data.pic_file.img_url`），字段为空则视为失败。已有 `https://mmecimage.cn/` 官方 URL 复用不重传；其他远程 URL 明确拒绝并要求上传到本机。
- 转存成功的 `source URL → official URL` 映射缓存在 `product.wechat_info._uploadedImagesByShop[shopId]`，保存到数据库后后续编辑 / 提交可复用；缓存属内部键，`ProductDetailResponse` 等接口会过滤 `_` 前导键，不暴露给浏览器。`wechat_info` 字段本身在前端只提交用户字段；后端重新合并缓存并清洗。测试 / E2E 断言隐藏键不出现在商品响应。
- `headImages` 与 `descriptionImages` 会分别转存；相同源 URL 指向同一缓存不重复上传；SKU 规格图在 SKU 循环内转存，主图 / 详情图 / SKU 图共享同一店铺缓存。没有删除未引用缓存或跨店铺共享机制。
- **微信视频未接入**：通用 `promoVideoUrl` 仍是既有本机 / 展示字段；当前官方 add/update payload 不发送 `head_videos`，不会把演示视频 URL 冒充微信官方视频。官方视频分块上传 / 本地保存官方临时 `video_url` 是后续工作。

### 16.6 官方同步流程与本地一致性

1. **新建（`POST /api/products`）**：本地 `Product` 先以 DRAFT 保存，`ProductService.create` 在同一 `@Transactional` 中调用 `syncOnSave` → 每个启用且有凭据的 WECHAT 店：无官方 ID 时走官方商品 `add`（`listing=0` 草稿）→ 从返回 `data.product_id`（兼容顶层）取官方商品 ID → 调 `product/get`（`data_type=2` 草稿）取官方 `skus[].out_sku_id → sku_id` 映射 → upsert 本地 `product_listing`（OFF_SALE、官方 ID、`sku_map`、lastSyncedAt、lastSyncAction=ADD、清空 lastSyncError）→ 本地事务提交。任一步失败抛 `PlatformApiException`，`ProductService` 转为 HTTP 502 / `BusinessException`，**本地事务回滚，不返回一个本地已建但官方没建的假成功**。若 add 成功但随后 get 映射失败，会尽最大努力删除远端已产生的商品，再抛错误并回滚本地。
2. **编辑（`PUT /api/products/{id}`）**：本地先按通用与微信字段校验并保存；对已有真实官方 ID 的 listing 调官方 `update`（payload 带 `product_id`）；对没有真实 ID 的启用凭据店铺调 `add` 草稿；之后重新读取草稿 SKU 映射并覆盖保存。若 listing 原本 ON_SALE（即已向微信提交过审核），更新会带 `listing=1` **重新提交审核**，让审核通过后的线上版本收敛到仓库编辑内容（lastSyncAction=UPDATE_LISTING）；否则保持草稿（UPDATE）。如果微信返回审核中错误码 10020047 / 10020049，服务端调用 `/channels/ec/product/audit/cancel` 撤回当前审核，再重试一次 update；撤回本身失败则中断并回滚本地。不存在未覆盖的线上版本补偿，同一时刻本地保存只有一次同步尝试。
3. **发布任务（`PUBLISH`）**：原有 `TaskService` 选可见 ACTIVE 店铺并创建 PENDING 任务，`PublishTaskProcessor` 在事务外调用 `WechatPlatformAdapter.publish`；真实 WECHAT 分支委托 `publishTask`（重新读取商品并校验 → push 带 `listing=1` → `add` 或 `update` 草稿 + 提交审核 → 回填官方 product_id / SKU map / listing ON_SALE、lastSyncAction ADD_LISTING 或 UPDATE_LISTING）→ 返回结果消息「已写入微信小店草稿并提交上架审核（listing=1），审核结果以微信小店后台为准。」→ Processor 更新 publish_task 成功和 listing。**本地 ON_SALE 只代表已提交官方审核 / 上架流程，不代表微信审核通过、线上已生效**；没有自动审核轮询。因聚合懒加载，`publishTask` 的 `@Transactional` 是有意保留（此前移除后首次自动测试失败：`failed to lazily initialize a collection of role: ...Product.skus ... no Session`，重新加回后 5 个集成测试通过）；它意味着外部 HTTP 运行时持有数据库事务，长耗时 / 高并发为已知限制。
4. **下架任务（`DELIST`）**：`TaskService` 要求 listing 当前 ON_SALE 且 `platformProductId` 非空；真实 WECHAT 由 `delistTask` 调官方 `/channels/ec/product/delisting`，遇到审核中错误码 10020047 / 10020049 先撤回审核再重试；若微信返回商品当前未上架 errcode 10020065，则按幂等视为成功；成功时 listing OFF_SALE、lastSyncAction=DELISTING，清理 lastSyncError；异常写 **当前事务可见** 的 lastSyncError 并抛出（delistTask 本身不包整体 `@Transactional`，不改状态为 OFF_SALE）；Processor 再根据既有失败重试策略更新 task 为 PENDING / FAILED。本地仍以 listing 状态为准，不查询线上实时状态。
5. **删除（`DELETE /api/products/{id}`）**：`ProductService.delete` 先做数据范围 / 可管理权限校验（下发只读仍禁止编辑删除）。若存在任何发布任务，历史上旧 MOCK 商品仍抛 409「该商品已有发布任务，不能删除；可改为归档」；若存在真实 WECHAT listing（非 MOCK 且 WECHAT 店），则允许删除，但 PENDING / RUNNING 任务存在时抛 409「该商品有进行中的发布/下架任务，请等待任务结束后再删除」；无发布任务时照常进入远端同步。`syncOnDelete` 先**预检所有**真实官方 WECHAT listing 对应店铺凭据是否仍存在（任一不可用则一个远端都不删），再逐个调官方 `/channels/ec/product/delete`（body `{product_id}`）；官方 10020047 / 10020049 表示审核中，先 cancel audit 再重试 delete；官方 10020052 商品不存在视作幂等成功，避免人工在商家后台已删除后本地永远卡死。任一远端删除失败会抛出并回滚本地；全部成功后才清理本地依赖：若有任务删除该商品的 task（repository `deleteByProductId` + flush，publish_task / product_listing 无 ON DELETE CASCADE）、若有 listing 删除 listing，再删除商品及其 SKU。**跨多店部分成功没有补偿**：第二个店失败时第一个店已删但本地会回滚保留，属于已知风险；测试用独立库的单个配置店，未验证多店补偿。
6. **响应与错误**：`ensureSuccess` 把微信 `errcode/errmsg` 拼为「微信小店…失败（errcode N）：…」；保存 / 删除由 `ProductService` 转为 HTTP 502，任务由既有 Worker 记录失败、attempts 并按退避重试，任务列表显示 resultMessage。前端沿用 Element Plus 错误提示，不另造静默成功。

### 16.7 后端代码地图（`com.productwarehouse`）

| 位置 | 职责 |
| --- | --- |
| `product.entity.Product` / `ProductRequest` / `ProductDetailResponse`；`product.service.ProductService` | `wechatInfo` JSON 持久化、兼容构造器、字段清洗与回显；`applyChanges` 保留旧值策略；`create/update` 保存后同步；`delete` 真实 listing 规则、预检远端删除与本地依赖清理 |
| `platform.wechat.WeChatAccessTokenProvider` | 解密 / 缓存 / 到期刷新 stable_token，强制刷新并回写密文 |
| `platform.wechat.WeChatProductApiClient` | 固定 Content-Length 的 JSON POST 与 multipart 图片上传，HTTP / errcode 转为 `ApiResponse` / `PlatformApiException` |
| `platform.wechat.WeChatProductSyncService`（821 行） | `hasCredential`、`hasRealListing`、`syncOnSave`、`syncOnDelete`、`publishTask`（事务）、`delistTask`；`push` 构造官方 payload、图片转存 / 缓存、SKU 映射；`fetchSkuMap`、`deleteRemote`、`cancelAudit`、`withToken`；`configuredShops` 筛选 ACTIVE + 凭据微信店；同店铺多 SKU 映射 `out_sku_id → sku_id` |
| `platform.adapter.WechatPlatformAdapter`；`platform.spi.*`；`publish.PublishTaskProcessor` | 真实分支与 MOCK 分流；SPI 记录扩展并保留旧重载；Processor 传递 `wechatInfo` / 已知 listing 信息并调用适配器 |
| `publish.entity.ProductListing` / `ProductListingRepository`；`PublishTaskRepository`；`WeChatProductCredential` 等 | listing 的 `sku_map` / `last_synced_at` / `last_sync_action` / `last_sync_error` 字段、按 product 查询 / 删除；凭据解密与 token 持久化沿用既有结构 |
| `resources/db/migration/{postgresql,mysql}/V7__wechat_product_sync.sql` | `wechat_info` 与 listing 同步列（两种方言）；只在测试库 / 隔离验收库自动迁移实测 PostgreSQL，MySQL 未实机 |

### 16.8 前端与交互

- `ProductsView.vue` 的 `ProductForm` 仍保存通用字段，新增 `wechatInfo: WechatProductForm`；`SkuFormRow` 增加 `wechatBarcode`、`wechatImageUrl`，从 `ProductDetail.wechatInfo.skuBarcodes[sku.skuCode]` / `skuImages[sku.skuCode]` 回填，提交时重组 `skuBarcodes` / `skuImages` 映射，不在通用 SKU 接口新增列。`wechatInfo` 的 `attributes` 映射为可增删的键值行，`categoryIds` 三个输入固定三元组，限购数量 / 重量等数值与开关转换为对应 `number`；提交 payload 的 `wechatInfo` 只包含用户字段，不发送缓存或内部键。
- `WechatProductFields.vue` 提供：微信标题 / 短标题 / 品牌 ID / 三级类目 ID、主图多行 URL + 上传 + 预览 / 带入通用主图库、详情图 URL + 上传 + 沿用主图、详情文案、属性行；发货方式与账号类型多选、运费模板、重量、七天无理由、运费险、换货 / 损坏包退 / 假一赔三 / 上门安装开关、售后说明、限购周期 / 数量、售后地址 ID、首页隐藏。上传先校验本地图片类型 / 大小并调用媒体上传接口；组件不执行官方 API 调用，全部保存时由后端同步。
- 文案区分：侧栏底部统一显示「多平台适配 · 微信小店官方同步」；工作台平台状态与商品表单提示说明「已保存稳定版凭据且处于启用状态的微信小店使用官方商品 API，未配置凭据时及抖音 / 快手为 MOCK」。这些是总体能力提示，不是逐店同步成功保证。已有表单字段对抖音 / 快手通用规格卡片 / 抖店快手回显逻辑不改；微信专有区块是独立组件，保存时后端因平台分流，不会调用抖音 / 快手真实 API。
- 前端构建（vue-tsc + vite）通过，仅 element-plus 体积提示；新增微信字段和组件均参与生产构建。不需要新增后端 HTTP 路径，`frontend/src/data/apiList.ts` 与 `docs/API_LIST.md` 仍为 50 端点，但商品请求 / 响应 DTO 增加 `wechatInfo`。

### 16.9 配置与示例

- 新增 `APP_WECHAT_API_BASE_URL`（默认 `https://api.weixin.qq.com`）；沿用 `APP_WECHAT_STABLE_TOKEN_URL`、`APP_WECHAT_TIMEOUT_SECONDS`、`APP_WECHAT_CREDENTIAL_KEY`。集成测试通过 Spring 动态属性及测试代码把两个 URL 指向自身启动的随机端口回环桩；隔离验收栈也把 URL 指向测试回环桩。公开默认值不包含真实密钥。
- 使用顺序：① 在店铺管理中为 WECHAT 店铺保存并经 stable_token 检测的凭据；② 在商品新建 / 编辑表单填写微信专区 + SKU 条码 / 规格图并保存 → 启用且有凭据微信店自动写官方草稿；③ 在商品行「发布」选择 WECHAT 店 → Worker 调官方 `listing=1` 提交审核；④ 查看任务结果 / 微信后台审核状态；⑤ 编辑会更新草稿并（若已 ON_SALE）重提审核，删除会先远端删除。未配置凭据的 WECHAT、抖音、快手仍按 MOCK。
- 测试隔离：`WeChatProductSyncIntegrationTest` 使用 `management_system_test` 的测试库 schema + 内嵌 JDK HttpServer（`SYNC-QA` / `wechat-sync.local` 夹具，`@BeforeEach` 清理残留），不访问真实微信；浏览器 E2E 使用独立库 `pw_v09_ui` + Node 本地契约桩（19090）+ 后端 18080 + Vite 5174（5173/8080 默认环境未参与）。正式验证与日志见 `docs/VERIFICATION.md`。

### 16.10 验证与限制速览

| 项目 | 结果 / 边界 |
| --- | --- |
| 后端自动测试 | `mvn clean package`：42 tests / 12 类，0 failures / 0 errors / 0 skipped；其中 `WeChatProductSyncIntegrationTest` 5 个全部通过；日志 `logs/verification/backend-v09-package.log`；jar 0.9.0 69,072,809 字节，时间 2026-12-23 16:34:04 |
| 前端构建 / 评审 | `pnpm --dir frontend run build` 通过（6.86s，仅 chunk 体积提示）；截图目视正常；无真实外部图片 / 类目等验证 |
| 浏览器端到端 | Edge headless CDP（1440×900）对隔离栈，自写 Node 契约桩：**创建 → 编辑 → 确认删除**全流程，最终日志标记 `CI_E2E_PASS`，browser errors 0；发布 / 下架仅由后端集成测试对 JDK HTTP 契约桩覆盖，未在浏览器 E2E 点击；使用测试凭据与本地桩，**不是微信真实店铺验收**；日志 `logs/verification/ui-v09-wechat.log` |
| 真实凭据 / 网络 | **未验证**：无真实 AppID/AppSecret 商品 API 调用，未验证官方真实图片上传限制、微信审核结果、线上 / 草稿差异、真实限流 / 超时 / 重试、真实账号权限 / 类目资质；可参考 v0.8 的 stable_token 真实诊断只到业务错误 40013，不代表 token 成功或商品发布成功 |
| 已知实现边界 | 多店保存 / 删除部分成功无补偿；`publishTask` 外部调用在事务内，长耗时占连接；不接审核事件 / 轮询；仅本机媒体转存（无公开 URL 直拉 / 视频 / SVG / GIF）；字段校验以本地与微信返回组合、无全部官方规则前置校验；未接入删除审核中已通过取消重试的真实黑盒验证（仅桩断言）；未重构通用 / 微信字段为统一表单引擎，仅微信专区一致化；抖音 / 快手内容与接口仍为原状态 |
| 迁移 / 容器 | PostgreSQL V1–V7 自动迁移实测（测试库 / 隔离库）；MySQL V7 未实机；8088 仍为 v0.4.0 旧镜像未重建，v0.9.0 仅宿主 / 隔离构建验证 |

## 17. 微信实时规则、账号资料、Goods 下载与视频上传（v0.10.0）

### 17.1 目标、边界与沿用关系

- **需求**：类目要求直接拉取，商品参数 / 销售属性的必填、选填、条件必填及可选项跟类目规则走；主图、详情图、视频宣传信息从公开商品详情页下载到项目根 `Goods/`，每个商品链接单独目录；更多设置按官方可选值，物流模板、售后地址与售后内容从账号已有资料同步并在商品保存。
- **沿用**：`product.wechat_info`（V7 JSON）与 v0.9 图片上传、同步幂等 / 失败回滚 / 发布撤回流程保持；**v0.10 没有新表或 Flyway V8**，新增动态内容放同一 JSON。PostgreSQL V1–V7 在隔离库实测，MySQL 未实机。
- **诚实边界**：官方接口路径、字段与限制以 2026-12-23 拉取的官方文档为据；成功 / 错误场景由本地契约桩模拟。**没有真实微信商家 AppID / AppSecret、真实商品、真实图片 / 视频上传或审核黑盒验收。** 公开分享页实测可以只暴露一张海报；本版不绕过登录、不执行页面 JS、不读取卖家私有接口，不保证每个链接可下载全部详情图 / 视频。新版目录 / 模板是否存在也会受账号授权、官方灰度与限流影响。

### 17.2 账号实时资料与规则服务

- **接口入口 `WeChatCatalogController`**，全部 `@PreAuthorize("hasAuthority('product:write')")`：
  - `GET /api/wechat/shops`：`DataScopeService` 过滤后仅返回本用户可见的 WECHAT 店，附 `configured`（是否保存凭据）、`active`、`platformShopId` 等；前端只自动选择已启用且配置凭据的店。
  - `GET /api/wechat/shops/{shopId}/catalog`：校验当前用户对店铺可见、平台 WECHAT 且已保存凭据，读 `WeChatAccountCatalogService.catalog`。
  - `POST /api/wechat/shops/{shopId}/category-rule`：请求 `CategoryRuleRequest(categoryId, brandId?)`；校验数字类目（非法在访问上游前返回 400）及可选数字品牌；调官方发布规则，返回标准化规则。
- **服务 `WeChatAccountCatalogService`**：复用 `WeChatAccessTokenProvider`（在服务端解密凭据 / 刷新 token）、`WeChatProductApiClient.postJson` 与 `withToken`（对 40001 / 40014 / 42001 刷新后重试一次）；传输或业务失败转 `BusinessException(502, "读取微信小店账号资料失败（action）：…")`，异常文案不输出 AppSecret / access_token；token 不返回前端。

| 资料 | 官方接口（均 `POST`，token 在 query） | 本版策略 |
| --- | --- | --- |
| 类目树 | `/shop/ec/category/all` | 请求无业务 body；优先 `cats_v2`，为空回退 `cats` 并 warning。组内 `cat_and_qua[].cat` 读 id / 名称 / 父 id / 层级 / 叶子，按 id 去重，同组沿父链组成 `服饰 / 男装 / 卫衣` 路径；输出扁平 `CategoryOption(id,name,parentId,level,path,leaf)` 供前端组树 |
| 运费模板 | `/channels/ec/merchant/getfreighttemplatelist` + `/channels/ec/merchant/getfreighttemplatedetail` | list `{offset:0,limit:100}` 只给 ID 数组，逐个 detail `{template_id: "…"}` 读取 `freight_template.name` 等为 `Option(id,name,detail?)`；最多 100 个，单项失败记 warning，不阻断其他资料 |
| 账号地址 | `/channels/ec/merchant/address/list` + `/channels/ec/merchant/address/get` | list 只给 ID，逐个 detail `{address_id:"…"}`；展示地址名 / 联系人 / 电话 / 省市区等组合为选项文本；地址簿没有“售后地址”专属标志，本版作为**售后 / 退货地址**供选择；最多 100 个 |
| 账号售后内容 | `/channels/ec/product/list/get` + `/channels/ec/product/get` | 官方没有独立售后话术模板只读端点；从最近最多 2 页 × 30 个账号商品（`page_size:30`，按 `next_key`）读取非空 `product.aftersale_desc` 去重；为空不编造；可能截断时 warning。用户可选择并可继续编辑为当前商品的售后说明 |

- **规则标准化**：`/shop/ec/category/getcategoryproductrule` body `{cat_id:<数值>,release_mode:0,brand_id?:<数值>}`；响应 `info.name` 作为当前类目名，分别读取 `product_attr_list`、`sale_attr_list`、`extra_service_list`。`type_v2` 归一化为 `select_one→single_select`、`select_many→multi_select`、`integer / integer_unit→integer`、`decimal4 / decimal4_unit→decimal`、其余 `text`，同时保留 `rawType`；`value` 按分号 / 中文分号 / 换行拆可选项，`integer_unit` / `decimal4_unit` 的 value 是该类属性的可选单位。`append_allowed` 仅对单选 / 多选开放自定义值；`hint` 透传。
- **必填规则**：`required_rule.rule_type`：1 必填、2 选填、3 条件必填。`or_combinators[].and_combinators[].text_conditions[]` 转 `Condition(field,operator,keywords)`：`check_field` 1 商品参数 key / 2 商品参数 value / 3 商品标题；`oper_type` 1 contains / 2 not_contains / 3 regex。条件必填按 **OR（每个 AND 组全部成立）** 即时求值；条件为空等不能安全解释时给 warning 并按选填显示，不静默声称必填。后端解析失败 / 新类型未知至少降级并可说明，但不代表具备所有官方催审校验。
- **额外服务**：`extra_service_list[{extra_service_name,extra_service_type,extra_service_value}]` 归一为 `ExtraServiceRule(name,type,options)`；官方 type 只支持 `select_one`、`integer`。`new_attr_list` 非空为灰度属性 ID 模式，本版仅 warning，仍写旧 `attrs`（`attr_key / attr_value`）；复杂标题规则、资质 / 品牌授权清单、部分高阶联动未完整建模。真实店铺在灰度类目可能需要后续适配。
- **读取是实时组合，不是云端 / 本地模板库镜像**：结果不入库，账下已有模板 / 地址 / 售后文本直接读官方账号；商品保存时把当前选择存进 `wechatInfo`（ID / 说明等），不是存一份可跨商品复用且会随官方自动变化的模板。过旧 ID 官方校验拒绝由同步返回，本版没有后台定时刷新。

### 17.3 动态表单、数据模型与保存语义

- **前端 API 与类型**：`frontend/src/api/wechat.ts` 暴露 `shops / catalog / categoryRule`；`http.ts` 的 `getData(url, params?, timeout?)` 允许资料请求使用更长超时（店铺 30s、catalog 90s）；`types.ts` 增加账号 / 目录 / 规则类型与商品字段。组件 `components/WechatProductFields.vue` 负责取数、规则解释与动态校验，提供 `validateRules(): string | null`。`ProductsView.vue` 的 `submitForm` 在构造 `wechatInfo` 前调用，通过后才进入通用 / 微信资料保存。
- **账号**：`wechatInfo.sourceShopId?: number`。组件在新建时默认选首个 active+configured 店并读取 catalog；修改账号清空旧账号私有值（类目 / 参数 / 运费 / 售后）。编辑已保存 `sourceShopId` 的商品时账号下拉锁定，用原店重读；若该店凭据不可用，提示恢复凭据，不能改绑；编辑旧版没有 `sourceShopId` 的商品不自动绑定，保留原多店 fan-out，用户显式选择后才绑定。`ProductDetailResponse` 没新增 listing 字段。
- **类目与参数**：`categoryIds` 为任意层级 ID 数组（最多 10，均数字），前端 `el-cascader` 只选叶子并保存从根到末级的完整路径；后端同步只发 `cats_v2`，顺序严格；旧 `cats` 不再随请求发送。`wechatInfo.attributes: Record<string,string>` 为商品参数；`saleAttributes` 为商品级销售属性默认值；`extraServices` 为动态额外服务键值。SKU 的 `sku.attributes` 同名覆盖 `saleAttributes` 默认值后发 `sku_attrs`；商品 `attrs` 来自 `attributes`。
- **控件与值口径**：单选 `el-select`（仅 `appendAllowed` 时 allow-create），多选以分号 `;` 存为字符串；整数 / decimal（最多 4 位小数）按归一化 type 校验；`integer_unit / decimal4_unit` 拆数值与单位，展示数字输入 + 官方单位下拉，保存为 `数值 单位`（单个 ASCII 空格），数值和单位都必须合法；文本透传。必填 / 选填 / 条件必填有标签，条件未命中不标条件必填，命中后即时变为必填。自定义行允许补充非规则参数（不重名不成对拒绝），但不会绕过规则必填。
- **固定与动态更多设置**：保留 v0.9 的 `sevenDayReturn / freightInsurance` 等基础字段与六个官方 `extra_service` 键（`seven_day_return / freight_insurance / damage_guarantee / fake_one_pay_three / exchange_support / onsite_installation`）；七天无理由下拉按规则选项过滤。规则返回的其他额外服务展示为动态控件（单选 / 整数），非空时写入 `extraServices[name]` 并由同步合并进官方 `extra_service`；键必须 `[a-z][a-z0-9_]{0,63}`，数值文本发数字。前端不把六个固定键写入 `extraServices`。旧数据没有新字段时，仍以 v0.9 的属性 / 固定默认值兼容。
- **物流与售后**：`deliverMethod=0`（快递）时运费模板 `freightTemplateId` 取当前店选项，用户也可 clearable 手动填 / 自定义旧值；重量仍必填且由同步转官方口径。售后地址 `afterSaleAddressId` 从当前店地址选项选；账号售后内容选项只是写入 `afterSalesDesc` 的快捷值，最终仍可编辑（≤500 字）并随商品保存；没有把某个选项自动认作平台默认地址。发货方式 1 / 3 不要求快递模板，与官方语义一致。
- **账号绑定与一致性保护**：`syncOnSave(product)` 读取 `sourceShopId`，有值时只选择该启用凭据店，不再错误地拿该店模板 / 地址 ID fan-out 到其他店。保存前 `assertNoRemoteProductInAnotherShop`：遍历 `product_listing`，若该商品存在其他 WECHAT 店且真实（非 MOCK）远端 ID 的 listing，抛业务冲突「该商品已同步到微信小店『…』，不能直接更换应用账号；本次修改已取消。要使用其他账号，请新建商品；原远端商品仍可在该店铺管理。」，本地事务回滚、远端不动。旧数据没有 `sourceShopId` 仍沿用全部 configured ACTIVE WECHAT 店 fan-out；跨店部分成功仍无补偿事务，本轮不扩大为平台级分布式事务。

### 17.4 官方公开页面提取与 Goods 素材落盘

- **解析增强 `OfficialProductParser`**：微信 `store.weixin.qq.com` 先取消登录 / 验证 / 错误页（`window.data.error.title` / `resp.code`，业务失败 422）；从公开 `window.data.productInfo` 与整体数据的明确图 / 视频字段递归收集媒体，读取主图 poster、标题、copyWxappUrl 中店铺名与商品标识；HTML `<img>`（含 `data-src / data-original`）与 `<video src / poster>` 仅信任内置微信媒体 CDN 白名单（如 mmecimage.cn、wxqcloud.qq.com.cn、mmbiz.qpic.cn、res.wx.qq.com、gtimg.com…）；排除 avatar / logo / icon / qrcode / emoji / badge 等品牌图标，不把任意 URL 当商品素材。通用路径从 Open Graph / JSON-LD 收集图片与直接文件视频。输出沿用 `HotLinkProduct`，新增 `videoUrls`、`goodsFolder`、`assets`、`downloadWarnings`；`HotLinkAsset(kind,role,fileName,relativePath,url,sourceUrl,sizeBytes)`，`kind=IMAGE|VIDEO`，`role=MAIN|DETAIL|VIDEO`。
- **下载 `GoodsMediaService`**：`HotProductLinkService` 对页面解析成功后调用该服务落盘；`download(HotLinkProduct)` 按主图 → 去重详情图（总图片上限于解析 / 下载上限，保存最多前 50 张）→ 去重视频（最多 5 个）组成待下载项。**文件夹名由清理非法字符后的标题前 28 个 code point + `_` + SHA-256(sourceUrl) 前 10 hex 组成**，位于 `app.goods.storage-dir`（默认相对后端 cwd `../Goods`，即默认项目根 `Goods/`，可由 `APP_GOODS_STORAGE_DIR` 覆盖）；同一链接复用同一目录，不同链接独立。文件名自主生成 `main-01.<ext>`、`detail-01.<ext>`、`video-01.<ext>`；重新解析同一链接只清同目录旧生成模式文件，不动其他目录，不保留原始不可信文件名；目录不存在时创建，失败 / 无素材只 warning 并保留路径 / 清单说明，不谎称下载成功。
- **安全与内容校验**：仅 HTTP(S)，拒绝 userinfo / `@` authority；仅端口 80 / 443（`app.goods.allow-private-hosts=true` 是仅供本机夹具的测试逃逸，生产默认 false）；解析所有 DNS 地址拒绝回环、内网、链路本地、CGNAT、多播 / 保留等；JDK `HttpClient` 不自动重定向，手工最多 `maxRedirects` 跳且每跳重新校验。只 GET、无 Cookie / 商家凭据；2xx 且 Content-Type 非 HTML / JSON；声明或实际大小超限拒绝（默认图片 30MB、视频 300MB）；先读 16 字节验证真实魔数（PNG / JPEG / GIF / WEBP / BMP / MP4 / MOV / WEBM），必须与期望图片 / 视频一致；未知 MIME 只用作提示，不信扩展名。下载到临时 `.part`、流式限长后原子替换，失败清临时文件；前端拿到的是本机相对 URL，不再依赖源站图片防盗链 / CORS。
- **公开读取**：`GoodsResourceConfig` 将 `GET /api/goods/files/**` 映射到 Goods 根，静态资源 7 天缓存，`SecurityConfig` GET permitAll（与既有媒体文件同一公开只读思路，不暴露列表 / 写权限）。`GoodsMediaService.resolveLocalFile(url)` 只允许 `/api/goods/files/<folder>/<file>` 两段、URL 解码但不接受编码后的 `..` / 斜杠 / 查询 / fragment，规范化后必须留在根内且为普通文件；供视频 / 图片同步读取，拒绝任意本机路径。
- **前端结果 / 带入**：`HotCollectDialog.vue` 展示本地主图缩略图、图片 / 视频数量、绿色“商品素材已保存”卡片 `Goods/<goodsFolder>/`、已下载角色数量和 `downloadWarnings`。`ProductsView.applyOfficialLink(candidate)` 优先取本机 `assets` 主图 / 详情图填通用主图和图库、取本机视频填 `promoVideoUrl`、去重置入 `wechatInfo.headImagesText`（前 9）与 `descriptionImagesText`（前 50）。新建时应用仍重建商品草稿；**编辑时打开采集按钮，只更新当前宣传素材 / 对应宣传字段，保留已有标题、SKU、规格、类目、动态参数与账号绑定**。GIF 可以落盘；微信同步阶段对 GIF 只取首帧转 PNG（不改 Goods 原件），前端正文亦提示官方主图仍需用户按 3–9 张补足。

### 17.5 官方视频上传、缓存、前端与 GIF

- **客户端**：`WeChatProductApiClient` 新增 `uploadVideoPart(accessToken, uploadKey, partNumber, byte[])`：`POST /shop/ec/basics/video/uploadpart?video_upload_key=…&partnum=N`，`multipart/form-data`、字段名 `media`、`application/octet-stream`；新增 `get(accessToken,path,query)`：供 `GET /shop/ec/basics/video/getplayinfo` 使用。统一固定长度 HTTP/1.1、超时、token 过期刷新重试，响应非 JSON / 不合法明确异常；既有 `postJson / uploadImage` 行为保留。
- **同步流程 `WeChatProductSyncService.push`**：商品级 `product.promoVideoUrl` 是微信头图视频的源；仅接受本机媒体 `/api/media/files/<name>` 或 Goods `/api/goods/files/<folder>/<file>` 的 `.mp4`，外部 URL 明确拒绝。`uploadVideoOrReuse`：
  1. 验证文件存在、扩展名 MP4、0 < 大小 ≤ 500MB；先查当前店 `wechatInfo._uploadedVideosByShop[source]` 的稳定 `video_upload_key`，命中则直接重新取播放地址（避免重复上传）；旧 key 在缓存校验失效时允许删除重传。
  2. 新视频调 `POST /shop/ec/basics/video/initupload`：`{scene_type:162,file_type:"mp4",file_size:<实际字节>}`（商品视频场景 162）取 `data.video_upload_key`。
  3. 逐块读取 **1MiB 文件数据**（官方要求每请求分块内容 1–2MB、除末块外不得小于 1M，最多 10000 块；v0.10.1 起固定 1MiB，因实测 2MiB 文件数据加 multipart 头/边界会超过微信请求大小上限并返回 `45002 content size out of limit`），按 1-based partnum 逐块上传，校验响应 `data.part_sha` 并按偏移升序保存 `{partnum,part_sha}`；实读总量必须等于初始化 file_size，否则报文件变化。回归桩同时拒绝总请求体超过 2MiB 的 `uploadpart`，防止再次把裸分块上限当成整个 HTTP 请求上限。
  4. 调 `POST /shop/ec/basics/video/finishupload`：`{video_upload_key,finish_parts:[{partnum,part_sha}…]}`；成功后把稳定 uploadKey 缓存到当前店内部 map（`_uploadedVideosByShop` 是下划线开头的内部字段），**不缓存临时播放 URL**。
  5. `waitForVideoUrl` 以 `GET /shop/ec/basics/video/getplayinfo?video_upload_key=…` 最多轮询 20 次、每 1.5s，遇 `10020347`（仍在转码）继续；取 `data.url` 临时地址仅用于本次 add / update payload，耗尽明确提示“已上传但仍在转码，请稍后再次保存重试”。流式读取 / 上传中断保留中断状态并报读取失败。
- **payload 提交**：有临时 URL 时设置 `head_videos = [{"video_url":"<临时地址>"}]`（本版按数组提交，官方文档字段类型存在 object / 数组表述差异，真实线上未验证）；更新且用户清空宣传视频时发送 `head_videos: [{"video_url":""}]` 以删除原视频（不传字段会保留）；新增无视频不发。上传成功后 `product.setWechatInfo` 写内部缓存并随同一保存持久化；公开接口的 DTO / 商品回读不把内部缓存当业务字段返回。旧原有商品代码若清空视频会移除缓存 map。
- **前端**：`WechatProductFields.vue` 接收 `promoVideoUrl`，在主图 / 详情图下显示“商品头图视频（沿用上方「宣传视频」，可选）”的 `<video controls>` 预览、本机 / Goods MP4 口径与 500MB / 180 秒提示；`ProductsView` 采集的 Goods 视频自动填同一 `form.promoVideoUrl`，普通手工上传视频仍按既有 `mediaApi.upload`。视频路径不新建独立文件字段，避免两个来源分叉；抖音 / 快手行为不变。
- **GIF 转首帧**：`uploadOrReuse` 发现本机源为 `.gif` 时，用 `ImageIO.read` 读首帧 `BufferedImage`（失败抛 `无法读取 GIF 素材：…`），`ImageIO.write(frame,"png",…)`（失败抛 `无法将 GIF 转换为 PNG：…`），替换待上传字节与 `.png` 文件名 / 尺寸，再走官方图片上传（官方图片支持 BMP / JPG / PNG / WEBP，不含 GIF）；只存在内存，Goods 动画原件不修改、无动画保留。原有普通图片仍按魔数 / 扩展名 / 大小基线，失败使本地保存回滚。

### 17.6 配置、权限、代码地图

- **配置 `AppProperties.Goods` / `app.goods.*`**：`storageDir="../Goods"`（`APP_GOODS_STORAGE_DIR`）、`timeoutSeconds=45`（`APP_GOODS_TIMEOUT_SECONDS`）、`maxRedirects=3`、`maxImageBytes=31457280`（`APP_GOODS_MAX_IMAGE_BYTES`）、`maxVideoBytes=314572800`（`APP_GOODS_MAX_VIDEO_BYTES`）、`allowPrivateHosts=false`（仅测试夹具，生产必须关闭）。`application.yml` 给安全默认，`application-test.yml` / `@DynamicPropertySource` 用隔离根和本地桩；测试不得向真实根 Goods 或默认库写数据。Docker / 手工运行须给 Goods 持久化挂载与后端可写路径，否则重建丢失或超默认请求范围读取不到；本版未验证容器卷。
- **权限**：`/api/wechat/**` 需 `product:write` 并做可见店铺数据范围 + 凭据校验；`/api/goods/files/**` 仅公开 GET 静态只读（不列目录、不写），`/api/hot-products/resolve-link` 仍 `product:write`；下载素材与写入 `Goods/` 只由服务端，不信任客户端路径或文件名。安全响应 / 日志不输出 token、AppSecret 或完整联系人电话到非必要位置；地址选项展示是业务所需最小资料。新增接口不含真实凭据输入端点，仍沿用 `shop:write` 管理凭据 / `WeChatCredentialService`。
- **后端代码地图**：`platform/wechat/WeChatAccountCatalogService.java`、`api/WeChatCatalogController.java`、`dto/WeChatCatalogDtos.java`、`WeChatProductApiClient.java`（JSON / multipart / GET）、`WeChatProductSyncService.java`（sourceShopId、额外服务 / 销售属性、视频分片、GIF、换绑保护）、`shop/repository/ShopRepository.findByPlatform`；`media/dto/{HotLinkAsset,HotLinkProduct}.java`、`media/service/{HotProductLinkService,OfficialProductParser,GoodsMediaService}.java`、`media/config/GoodsResourceConfig.java`、`config/{AppProperties,SecurityConfig}.java`、`application.yml / application-test.yml`。前端 `api/{types,http,wechat}.ts`、`components/{WechatProductFields,HotCollectDialog}.vue`、`views/ProductsView.vue`、`data/apiList.ts`；文档 `docs/{API_LIST,ARCHITECTURE,HOT_RANKING,VERIFICATION}.md`。

### 17.7 验证与限制

- **最终结果**：v0.10.0 最终后端 `mvn -B package` **50 tests / 14 类 / 0 失败 / 0 错误 / 0 跳过**（45.469s，18:46:13 产出 jar），日志 `logs/verification/backend-v010-final-test.log`；相对 42 新增 8 tests（Goods 3、Catalog 1、Parser +1、WeChatSync +3：视频 / 账号换绑保护 / GIF）。认证助手 2 tests 本轮未重跑。最终前端 `pnpm run build`（vue-tsc + Vite）成功 1749 modules / 6.74s，版本标签重编；隔离 Edge 20 / 20 检查、browserErrors=0，脚本与 JSON 在 `logs/verification/e2e-v010/`。上述隔离 E2E 使用版本号更新前同源码构建，不冒充最终包 E2E。最终 v0.10.0 jar 由根 `.\一键启动.exe -NoBrowser -NoPause` 13 秒启动成功、再次启动 0 秒复用，`/actuator/health=UP`、`app.version=0.10.0`、前端 200、admin 登录与微信资料 / 商品查询 code 0，运行服务后端 PID 22964 / 前端 PID 19308；证据 `launcher-v010-smoke.log`、`runtime-v010-smoke.json`，详见 [VERIFICATION.md](./VERIFICATION.md) §4.4。
- **新增测试覆盖**：`WeChatAccountCatalogIntegrationTest` 1 个真实 Spring 上下文 + 本地契约桩：配置信用的店铺、类目树、运费 / 地址详情、售后文本去重、规则类型 / 选项 / 单位 / 条件必填映射及非法 cat_id 400；`GoodsMediaIntegrationTest` 3 个：独立目录 / 原字节 served / 重定向 / 跳过 / 清理、全失败 actionable warning、生产拒私网 / 端口 / 路径穿越；`OfficialProductParserTest` +1：window.data 图 / 视频 / 封面 / 排除图标；`WeChatProductSyncIntegrationTest` +3：MP4 分片 / 复用 / 清空，真实 listing 换绑拒绝，GIF 转 PNG；其余旧测试保持通过（v0.9 的 5 个同步测试含回滚 / 生命周期仍通过）。
- **本轮实现修正**：带单位类型按 rawType 识别并校验数值 + 官方单位（归一化 type 也不漏整数 / 小数）；编辑态不自动重选账号且锁已绑定账号，后端拒绝真 listing 跨店换绑；GIF 首帧；视频临时 URL 不持久化；`cats_v2` 任意层路径；Goods 只下载真实公开数据、返回 warning；原型 / 脚本错误已修正（包括 E2E 初始不误判条件未命中为必填，先填通用字段再验证规则）。最终 smoke 首跑暴露的版本元数据漂移已修复：`application.yml info.app.version` 及 `MainLayout / LoginView / SetupView` 可见版本统一 0.10.0，重跑最终后端测试 / 打包与前端构建后默认启动器 13 秒成功。
- **未验证 / 已知限制**：真实微信商家账号、真实线上类目 / 规则 / 模板 / 地址 / 上传 / 审核全部**未验证**；线上响应随官方版本变化。模板 / 地址各最多 100，售后文本最近约 60 个账号商品；账号模板实时读取不存独立库，所选值随商品保存。规则灰度 `new_attr_list`、复杂标题规则、资质与部分高阶条件 / 联动未实现；条件值按商品级属性与标题求值，SKU 覆盖仅按同名合并后提交。真实公开页可能只公开海报，不执行 JS / 不登录，因此 Goods 不保证有详情图 / 视频；下载上限、宿主磁盘容量与 CDN 白名单变更需运维监控；GIF 动图不保留、非 MP4 不自动转码；视频大文件、官方 180 秒 / 500MB 边界与真实转码延迟未黑盒。无跨店补偿、旧无 sourceShopId 数据仍 fan-out；MySQL / Docker 卷 / 新镜像 / 真机网络 / 抖音快手均未本轮验证。证据、截图与逐项边界见 [VERIFICATION.md](./VERIFICATION.md)。

---

## 18. 快手小店 / 拼多多关键词查找与批量带入（v0.11.0）

### 18.1 目标、范围与诚实边界

- **目标**：在「官方商城采集」弹窗中保留 v0.7–v0.10 的单链接公开页解析，并新增关键词查找模式：快手小店、拼多多两个来源。用户可按关键词取得候选列表，翻页、跨页勾选多件（最多 30），一次性采集所选素材，然后逐件进入新建商品表单核对保存。两个平台使用同一份搜索响应、会话、批量采集与前端交互逻辑，只在官方适配器、签名、分页和字段映射不同。
- **不扩展发布平台**：`PlatformType` 仍为 `DOUYIN / WECHAT / KUAISHOU`，没有新增 `PINDUODUO` 发布适配器或数据库枚举迁移，Flyway 仍为 V1–V7。`media/dto/HotSearchPlatform` 只供搜索使用。快手的搜索结果是选品素材；虽然通用表单 `sourcePlatform` 记为 `KUAISHOU`，真实快手商品发布仍是既有 MOCK，不等于已可发布到快手。拼多多结果带入时 `sourcePlatform=null`，并在表单明确提示仅用于选品，不能误记成可发布来源。
- **不自动落库、不猜字段**：搜索只读开放平台；`search/collect` 只把已选商品公开媒体下载到 `Goods/`（及必要的临时上传副本由原采集流程复用），不创建商品、不发布。带入的标题、描述、参考价、属性只是表单初始值；库存、SKU、规格、微信必填规则与分类等仍由人核对并走原 `submitForm` / 后端校验。不会用搜索列表没有的数据生成 SKU 或库存。
- **仅本地契约桩验收**：快手请求签名 / 分页字段与拼多多签名 / 返回映射依据公开 SDK 声明与公开文档整理；本项目未持有真实商家或多多客凭据，未向真实快手 / 拼多多网关联调。实际开放平台权限、应用类型（如推广位、备案、频道权限）、响应增删字段、频控与验证规则须由有权限的真实账号再确认；缺凭据明确提示，不抓取登录页、逆向接口或绕过验证码。

### 18.2 配置、凭据与网络边界

- **`AppProperties.HotSearch`（`app.hot-search.*`）**：`timeoutSeconds=15`、`maxResponseBytes=4MiB`、`sessionTtlSeconds=1800`、`maxSessions=50`、`maxItemsPerSession=200`、`maxSelectedItems=30`、`defaultPageSize=20`、`maxPageSize=50`。`Kuaishou`：`baseUrl=https://openapi.kwaixiaodian.com`、`appKey`、`signSecret`、`accessToken`、`signMethod=MD5`、`planType=1`。`Pinduoduo`：`baseUrl=https://gw-api.pinduoduo.com/api/router`、`clientId`、`clientSecret`、`accessToken`。`application.yml` 全部支持 `APP_HOT_SEARCH_*` 与 `APP_KUAISHOU_*` / `APP_PINDUODUO_*` 环境变量；`.env.example` 给空凭据占位和注释。接口指南见 [API_LIST.md](./API_LIST.md) §12.3.3、§12.7，配置业务说明见 [HOT_RANKING.md](./HOT_RANKING.md)。
- **凭据只在服务端**：前端只向本系统 `/api/hot-products/search` 与 `/search/collect` 发平台枚举、关键词、分页或会话 / 选中 ID；不接受客户端提供的开放平台 URL、token、secret、签名或待下载媒体 URL。两个端点与既有点击解析一样要求 `product:write` 并需登录。凭据缺失 / 配置非法在出网前拒绝；错误文案只给中文原因与截短的平台 message / code，不包含签名原文、secret、access_token、完整请求 URL；不记录请求 query 或响应正文到日志。不保存凭据到数据库，也不由系统代办 OAuth 授权或刷新开放平台 token。
- **网络**：客户端用 JDK `HttpClient`，连接与请求超时取上述设置，响应流硬限制 `maxResponseBytes + 1`（超限报错）。生产只应配置官方 HTTPS 网关；搜索适配器没有「允许私网」环境逃逸，测试通过 `@DynamicPropertySource` / Spring 属性把 base URL 指向本机 `127.0.0.1` 随机端口契约桩。公开链接解析的原有每跳域名 / 内网校验不因本功能放宽；新搜索调用的是固定官方接口，不抓任意 URL。创建会话 / collect 都在服务端控制内存，未知或过期会话不触发上游请求。

### 18.3 官方适配器与字段映射

- **DTO**：`HotSearchPlatform{KUAISHOU,PINDUODUO}`、`HotSearchRequest(keyword,platform,searchId,pageToken,pageSize)`、`HotSearchResponse(searchId,platform,keyword,items,nextPageToken,hasMore,total,warnings,fetchedAt)`；`HotSearchItem` 统一含 `platform / platformLabel / provider / dataSource / sourceUrl / externalId / title / listingTitle / shopName / brand / categoryName / description / price / originalPrice / commissionRate / commissionAmount / salesTip / mainImageUrl / detailImages / videoUrls / attributes / warnings / resolvedAt / goodsFolder / assets / downloadWarnings`。`HotSearchCollectRequest(searchId,platform,externalIds)`。ID、标题、店铺、分类、描述、销量均先做空白 / 控制字符清理和长度限制，价格等数值用 `BigDecimal`，未知值保持 null 而非伪造。`SearchJson` 集中处理清洗、元 / 分换算、千分比→百分比、金额估算、HTTP(S) URL 审核和错误摘要。
- **快手小店 `KuaishouProductSearchClient`**：经配置凭据调用官方 CPS 精选商品列表 `open.distribution.cps.kwaimoney.selection.item.list`，默认 GET `https://openapi.kwaixiaodian.com/open/distribution/cps/kwaimoney/selection/item/list`。公共 query：`appkey / access_token / signMethod / timestamp(毫秒) / version=1 / method / param / sign`；业务 `param` 是排序 key 的 JSON 字符串（`keyword / pageSize / planType`，翻页才含 `pageIndex`）。签名串 `access_token=…&appkey=…&method=…&param=…&signMethod=…&timestamp=…&version=1&signSecret=…`；`MD5` 输出小写 32 hex，`HMAC_SHA256` 以 signSecret 计算 HMAC-SHA256 输出 Base64，signMethod 也可配置。`signSecret` 不是 OAuth appSecret。响应 `result=1`（或仅 data 的兼容情况）成功，`data.itemList` 映射商品，`data.pageIndex` 是下一页游标而非页码；`result != 1` 时返回包含 error_msg/error_code 或 sub_msg/sub_code 的 502 提示。`goodsId` 存字符串；`goodsPrice` 和 `zkGoodsPrice` 以分计，折扣价优先为 `price`，原价只在更高时保留；`promotionRate` 千分比除以 10 为百分比；`promotionAmount` 分转元，缺失 / 0 且有价和费率时按 `price × commissionRate / 100` 估算。列表字段通常只有一张 `goodsImageUrl`；若响应带 gallery/detail / videos 数组则去重映射，不承诺列表接口一定提供图集 / 视频。**v0.11 历史行为**来源地址曾为带 `goodsId` 的详情形态；**v0.12 起 `sourceUrl` 改为商城主页 `https://www.kwaixiaodian.com/`，见 §19.2**。原始 `attributes` 记录 goodsId / mallId / categoryId / goodsType 等来源信息。`planType` 默认 1，未暴露所有可选筛选和排序。
- **拼多多 `PinduoduoProductSearchClient`**：多多进宝 `pdd.ddk.goods.search`。默认 POST `https://gw-api.pinduoduo.com/api/router`，`application/x-www-form-urlencoded; charset=UTF-8`。公共 / 请求参数包含 `type=pdd.ddk.goods.search / client_id / timestamp(Unix 秒) / data_type=JSON / keyword / page / page_size`、翻页 `list_id`，按配置可选附 `access_token`；不发送 client_secret。签名把所有参数（不含 sign）按 ASCII key 排序为 `client_secret + k1v1 + k2v2 + … + client_secret`，MD5 大写 32 hex。上游分页以数字 `page` + `list_id` 两个状态表达，本系统对前端封装为 Base64URL 无 padding 的不透明 `pageToken`；解码校验后生成下一页；`total_count` / 返回条数决定 hasMore。成功取 `goods_search_response.goods_list`，`list_id` 缺失时续用旧值；根 `error_response` 或非 object 响应为明确错误。`goods_id` 始终字符串保留完整 64 位（避免 JS 精度损失）；`goods_image_url` 优先，缩略图回退；`goods_gallery_urls`、`video_urls` 去重，`min_group_price` 或 `group_price` 分转元，`min_normal_price` 更高时作原价；`promotion_rate` 千分比→百分比，佣金按售价×费率估算；`mall_name / brand_name / category_name / goods_desc / sales_tip` 等存在才映射。**v0.11 历史行为**来源地址曾为 `https://mobile.yangkeduo.com/goods.html?goods_id=…`；**v0.12 起 `sourceUrl` 改为商城主页 `https://mobile.yangkeduo.com/`，见 §19.2**。拼多多搜索仅用于素材与表单预填，不进入商品来源枚举。
- **统一结果与警告**：`HotSearchPage(items,nextPageToken,hasMore,total)` 是适配器返回的页。标题空为「未命名商品」并 warning；未返回参考价时 price 为 null 并提示核对；`provider` / `dataSource` 明确显示「开放平台关键词搜索」。快手和拼多多两个适配器均不下载媒体——批量下载只在用户选定后由 `collect` 调 Goods 服务。

### 18.4 搜索会话、翻页与采集安全

- **服务**：`media/service/ProductKeywordSearchService`（`@Service`）组合两个适配器、`AppProperties` 与 `GoodsMediaService`。搜索不落数据库，用进程内 `ConcurrentHashMap<String,SearchSession>`；会话字段含 UUID `searchId`、平台、关键词、创建 / 最近访问时间、插入有序的 `LinkedHashMap<String,HotSearchItem>`、下一页 token、hasMore / total。每次成功新建或访问 / 采集更新最近访问；清理过期（TTL 至少 60 秒，默认 1800 秒），新建时若会话数达到 `maxSessions` 则按最近访问淘汰最旧。超出上限明确拒绝或提示，不无限占内存。
- **翻页**：首次 `search` 必须不带 searchId / pageToken，服务端调用官方第一页，创建新会话，返回 items、nextPageToken、hasMore、total 等。加载更多必须同时带 searchId 与 pageToken，且 platform、trim 后 keyword 与会话一致、token 是当前 nextPageToken、hasMore 为 true；否则 400；不存在 / 过期 410 提示重新搜索。每页返回去重 / 过滤非法条目后追加到会话；同 ID 更新为最新映射。下一页游标只前进到适配器返回的新 token；适配器认为还有但本页没有新的可展示项时给 warning 并允许按新游标继续；会话达到 `maxItemsPerSession` 时截停并给容量 warning。不同搜索重开新会话，不复用他人关键词会话。翻页等待 / 并发更新按 session 同步；会话 ID 是随机能力标识，但接口仍需认证与写权限，不宣称跨用户强隔离。
- **批量采集**：`collect(HotSearchCollectRequest)` 先验证会话未过期、platform 一致、externalIds 去重后 1–min(30, maxSelectedItems) 个且**全部存在于当前会话缓存**，任一无效果前不下载；错误 400 明确重新搜索。通过后逐 ID：已有 `assets` 则直接复用（同选中重试不会重复下载）；全局 `app.goods.download-enabled=false` 时不落盘，保留平台 URL 并警告未生成 Goods；否则把缓存项构造成 `HotLinkProduct`，只用该缓存项的官方字段调用 `GoodsMediaService.download`。单项 RuntimeException 转该条 `downloadWarnings`（「素材保存失败：…」）不中止其他项；下载返回的 `goodsFolder/assets/downloadWarnings` 写回会话。单个文件失败或全失败沿用 Goods 服务 warning，不谎称下载成功。结果按选中顺序返回，前端只有完成此步才关闭搜索弹窗并进入表单。
- **权限与监听接口**：`HotProductController` 的 `POST /api/hot-products/search`、`POST /api/hot-products/search/collect` 与旧 `/portals`、`/resolve-link` 同属 `/api/hot-products`，`@PreAuthorize("hasAuthority('product:write')")`；未登录 401，无权限 403。参数校验错误 400、未配置凭据 400、上游业务 / 网络 / 响应异常 502、会话过期 410。没有新增后台轮询任务或搜索缓存表，不新增 Flyway。

### 18.5 Goods 素材、原平台字段与不走错链路

- **复用现有 Goods 安全落盘**：`GoodsMediaService.download` 仍将主图 → 去重详情图（≤50 张）→ 去重视频（≤5 个）下载到 `Goods/<标题前 28 code point>_<身份 SHA-256 前10 hex>/`，独立文件名 `main-01.* / detail-01.* / video-01.*`，同来源重采只清理生成模式文件；校验公开 HTTP(S)、主机解析 / 私网、端口、重定向、大小、16 字节魔数与原子 `.part`。原平台搜索可能返回多张图 / 视频时长不一，每资产独立失败警告；不转码、不抓登录资源。只接受 `hotSearch` 缓存里的外部媒体 URL，前端不能注入任意地址触发 SSRF。**v0.12 目录身份与对外 `sourceUrl` 解耦，见 §19.3。**
- **本地路径优先**：前端映射沿用 v0.10 `applyOfficialLink` 的资产选择：优先 Goods 本地 `assets` 中 `MAIN / DETAIL / VIDEO`，通用 `mainImageUrl / imagesText / promoVideoUrl` 与微信 `headImagesText`（≤9）/ `descriptionImagesText`（≤50）同步填充；没有可下载素材则退回搜索返回的平台图片（若存在），不会凭标题编造 URL。快手列表通常只有一张主图；表单若要求微信 3–9 张主图，仍由用户补足 / 改配。下载失败的警告在批量带入时汇总提示；单个文件缺失不会把整批 UI 卡死。
- **与链接采集解耦**：旧的 `resolve-link` + `OfficialProductParser` + `HotProductLinkService.resolveLink` 流程保持，支持抖音 / 微信 / 快手三平台官方公开链接；新 `search` 只支持快手 / 拼多多两个开放平台来源。两者共用 `HotLinkProduct` 的素材字段形态（其 `platform` 在 v0.11 改为字符串以容纳 `PINDUODUO`，不改变保存的 `Product.sourcePlatform` 枚举），但请求、鉴权、异常与验证路径独立，不能用公开爬虫冒充关键词搜索。

### 18.6 前端双模式、跨页选择与逐件表单队列

- **入口分层**：`HotCollectDialog.vue` 保留原 portals / 粘贴链接 / 单结果卡片与 `@apply`，新增「官方链接采集 / 关键词查找」两个模式（默认仍官方链接采集，旧 E2E 路径不破坏）。关键词模式主要封装在 `components/HotSearchPanel.vue`：受控 `editing?: boolean` 与 `busy` 通知；新建 / 编辑均可打开但编辑时只显示解释（「当前正在编辑已有商品」），不可提交搜索批量覆盖现有规格；编辑已有商品仍可切回官方链路只导素材。`api/media.ts` 增 `searchHotProducts / collectHotSearch` 封装 `POST /api/hot-products/search` 与 `/search/collect`；`api/types.ts` 增 `HotSearchItem / HotSearchResponse / HotSearchCollectPayload` 等，`HotLinkProduct.platform` 放宽以兼容来源字符串。搜索与采集请求使用前端较长超时（不沿用短常规请求）；错误由 `getData/postData` 的 API 中文 message 显示，不泄露凭据。
- **搜索与多选**：平台切换为快手小店 / 拼多多两个按钮，默认快手小店；关键词 input 空时查找按钮禁用，Enter 可查。新关键词 / 新平台搜索开新结果并替换旧列表，旧请求用序号令牌丢弃过期响应。结果卡显示缩略图、标题、参考价 / 原价、佣金率（约数）、店铺、销量、分类、平台标签、外部字符串 ID、来源链接与原平台警告。已选项以 `Map<externalId, HotSearchItem>` 保存在前端，跨「加载更多」保留；新页同 ID 去重并更新对象。全选只选当前已加载未选项，已达 30 不再新增并中文提示；清空 / 取消单项 / 已选计数准确；加载更多提交当前 session 的 nextPageToken，返回更新 items / next token / hasMore；重新搜索或失败给出状态提示。`平台共约 total 件 · 已加载 N 件，最多可批量选择 30 件` 明示 total 可能是平台估计。
- **批量采集交互**：底部「批量采集并带入表单 (N)」只有已选 >0 且非忙碌可用；先清旧本地消息并置 busy，调 `/search/collect` 取得更新后的 items（含 Goods folder / assets / warnings），成功后 emit `applySearch(items)` 给父 `ProductsView`，父先确认无正在编辑或已打开表单（`applySearchBatch` 若 `editingId !== null || formVisible` 会提示先关闭当前表单），再开始新批次；外层关闭并把模式回归官方链接采集。若 collect 失败则留当前模式显示错误，用户可重试或取消选择，不清空已选。`busy` 时禁止重复提交与误关闭。
- **逐件队列**：ProductsView 用内存 `collectBatchRemaining / collectBatchTotal / collectBatchSaved / collectBatchSkipped`（无持久草稿）。`applySearchBatch` 一次性带入所选 sequence，首件通过 `fillNewFormWithCandidate` 预填并打开新建表单；顶部绿色批次条显示 `批量采集 position / total`、当前标题、已创建 / 已跳过件数、下一件自动载入说明；拼多多额外明示仅采集不写发布来源。保存当前新建商品成功后才 `saved + 1`、剩余队列 `slice(1)`，有下件即重新预填并提示「已创建，自动载入第 N / T 件」；没有下件则关闭并报告本批已创建 / 跳过数。`跳过此件` 递增 skipped，载入下件或关闭并报告；`退出批次`（表单底部 / banner）不保存当前正在改的内容，清理队列并提示已创建多少件、其余多少件未保存 / 不计为已创建；`@closed` 与重新打开新建 / 编辑 / 普通官方链接都清空旧队列，防上一批误跳到新流程。保存失败、校验未过或用户取消不推进队列，仍停留在当前件。
- **映射**：`fillNewFormWithCandidate` 重构自旧 `applyOfficialLink`，新建时重置表单、填通用标题 / 上架标题 / 分类 / 品牌 / 描述 / 属性，优先取 Goods 本地主图、图库、视频并同步到微信素材，价格取候选参考价留给 SKU 编辑；来源平台规则见 §18.1。它不会绕过通用 SKU 必填或 `validateRules` / `buildWechatInfo`；用户必须补完价格库存规格与微信规则再保存。原单链接新建 / 编辑回调保留，编辑态只更新素材这一 v0.10 行为不变。

### 18.7 代码地图、测试与限制

- **后端新增**：`media/dto/{HotSearchPlatform,HotSearchRequest,HotSearchCollectRequest,HotSearchItem,HotSearchResponse}.java`、`media/service/{HotSearchPage,SearchJson,KuaishouProductSearchClient,PinduoduoProductSearchClient,ProductKeywordSearchService}.java`；修改 `media/api/HotProductController.java`、`media/dto/HotLinkProduct.java`、`media/service/OfficialProductParser.java`、`config/AppProperties.java`、`application.yml`；测试 `HotSearchIntegrationTest.java`（第 15 类，第 51–53 例）与 Goods 夹具构造适配。前端新增 `components/HotSearchPanel.vue`，修改 `components/HotCollectDialog.vue`、`views/ProductsView.vue`、`api/media.ts`、`api/types.ts`、`api/http.ts`（长请求超时）、`data/apiList.ts`；文档同步 README、API_LIST、HOT_RANKING、ARCHITECTURE、VERIFICATION 与 `.env.example`。版本统一 v0.11.0。
- **自动化**：`HotSearchIntegrationTest`（`@SpringBootTest @AutoConfigureMockMvc`，独立本地 `HttpServer` 契约桩）三例覆盖快手签名 / 分页游标 / 业务字段映射与 Goods 采集复用，拼多多 form 签名 / `list_id` 分页 / 金额和 64 位 ID，以及非法平台 / 空词 / 页大小 / 过期或错误会话 / 跨会话 ID / 零下载保护 / 未认证拒绝。最终 `mvn -B clean package`：**53 tests / 15 类 / 0 失败 / 0 错误 / 0 跳过**，日志 `logs/verification/backend-v011-package.log`，`backend/target/product-warehouse-backend-0.11.0.jar` 69,180,057 字节。前端最终 `pnpm run build` 日志 `logs/verification/frontend-v011-build.log`；原有测试全部保留，auth-agent 2 tests 本轮未重跑；无新迁移、未重建容器镜像、未做 MySQL / 真机 / 真实平台线上验收。
- **隔离浏览器验收**：Edge headless → Vite `15174` → 隔离后端 `18081` → 搜索契约桩 `19445` / 微信契约桩 `19446`，隔离库 `product_warehouse_e2e`、隔离 Goods 和临时媒体、自签伪造凭据；脚本 `logs/verification/e2e-v011/ui-e2e.mjs`，结果 **24/24 checks、browserErrors=0**，见 `logs/verification/e2e-v011/ui-e2e-result.json` 与 `logs/verification/ui-v011-search.log`。实际路径：保留原官方链接模式 → 快手搜索 2 件 → 加载下一页去重为 3 件且首件勾选保留 → 批量采集把所选 Goods 图 / 视频落盘并带入首个新建表单 → 填通用 / 微信类目规则、SKU 与必填后保存成功自动第二件 → 保存 1 件后退出批次，第三件未保存提示 → 拼多多搜索 / 64 位 ID / 全选两件并采集（MP4 与本地图）→ 保存首件自动第二件 → 退出 → 编辑快手商品可回显已存内容、关键词模式只解释不覆盖规格。临时 E2E 商品已清理；截图为 `docs/screenshots/v0.11-*.png`。此隔离运行使用的是最终版本号一致的后端 / 前端产物，但平台响应仍是自写契约桩，不能当成真实账号的线上回执。
- **已知限制**：真实快手 / 拼多多凭据、应用权限、可搜关键词 / 类目、可用 `planType`、商品上下架 / 地区限制、库存 / 规格、完整图集 / 视频、实际佣金与结算、平台频控 / 风控 / 字段变更均未验证；快手列表字段通常只一张主图；拼多多佣金 / salesTip 为平台返回提示或估算；`sourceUrl` 是标识链接不保证打开；搜索会话仅单实例内存，重启 / 多副本丢会话，TTL 默认 30 分钟；无持久草稿，退出批次 / 关闭表单后未保存内容丢弃；`HotSearchIntegrationTest` 的签名匹配锁定本实现按公开 SDK 整理的算法，不能替代官方服务器验签；图片 / 视频若缺失由人工补全，不自动转码或造数据；API 权限仍需 `product:write`，未新增平台凭据录入 UI / OAuth 流程。真实使用前应在 `.env` 以有权账号填充凭据、重启并按平台后台权限逐项核对。证据与边界以 [VERIFICATION.md](./VERIFICATION.md) 为准。

## 19. v0.12.0 响应速度、模块化边界与可读性（当前）

### 19.1 范围与验收口径

- 本轮是**低风险、可回归的优化**，不改变表结构、不新增迁移、不新增 HTTP 端点（仍为 56 个：52 业务 + 4 系统）、不改变发布平台枚举或真实平台接入边界。核心行为不变：微信实时规则 / 模板 / 售后、Goods 下载、快手 / 拼多多关键词查找与逐件表单流程均保留。
- 用例：后端 `mvn -B clean package` 为 **53 tests / 15 类 / 0 failures / 0 errors**（`logs/verification/backend-v012-package.log`），最终 jar `backend/target/product-warehouse-backend-0.12.0.jar` 69,184,280 B；前端 `pnpm run build` 1752 modules / 6.92 s（文档补充后最终重编，`logs/verification/frontend-v012-final-build.log`）。Edge 隔离 E2E **26/26 checks，browserErrors=0**（`logs/verification/e2e-v012/ui-e2e-result.json`）；一键启动最终 v0.12.0 成功，默认端口实测见 §19.6 与 VERIFICATION。真实快手 / 拼多多线上仍未联调；本轮未重跑 auth-agent，未做真实高并发 / 多实例压测。
- 体量证据、热点、风险与**尚未实施**的路线集中在 [PERFORMANCE_AUDIT.md](./PERFORMANCE_AUDIT.md)，本节只记录已进入代码与验证的架构边界。

### 19.2 搜索来源与展示地址

- `OfficialMallCatalog.storefrontHome(HotSearchPlatform)` 是主页唯一代码来源：`KUAISHOU` 取既有站点注册表 `homeUrl=https://www.kwaixiaodian.com/`，`PINDUODUO` 使用 `https://mobile.yangkeduo.com/`（不新增可发布平台或开放重定向入口）。两搜索客户端的商品映射统一从该函数取 `sourceUrl`，因此搜索响应、Goods 采集回执和前端「打开商城首页」显示的是商城主页，不再拼接带某个 `goodsId` 的详情形态链接。
- 平台商品 ID 仍在 `externalId` 与 `attributes.goodsId` 等字段保留；后续去官方商城找货需用该 ID 在平台内检索。主页是商城入口，不承诺该主页直接呈现某个搜索结果，更不代表真实卖家商品详情页；更精确的可点击商品页需平台权威 `goods_sign` / scheme 后再设计，本轮不猜链接。
- `HotSearchIntegrationTest` 已改为断言两平台首尾分页 `sourceUrl` 分别等于上述主页，并在重复搜索复用素材后再次校验；前端搜索结果卡片链接文案同步「打开商城首页」，目标仍由后端可信输出，前端不自行拼接。

### 19.3 Goods 目录身份、稳定性与安全

- `ProductKeywordSearchService.asLinkCandidate` 是内部缓存 `HotSearchItem` 与既有 `HotLinkProduct` / `GoodsMediaService.download` 的适配边界：给下载器传入**内部身份串**，既有历史形态 `https://www.kwaixiaodian.com/zone/goods/detail?goodsId=<id>` / `https://mobile.yangkeduo.com/goods.html?goods_id=<id>` 由 `goodsFolderIdentity(item)` 仅用于目录哈希；`collect` 回执仍以 `item.withGoods(...)` 保留对外主页 `sourceUrl`，不把内部身份泄露为展示链接。
- 因此 v0.11 已生成的 Goods 目录可按原身份哈希被同来源再次采集复用 / 清理，同时 v0.12 的主页来源不再引起不同商品撞同一目录。测试用两个不同商品 ID 断言各自 Goods 文件夹与主图本地文件不混用。外部仍只接受搜索会话缓存里的媒体 URL，私网 / 端口 / 重定向 / 大小 / 魔数 / `.part` 等安全边界没有放宽；哈希身份变更没有引入用户可指定路径。
- 未做的更深重设计：Goods 当前 `public synchronized download` 仍让并发下载串行；本轮只解决正确性与目录身份，按目录 single-flight / 有界并发 / 主机限流在审计报告列为 P0 候选，不能以优化为名弱化现有 SSRF 防护。

### 19.4 后端：公共 HTTP 边界、序列化与 JPA 查询

- **公共搜索 HTTP 生命周期**：新增包内 `media/service/SearchApiHttp.java` 收敛两个开放平台客户端重复的 JDK `HttpClient` 调用、连接超时、禁止跳转、有限响应读取、中断恢复及不泄露凭据 / URL 的安全错误转换。客户端继续掌握各自签名和业务解析；新增共享公共库不是为了把所有逻辑塞入一个“大 Service”。外部契约 / 错误语义保持，由三例 `HotSearchIntegrationTest` 回归。
- **HTTP 压缩**：`application.yml` `server.compression.enabled=${SERVER_COMPRESSION_ENABLED:true}`、`min-response-size: 1024`、`mime-types` 覆盖 JSON / JS / CSS / SVG / XML；保留 SSRF 无关的普通响应压缩，不缓存实体。真实默认入口测 `/api/products`：wire 993 B、解压 JSON 2680 B，节省约 62.9%；该单样本只证明 gzip 生效，不代表全站带宽节省比例。可设 `SERVER_COMPRESSION_ENABLED=false` 关闭作运维回退；尚未在入口 Nginx 另加 gzip / Brotli。
- **SKU 批量加载**：`Product.skus` 映射加 Hibernate `@BatchSize(size = 50)`，在商品列表 / 详情及相关下发读取 SKU 时将逐商品 N+1 查询收为按主键 IN 批次，实体 API 和业务响应不变。只缓解 JPA 取数，不等于完整性能压测，也不替代对超大列表 / 下发任务的事务边界优化。
- **目录投影**：`DirectoryService` 成员 / 组织目录读取不再把 BCrypt 密码摘要等完整实体带入视图构建，改为只选取视图所需字段，减少数据搬运和凭据暴露面；返回 DTO / 可见性过滤规则保持，由安全、组织 / 网络权限用例回归（2 个直接相关用例通过；全量 53）。未修改表或删除任何账户数据。
- **目录投影配套**：对 `UserRepository` 等项目内仓储只增有语义名称的投影查询，不改变原 JPA 仓储行为；可读性优先于进一步合并仓储接口。
- **被动刷新节流**：`NetworkService` 对网络模式中被动触发的成员 / 组织刷新加最小间隔，`app.network.refresh-throttle-ms=${APP_NETWORK_REFRESH_THROTTLE_MS:5000}`，同一实例内请求在上次成功刷新后 5 秒内复用最近结果而不重复访问对端；显式用户刷新 / 入网等必要路径仍有独立逻辑与权限校验。默认值 5000，设为 0 可关闭以排障。单机浏览器不可据此宣称网络吞吐大幅提升，收益待多节点真实局域网场景测量；不引入新缓存组件或改变一致性承诺（网络目录本就是带状态的能力，对端变更可见延迟最多为该窗口量级）。
- 可读性：压缩 / 节流参数都有注释和配置键；新增边界类用包内可见性，不暴露成新的公共 API。未重构 `WeChatProductSyncService` / `OfficialProductParser` / `NetworkTransferService` 大文件，避免把性能与行为回归混在一轮；它们的拆分和异步发品路线明确列在审计报告，不在本次声称完成。

### 19.5 前端：轮询、可见性与批量刷新

- **网络状态 single-flight**：`frontend/src/stores/network.ts` `refreshInbox` 同一时刻若已有刷新在途，复用该 Promise，避免多组件同时触发重复请求；刷新完成清空在途引用，reset/退出仍释放状态，失败可再次发起。调用者不再因竞争各自发网络请求。
- **页面归属收件箱轮询**：`MainLayout.vue` 识别拥有自身轮询的 `/inbox`、`/network` 路径，布局不再重复定时请求；`NetworkView.vue`、`InboxView.vue` 的定时器均在页面隐藏（`visibilitychange`）时跳过一次，继续可见后恢复。首次进入仍加载，不改变未读 / 网络数据源；退出 / 卸载清理计时器。减少同一屏幕下的重复计时任务，对慢网络 / 小终端更友好。
- **批量保存后的列表刷新合并**：`ProductsView.vue` 增加 `collectBatchRefreshPending` 意图标记。批量内逐件保存成功后不立刻多次重载商品列表，只在离开批次 / 最后一件完成等表单关闭边界触发一次 `load()`；普通非批量新建 / 编辑、失败或手动退出分支仍按既有方式刷新，避免列表陈旧。回归由既有 E2E 的「保存自动下一件」及 v0.12 26 项检查覆盖（包括内存压力下重新执行全流程）。
- 前端仍以可读性优先保留现有大视图文件；本轮没有擅自引入 Element Plus 按需构建插件、路由全量重写或增加第三方状态框架。审计报告给出分阶段拆法（大 dialog 异步组件、watch immediate、共享选择器 composable 等）及风险，不把未做事项写作已实现。

### 19.6 验证、运行与边界

- 本轮最终测试证据、E2E 26/26、与 v0.11 的对照、归档 `docs/VERIFICATION_v0.11.0.md` 位于 [VERIFICATION.md](./VERIFICATION.md)；E2E 使用隔离库 / 临时 Goods / 临时媒体 / 伪造凭据 / 本地契约桩，测试期间一台 16 GB 环境出现浏览器或 Vite 内存不足，释放闲置测试浏览器与调试进程后原 26 项全过，未通过放宽功能断言掩盖问题，也不声称性能基准。
- 默认一键启动已切换 v0.12.0（最终 jar 21:22:12，PID / 端口 / smoke 以 VERIFICATION §5 为准）；此前 v0.11 服务已停。没有真实微信 / 快手 / 拼多多商户凭据参与本轮，所有平台行为仅本地契约桩。
- 仍待实测的后续路线不是本轮已完成承诺：商品下单 / 同步转出请求线程的可靠任务模型、下载并发与主机限流、Element Plus 按需与路由拆包、多节点搜索会话 / 缓存、真正大列表压测与前端运行性能 profiling。审阅者应先读审计报告的“未实施 / 不建议当前做”，再决定是否进入下一阶段。

## 20. v0.13.0：持久化异步同步、保存问题定位与真实接口边界

### 20.1 目标、原则与诚实边界

- 本轮落实审计中收益最大的可靠性/响应优化：将微信草稿 `add/update`（含图片、视频上传）从本地商品保存线程移入数据库持久化 outbox；补 Goods 有界并发/限流/同目标去重、搜索渠道状态诊断、前端保存问题自动定位与内联同步反馈。
- 关键原则：**先持久化意图再执行外部副作用**；本地商品保存成功 ≠ 微信同步成功；失败任务可观察、可重试且不重复并发执行；外部调用不占用未提交的本地数据库事务；状态输出白名单脱敏。
- v0.12 剩余项未全部实施：入口包仍含全量 Element Plus、Vite 仍报 chunk 超 500kB；未重构 `WeChatProductSyncService` / `OfficialProductParser` / `NetworkTransferService` 大文件，未做多节点 worker、P50/P95 压测或网络吞吐基准。可实现但未接通的业务仍保留扩展点（抖音/快手真实发布、拼多多发布适配、真实 AI 视频、GitHub、USB 密钥等）。真实商户凭据通道已进入实际调用代码；收尾只读诊断显示默认库已有一个已配置的微信店铺，但本轮未用其执行真实同步/写入联调，快手与拼多多凭据未配置，**真实线上联调尚未验收**。

### 20.2 同步状态机与数据库边界

- Flyway V8 `V8__wechat_sync_outbox.sql` 新增 `wechat_sync_job`：主键、job_no 唯一键、product_id 外键（商品删除级联任务）、`status`、`attempts`、`next_run_at`、`lease_until`、`last_attempt_at`、`finished_at`、`last_error`（1000）、乐观锁 `version`、创建/修改时间；索引 `(status,next_run_at)` 和 `(product_id,id)`。已有表不变，无新商品字段。
- `WechatSyncJobStatus`：`PENDING → RUNNING → SUCCEEDED / FAILED`；保存商品事务中写 PENDING 任务；`WechatSyncJobWorker` 在后台按轮询周期领取到期任务，以租约避免并发重复执行，失败按退避配置更新下次尝试时间，达到最大次数为 FAILED。`WechatSyncJobProcessor` 调用实际 `WeChatProductSyncService` 路径。默认最多 5 次、租约 900 s；`APP_WECHAT_SYNC_MODE` 默认 `ASYNC`，`SYNC` 为兼容路径，其他行为由 application.yml 已文档化属性控制。
- `WechatSyncJobService` / `WechatSyncJobRepository` / `WeChatProductSyncService` / `ProductService` 协同：本地商品提交后返回，不把外部 HTTP、媒体字节与上传重试夹在商品保存事务内；异步同步失败保留本地草稿/用户填写内容供修正后重试或重新保存。业务后续仍由官方 `listing/delisting` 任务控制上架状态，异步草稿同步不自动发布。
- 重试幂等防重：状态查询/重试校验商品数据范围与权限；同商品已有活动任务或成功任务时不会新建并行重复任务。通过持久化临时/最终 listing 标识、已有图片映射/视频 uploadKey 缓存避免恢复后不必要重传；外部 API 非事务性，因此不宣称端到端 Exactly-once 或跨系统原子提交，真实重复/断网/超时情形仍需线上验证。

### 20.3 同步状态 API 与前端

- `GET /api/products/{id}/wechat-sync`（`product:read`）→ `ApiResponse<WechatSyncStatusResponse>`；`POST /api/products/{id}/wechat-sync/retry`（`product:write`）重新排队/返回最新状态。模式 `mode`、归一化状态 `state`（NONE/PENDING/RUNNING/SYNCED/FAILED，映射数据库 SUCCEEDED）、`latestJob{id,jobNo,status,attempts,nextRunAt,lastAttemptAt,finishedAt,lastError}`、`shops[{shopId,platformProductId,status,lastSyncAction,lastSyncedAt,lastSyncError}]`。DTO 不包含 access_token、AppSecret、签名、请求体或媒体字节；错误文本按用户可读方式截断。
- `ProductsView` 保存成功后不等待微信：显示保存成功并自动读取状态、在面板内轮询至终态；失败显示本地已保存、可读原因、尝试次数/时间/动作和重试按钮；列表「查看状态」重新读取最新进度。重试复用原任务而非复制商品。定时器卸载或页面不可见时停止/恢复，避免无意义轮询。
- outbox 路径只替代商品草稿保存阶段的同步等待；发布/下架仍由既有任务队列处理，真实微信媒体上传仍按 v0.10.1 的分块上限执行，GIF 仍静态首帧转换。相关客户端错误不得携带凭据或签名 URL。

### 20.4 新建商品保存校验自动定位

- 前端提交前汇总本地可确定校验问题，并与实际控件关联：首个错误滚动到可视区并聚焦对应输入框（通用必填、SKU 编码/价格/库存必须指向对应 SKU 内输入、动态微信类目规则指向对应控件）；底部汇总完整待修复列表、字段临近位置展示文案，阻止无效请求。修正后高亮/下一步应在响应式更新的下一轮布局后移动，不能只清 toast。
- 不新增后端校验接口；后端仍负责最终授权与约束校验。本地无法安全映射的微信业务/上游错误由消息或内联同步面板解释，不冒充定位成功。浏览器 12 项专项 E2E 验证此路径；测试用的同步错误来自隔离桩故障注入。

### 20.5 真实凭据入口与诊断

- 微信：店铺加密凭据仍仅服务端持有，stable_token 获取→上传素材→add/update 的真实调用由微信同步服务执行；本次移入持久化 worker，未改成 mock 成功。默认库存在已配置的微信店铺（`configured=true` 只说明配置齐全），但本轮没有用其真实凭据做商品同步联调；线上授权/错误码/审核结果仍是未验范围。
- 快手与拼多多：`KuaishouProductSearchClient` / `PinduoduoProductSearchClient` 使用官方开放平台基础 URL、服务端凭据、各自真实签名与响应解析；`APP_KUAISHOU_*` / `APP_PINDUODUO_*`（application.yml）仅后端环境读取。请求异常/业务错误以安全中文错误返回，不泄 token/secret；搜索仍在合规官方 API 内，不抓登录页或逆向私有接口。
- `GET /api/hot-products/search/providers`（`product:write`）→ `List<HotSearchProviderStatus>`：`platform,label,provider,configured,accessTokenRequired,missingConfiguration,apiBaseUrl`，只说明是否具备凭据及缺少的环境变量名，不暴露真实值，不把未配置显示为可用。配置缺失仍为显式错误；关键词/分页/批量校验沿用 §18。
- 真实联调仍须由运营在授权环境提供合法凭据、测试店铺并执行端到端验收；默认库已配置微信店铺的只读状态检查不等于线上联调成功。当前端到端只使用本地契约桩、隔离库与伪造测试配置，不能据此保证线上权限、额度、商品可用性。

### 20.6 Goods 并发、去重与兼容

- Goods 下载默认允许 4 个并发下载、同主机并发 2（`APP_GOODS_MAX_CONCURRENT_DOWNLOADS` / `APP_GOODS_MAX_CONCURRENT_PER_HOST`），可按环境压低；这限制的是同时进行的下载任务，不取消单文件大小、超时、重定向、DNS/IP/端口 SSRF 校验。并发控制用有界许可，异常/失败释放许可，同目标重复请求共享在途结果而不重复写入，仍保持目录隔离与安全文件名校验。
- `GoodsMediaDownloadConcurrencyTest` 4 例覆盖并发上限、同目标去重/失败释放等；与 v0.12 内部旧详情身份 hash 兼容，展示用 `sourceUrl` 仍为对应商城主页。该优化改善等待/重复 I/O，未测吞吐倍数或生产并发容量。

### 20.7 验证、产物与运行

- 最终 `backend-v013-final-package.log`：**58 tests / 17 类，0 failures / 0 errors**；jar `product-warehouse-backend-0.13.0.jar` 69,215,019 字节，2026-12-24 10:37:51。最终前端 `frontend-v013-final-build.log` 1756 modules / 5.94 s；apiList 同步三条端点后已重编。未改 auth-agent、未重跑其测试；未重建 Docker 镜像。
- 隔离 Edge `ui-e2e-features-result.json` 12/12、browserErrors=0；既有搜索/批量 E2E 通过；证据覆盖保存成功/失败/人工重试→success、脱敏、查看状态、表单焦点与实时移动。测试用的 18081/15175/19444/19445 及隔离数据库已清理。
- 默认 `一键启动.exe -NoBrowser -NoPause` 最终启动成功，PID 13892(8080)/18460(5173)；`runtime-v013-smoke.json` 9/9：health UP、info 0.13.0、前端 200、登录、三平台入口、搜索渠道状态 `configured=false`、无凭据字段、商品分页、同步状态 `mode=ASYNC,state=NONE`。默认服务只读验收，当前运行；完整步骤、限制和追溯见 [VERIFICATION.md](./VERIFICATION.md)，优化已完成/未做及后续顺序见 [PERFORMANCE_AUDIT.md](./PERFORMANCE_AUDIT.md)。

## 21. v0.13.1：拼多多搜索来源入口（仅展示入口，不等于搜索数据源）

- **需求与验证边界**：用户指定 `https://mobile.yangkeduo.com/portal.html?page_id=10002_1798110694639_mhv3fwa564&is_back=1&bsch_is_search_mall=&bsch_show_active_page=` 作为拼多多搜索来源。匿名移动浏览器实测该页为推荐流，输入隐藏搜索框不返回关键词结果，直接访问 `search_result.html?search_key=...` 跳转登录页。因此不将门户推荐流冒充搜索结果，不抓取登录后页面或逆向 anti_content 接口。
- **来源入口**：`OfficialMallCatalog.storefrontHome(PINDUODUO)` 返回精确门户 URL；`KuaishouProductSearchClient.search` 与 `PinduoduoProductSearchClient.search` 映射候选时仍由各自官方开放平台 API 取数，仅将展示用 `sourceUrl` 设为 `storefrontHome(platform)`。快手仍为官网。官方链接采集 `/api/hot-products/resolve-link` 不涉及本变更。
- **目录身份解耦**：`ProductKeywordSearchService.asLinkCandidate` 把 `GoodsMediaService` 的内部来源标识设为 `goodsFolderIdentity(item)`（快手旧详情 URL / 拼多多旧 goods_id URL）而非展示门户，保持每个商品独立 `Goods/<标题安全片段_来源短哈希>/` 并兼容 v0.11 已存在目录；该内部标识只用于目录 hash，`HotSearchItem.sourceUrl` 返回门户入口。
- **供应商状态与界面**：`HotSearchProviderStatus` 增 `storefrontUrl`；`GET /api/hot-products/search/providers` 返回快手官网和拼多多指定 URL，以及 configured、缺少变量名、可安全展示的 apiBaseUrl，不返回密钥。`HotSearchPanel` 根据该状态展示「打开拼多多商城入口 / 打开快手小店商城入口」（新窗口、`noopener noreferrer`）；候选卡片继续按各自 `sourceUrl` 打开。未配置凭据时仍显示诊断与可点击入口，搜索仍明确报缺少凭据，不把入口可打开当作搜索成功。
- **验证**：最终 `logs/verification/backend-v0131-package.log` **58 tests / 17 类，0 失败/错误/跳过**，jar `product-warehouse-backend-0.13.1.jar` 69,215,228 字节，2026-12-24 19:31:01；前端 `logs/verification/frontend-v0131-build.log` 1756 modules / 8.69 s（同步接口一览 `storefrontUrl` 后重编）。默认启动与只读 `runtime-v0131-smoke.json` **10/10**；Edge 实际 DOM 验证入口链接精确 URL。默认运行服务为 v0.13.1，本轮未运行 v0.13 专用隔离栈做重复全回归，也未使用真实平台商户凭据。详见 [VERIFICATION.md](./VERIFICATION.md)。

## 22. v0.15.0：独立上架平台、V9 与采集来源研究

### 22.1 v0.14.0 拼多多移动网页版搜索（当前仍生效）

- `PinduoduoProductSearchClient.search(keyword,pageToken,pageSize)` 现向 `app.hot-search.pinduoduo.base-url`（默认 `https://mobile.yangkeduo.com`）请求 `/search_result.html?search_key=...`，由服务端附带私密 `APP_PINDUODUO_H5_COOKIE` 与可选 User-Agent。旧 DDK 配置/签名逻辑已退役，避免双实现歧义。
- 解析真实 HTML 内嵌 `window.rawData.stores.store.data.ssrListData.list`，只取首屏主图/标题/展示价/划线参考价/销量提示/店铺标识/商品 ID；过滤 `needAdLogo=true` 明示广告，原始条目经 `HotSearchItem` 脱敏后返前端。只支持首屏：`hasMore=false`、`nextPageToken=null`；没有调用私有翻页 API、反爬参数生成、验证码破解。缺失会话 400、安全验证/页面异常 502，响应/日志不含 Cookie。真实登录 Chrome 已人工确认页面与字段，服务端默认仍需有效会话才能取得商品，未完成真实账号后端验收。

### 22.2 v0.15.0 上架平台独立于采集来源

**领域模型与存储**

- `Product.listingPlatform`（JPA 可空枚举字符串）与 `Product.sourcePlatform` 是两个独立概念：后者是采自哪个渠道，前者是计划销往哪个发布平台。后端只允许既有 `PlatformType` 三值；拼多多仅采集，不是上架平台。仓库可保存 `listingPlatform=null` 的库存草稿或可发布商品。
- `V9__product_listing_platform.sql` 在 PostgreSQL/MySQL 给 `product` 增加可空 `listing_platform VARCHAR(32)`，历史行保持 `NULL`，不回填猜测。`ProductRequest` 省略字段兼容，非枚举值由 Jackson 请求绑定拒绝；`ProductDetailResponse` 与 `ProductSummaryResponse` 均返回，更新可显式设置或清空。

**发布规则**

- 规则下沉到后端服务边界 `PublishTaskService` 而非仅靠前端禁用：`listingPlatform==null` 在写任何任务前返回 HTTP 400 可读指引；有值时遍历所选启用店铺，只对平台相同的店铺调用 `createTask`，不同平台进入返回 `skipped` 并带「上架平台不一致：商品选择的是「…」，该店铺属于「…」」原因。已存在进行中任务继续沿用去重逻辑；`/delist` 不改语义，不要求库存先选平台。
- 前端 `ProductsView` 通用表单新增可空上架平台选择并写入 `payload.listingPlatform`；商品列表显示平台标签或「上架平台：未选择（仅库存）」；发布弹窗显示商品平台，前端只展示匹配的启用店铺，未选择时不再让用户空选（后端仍兜底）。页面说明与草稿/可发布状态不冲突：是否带平台不等于是否已经上架。

**性能/模块化关联**

- 查询映射在现有 ProductService/列表投影增加一列，不引入额外表或远程调用，不改变商品分页和 SKU 批量加载，不增加缓存失效面。
- 上一轮开源选品项目调研归档在 [OPEN_SOURCE_SOURCING_RESEARCH.md](./OPEN_SOURCE_SOURCING_RESEARCH.md)：未引入 OpenCLI 等外部浏览器 CLI 作为运行时依赖；上架能力只接本系统现有适配器/店铺模型。既有拼多多 SSR 与快手开放平台客户端边界保持，不因新增上架平台而耦合发布适配器。

**验证**

- 后端 `logs/verification/backend-v015-tests.log`：**61 tests / 18 类，0 failures / 0 errors / 0 skipped**；新增 `ProductListingPlatformIntegrationTest`。最终 jar `backend/target/product-warehouse-backend-0.15.0.jar` 69,217,134 字节（2026-12-24 20:35:13）；前端 `frontend-v015-build.log` 1756 modules / 7.91 s。
- 隔离数据库 `product_warehouse_e2e_v15` + 隔离端口的 Edge headless E2E `ui-v015-result.json` **14/14、browserErrors=0**：未选平台库存保存、未选平台发布 400 无任务、列表库存徽标、编辑选择快手小店并持久化、`sourcePlatform` 与 SKU 保留、发布弹窗只列快手店、仅建 1 条匹配任务、错配抖店直接调用被 skipped。测试库已删除；默认库只读，详见 [VERIFICATION.md](./VERIFICATION.md)。

## 23. v0.16.0：拼多多复制链接读取与上架阶段资料

### 23.1 拼多多链接读取和 Goods 素材

- **独立选品入口，不扩发布枚举。** `HotCollectDialog.vue` 的 `CollectPlatform = PlatformType | 'PINDUODUO'`；后端 `/api/hot-products/portals` 保留 DOUYIN/WECHAT/KUAISHOU 三项（`HotPortal.platform` 仍是可发布 `PlatformType`），前端合并常量 `PINDUODUO_LINK_PORTAL`，将拼多多移动门户显示为第四张卡片。指定 URL 也用于搜索 provider 的 `storefrontUrl` 和拼多多候选的展示来源，不冒充搜索数据接口或发布适配器。
- **服务端边界。** `HotProductLinkService.resolveLink` 先提取文本中的官方链接；若主机为拼多多允许域且 `PinduoduoProductSearchClient` 可用，走 `resolveProductLink`（不是旧三站 HTML 猜测解析器）。客户端使用可配置移动会话 `APP_PINDUODUO_H5_COOKIE` 拉取移动详情页，不记录 Cookie；缺会话、登录/验证页或无法识别 SSR 时返回可操作错误。没有浏览器自动化依赖、私有分页 API、验证码绕过或伪造风控参数。
- **资料和素材映射。** 读取 SSR 商品资料为通用 `HotLinkProduct`（平台字符串 `PINDUODUO`，来源/价格/主图/详情图/视频/属性）；下载复用 `GoodsMediaService.download` 的标题短哈希独立目录、主机/重定向/端口/大小和魔数检查、失败 warning。前端 `applyOfficialLink` 新建模式兼容拼多多 `sourcePlatform=null`，编辑模式仍只更新宣传素材。复制链接只补平台公开信息，不猜测库存、编码、规格或微信规则。
- **诚实边界。** 自动化通过本地拼多多形状 HTTP 契约桩覆盖详情页读取和四素材落盘；没有真实登录会话线上验收。默认诊断显示缺 `APP_PINDUODUO_H5_COOKIE`。关键词查找遵循 §22.1 的移动网页 SSR 限制，只用首屏且不能因增加复制链接而承诺分页。

### 23.2 上架弹窗阶段化资料准备

- **职责分层。** 通用仓库商品/库存仍走 `ProductRequest.listingPlatform` 可空模型与 `sourcePlatform` 独立；发布准备阶段在 `ProductsView.vue` 的发布弹窗内完成：选择目标平台 → `GET /api/shops?platform=<选择>&status=ACTIVE` 拉取对应店铺 → 编辑 `platformSpecs[选择]` 与本次发布 SKU。不会把来源平台当上架平台，也不在前端维护另一套可发布平台枚举（仍由 `PLATFORMS` 及后端适配器决定）。
- **草稿隔离与提交顺序。** 弹窗维护本地草稿，不在输入时写库；切换平台清空已选店铺与平台错误提示，按平台过滤；保留其他平台规格。点击确认先校验店铺/平台规格维度/SKU（字符串价格库存归一为有限非负数字；编码必填唯一、价格≥0、库存≥0整数等），通过后 `PUT /api/products/{id}` 保存平台、该平台 `platformSpecs` 与 SKU；PUT 成功才 `POST /api/tasks/publish`。后者继续由服务端检查平台非空、匹配启用店铺和任务去重，形成纵深保护。
- **边界。** 这是对既有通用 SKU、分平台规格和任务快照的编辑体验增强，不创建拼多多发布适配器，也不声称已完成真实微信/快手全量类目资料。弹窗确认前的上架平台/规格/SKU 编辑仅在本地草稿；最终落库且任务仅针对选中的匹配店铺。
- **浏览器发现的真实缺陷。** Element Plus 输入框返回数字字符串；`buildTargetListingPayload()` 现以 `unknown` 接收后 trim/Number 归一化再校验，避免合法「69.90/27」被 `Number.isFinite` 拒绝并导致后端类型错误。修复在最终前端产物中重新跑通真实表单流程。

### 23.3 验证与演进注意

- 当前最终证据：[VERIFICATION.md](./VERIFICATION.md) v0.16.0。后端 `mvn -B package` 62 tests/18 类，jar 69,223,393 字节；最终前端 1756 modules / 6.92s；隔离 Edge E2E 16/16、browserErrors=0；默认最终 v0.16.0 冷启动、只读 smoke 10/10。原 v0.15 验证归档保留。
- 后续若增加更多「仅采集」平台，继续扩大 `CollectPlatform`/独立 provider DTO，而非污染发布 `PlatformType`；若要真实发布到拼多多，应新增专用适配器、凭据/审核/类目规则边界，不复用本次网页会话。若接入真实移动会话，应把 Cookie 只作为服务端秘密（不进日志/响应/前端），并把真实 SSR 结构变化纳入解析观测与回归夹具。无 V10 迁移、无新路径/权限；历史 §4.3/§8–§16 与 §22.2 中旧测试/发布弹窗描述为历史基线，以本节及验证报告为准。

## 24. v0.17.0：独立微信分享导入模块

### 24.1 目标与边界

- **产品问题**：运营从微信复制商品分享文案后，需要一条不依赖浏览器扩展、不读取微信私域数据的公开链接导入路径；当前支持快手小店与拼多多，未来可为微信小店接入独立解析器。该入口与现有官方商城采集（`HotCollectDialog.vue`）并列但独立，不混淆关键词搜索、官方链接采集、分享导入的状态和职责。
- **当前已实现平台**：快手小店、拼多多。微信小店仅在界面/架构说明为预留扩展点，**没有微信分享 resolver、不宣称已支持**；抖音分享文案不在本模块能力内，仍使用既有官方商城采集入口。
- **只读公开信息**：只处理用户手动粘贴、经 `@NotBlank @Size(max=4000)` 校验的文案；不访问剪贴板、不监听聊天、不读取微信客户端数据，不在前端保存商户 Cookie。服务端在需要时使用已存在的私密拼多多 H5 Cookie 读取官方商品页，密钥不进日志、响应或浏览器。
- **私有卡片**：`#小程序://…`、`小程序://…`、`wxaurl.cn` 等不能由普通网页 HTTP Reader 解析。`ShareImportService` 先做文本规范化并前置拒绝，返回 `NEEDS_PUBLIC_LINK` 和复制公开网址的操作说明；即使文案夹杂公开链接也不能误处理为已读私域卡片。零 resolver、零外网调用。
- **不自动落库/发布**：读取成功只展示候选；用户点击「应用到新建商品表单」后进入现有表单人工核对。该路径不生成缺失的 SKU、库存、规格或价格，不自动保存/发布、不代替运营选择上架平台 `listingPlatform`。

### 24.2 模块与调用链

```text
ProductsView.vue
  └─ WechatShareImportDialog.vue
       └─ mediaApi.resolveShareImport({text}) → POST /api/share-import/resolve
            └─ ShareImportController（product:write）
                 └─ ShareImportService
                      ├─ 文案安全校验 / 官方链接提取 / 私有卡片前置拒绝
                      ├─ ShareLinkResolver SPI（按 platform 唯一匹配）
                      │    ├─ KuaishouShareLinkResolver → HotProductLinkService.resolveLink → GoodsMediaService
                      │    └─ PinduoduoShareLinkResolver → PinduoduoProductSearchClient.resolveProductLink → GoodsMediaService
                      └─ ShareImportResponse（status / success / message / retryable / nextAction / product）
```

- **目录边界**：`backend/src/main/java/com/productwarehouse/shareimport/{api,dto,service,spi}` 自包含新能力。Controller 只做 HTTP 入参校验/鉴权/响应封装；Service 承担安全前处理、路由与失败归一；各平台 resolver 复用既有 Reader，不在本模块复制搜索或下载实现。新增平台只需实现 `ShareLinkResolver` 并注册 bean，避免膨胀 `HotProductLinkService` 或让前端决定平台规则。
- **契约**：`ShareImportRequest.text`；响应为 `ShareImportResponse.success`、`status`、`platform`、`message`、`retryable`、`nextAction`、`product`。`product` 沿用通用 `HotLinkProduct` 形状（platform 为来源字符串 `KUAISHOU`/`PINDUODUO`，含资料、价格、本地 Goods `goodsFolder/assets` 与警告）；不把仅采集平台加入可发布的 `PlatformType`，拼多多保存为现有来源映射 `sourcePlatform=null` 语义。
- **状态契约**：`RESOLVED`；输入类 `INVALID_LINK`、`NEEDS_PUBLIC_LINK`、`UNSUPPORTED_PLATFORM`；上游类 `NEEDS_AUTH`、`CONTENT_UNAVAILABLE`、`UPSTREAM_CHANGED`、`RATE_LIMITED`；安全类 `BLOCKED_UNSAFE_TARGET`。`ShareImportFailures` 统一把平台业务异常映射为稳定状态与可操作说明，未知异常只给通用安全消息；日志不回显原文、Cookie、Token 或内部请求串。
- **前置校验与 SSRF 边界**：仅允许官方平台域名与常规 http(s) 端口，拒绝 userinfo/非标准端口/非支持平台；私有卡片检查和 URL 安全校验都发生在任何外网读取之前。既有 Reader 继续负责页面大小、超时、每次重定向目标校验及响应内容识别，不因新增入口放宽限制。
- **输入解析取舍**：从混杂微信分享文案中提取首个合法 URL；缺失、无效或超长统一结构化错误。若输入没有可支持平台，不盲目把任意外部 HTTP 当抓取目标。该 API 是服务端主动请求白名单官方 Reader，不是通用 URL 抓取代理。

### 24.3 平台 resolver

- **快手**：`KuaishouShareLinkResolver` 委托既有 `HotProductLinkService.resolveLink(new HotLinkRequest(target))`，保留其官方域名校验、公开页/平台标识和 Goods 下载语义，不原样编造资料。真实结果依赖官方页面实际输出；解析不到时由 `ShareImportFailures` 转为 CONTENT_UNAVAILABLE/UPSTREAM_CHANGED 等，客户端只展示可操作信息。
- **拼多多**：`PinduoduoShareLinkResolver` 先确认官方主机，调用 `PinduoduoProductSearchClient.resolveProductLink` 拉取移动详情页 SSR 数据并映射为 `HotLinkProduct`；当 `app.goods.download-enabled && goodsMediaService != null` 时调用 `GoodsMediaService.download` 下载真实返回的主图、详情图和视频到 Goods 独立目录，返回实际下载数量/路径；若无可下载素材，明确保留来源等待人工补充。
- **微信未来扩展**：UI 已以“将来接入”的语气展示微信小店占位；后端尚无对应实现。不能把微信私有卡片通过前端 hack/逆向协议接入。未来若官方提供公开分享/商品接口，应新增独立 resolver 与对应凭据策略、状态映射、契约夹具和真实边界验证，不修改本 SPIs 以外的调用方。

### 24.4 前端交互与表单映射

- `WechatShareImportDialog.vue` 是自有状态的独立弹窗（文本、解析中、错误、结果），不借用 `HotCollectDialog` 表单或 `activePlatform`。商品仓库工具栏保留「官方商城采集」并新增「微信分享导入」。
- 初始文本为空时读取按钮禁用；提交时展示明确的加载态；私有卡片错误卡显示 `NEEDS_PUBLIC_LINK`、不能读取私有卡片的原因与复制公开网页链接后再试的步骤，不显示假商品。
- 成功卡展示标题、平台标签、店铺/品牌/分类、参考价、图片/视频数、Goods 目录与来源链接；「应用到新建商品表单」关闭本弹窗并调用现有 `applyOfficialLink` / 新建表单复用。新建立即可带入标题/上架名/描述/属性/品牌/分类、本地素材和微信可用图字段；编辑已有商品场景沿用只更新宣传素材的规则，不覆盖规格/SKU。没有隐藏保存请求。
- 浏览器不接触服务端 Cookie；契约模式下测试桩只接受携带会话的服务端请求，返回给界面的是清洗后的候选资料。

### 24.5 配置、兼容性与验证

- **复用配置**：拼多多移动网页会话沿用 `APP_PINDUODUO_H5_COOKIE`（服务端私密）及已有 H5 URL/User-Agent 配置；快手链接 Reader 沿用官方域与公开网页配置。新模块无独立密钥、不把任何 Cookie 编入前端产物；本版不新增环境变量。凭据缺失/过期时接口会提示配置或会话不可用，不退回匿名伪造结果。
- **数据/路由兼容**：新增 `POST /api/share-import/resolve` 需 `product:write`；原 59 端点保留，总数 60（56 业务+4 系统；13 公开/47 鉴权）。无新数据库表/迁移（仍 V1–V9），不改任务、微信 outbox、上架平台规则和既有采集搜索端点。`frontend/src/data/apiList.ts` 和 `docs/API_LIST.md` 同步接口公告。
- **后端测试**：新增 `ShareImportServiceTest` 9 例，最终 `mvn -B package` 记录 **72 tests / 19 类、0 failures/errors/skipped**；覆盖私有卡片前置拒绝（含混排）、输入边界、平台路由、域名/端口/userinfo/异常脱敏、业务状态映射与快手结果保真。既有 Goods 并发/下载、搜索、商品发布、微信同步和 outbox 测试全通过，证明模块拆分未破坏旧链路。
- **前端与浏览器**：最终生产构建 **1759 modules / 5.78 s**。隔离 E2E **7/7，browserErrors=0**：独立入口与初始禁用；私有卡片返回操作指引且上游零触发；微信分享文案中的 PDD 公开链接读取真实夹具标题/价格¥29.90/3图1视频；服务端携带 Cookie 下载到本地 Goods；一步映射到表单；取消不写入；无控制台错误。素材与页面由本地真实媒体和官方形状契约桩提供，不是实际拼多多线上验收。
- **默认运行**：最终 jar `backend/target/product-warehouse-backend-0.17.0.jar` 由一键启动器冷启动，12 秒就绪（后端 PID 29244、前端 PID 30460）；`health=UP`、`/actuator/info app.version=0.17.0`、前端200、管理员登录及只读商品/店铺成功、私有卡片 API 返回 `NEEDS_PUBLIC_LINK` 且无商品。默认后端 `/api/hot-products/portals` 仍三项（抖音/微信/快手），拼多多仅链接门户由前端按兼容既有采集契约追加；该设计不表示 PDD 可发布。默认库未写入测试商品，隔离库/进程已清理。

### 24.6 未验证范围与演进约束

- 真实拼多多移动会话/字段变更/登录或验证页未线上验收；需要合法有效 `APP_PINDUODUO_H5_COOKIE`，本版不调用私密 API、不生成风控令牌、不绕过挑战。真实快手页面也可能返回登录/市场限制，按稳定状态说明，不保证所有链接可取。
- 微信私有卡片永远不通过 cookie、抓包或客户端自动化伪装支持；只有未来官方公开/授权接口才可新增 resolver。PDD 仍仅作素材导入来源，不等于新增 PDD 发布适配器、店铺授权或上架类目规则。
- 扩展优先级：为新平台实现一个 `ShareLinkResolver` + DTO 映射测试；保持控制器/前端协议稳定；若增加缓存或批量应在独立服务边界内做限流和输入校验，不把任意 URL 变为 SSRF 代理。不要复制 Goods 下载或上架校验逻辑。
- 最终证据以 [VERIFICATION.md](./VERIFICATION.md)（v0.17.0）为准；v0.16.0 及更早归档保留。前端工具栏别名、v0.16 §23.3 的旧测试计数/无新路径描述为历史。

### 24.7 Windows 安装版的部署边界（v0.17.0 补充）

桌面安装版不是新的后端模块，也不改变业务 jar/前端 dist：由 `installer/ProductWarehouse.nsi` + `installer/runtime/*` + `scripts/build-installer.ps1` 把同一份构建产物连同 jlink JRE 与 Node 运行时包装成当前用户安装包。运行时职责是管理专属 `.env`、单个 Compose 项目（私有 PostgreSQL/Redis + 命名卷）、内置 Java jar 与 Node 静态/反向代理网关，以及安装/覆盖/卸载生命周期。宿主后端仍监听本机后端端口，浏览器只访问 Node 网关；不改变 Spring 分层、认证、DataScope 或第三方适配器。

安全与可维护性要点：安装副本的 `.env` 由首次启动随机生成且不打包源码 `.env`；安装/卸载只管理自己的目录、快捷方式、HKCU 应用项、Compose 项目和记录过的 PID，不停止其他进程；覆盖保留 `data`、`logs` 和卷；`-PurgeData` 显式清卷，默认卸载保留。运行时脚本以 Windows PowerShell 5.1 为基线，HTTP 探测对 vendor JSON 必须先解码 `byte[]`，Compose 调用使用服务目录相对路径以兼容 WSL Docker 转发。完整验收、静默开关与边界见 [INSTALLER.md](./INSTALLER.md)。

## 25. v0.17.1：快手纯文字分享本地解析

### 25.1 背景与边界

快手 App 里复制商品分享得到的文本不总是含 `http(s)` 网址。用户提供的真实样例形如：标题 + `￥7.58` + 卖家文案（“好物推荐，已售300+，100%好评，手慢无。”）+ 复制引导语（“长按复制此条消息，打开【快手】查看商品详情”）+ 尾部口令。此类文本是快手 App 内的复制口令，不是公开网页链接，服务端不应也不能打开它。

v0.17.1 在**不改变 v0.17.0 模块边界**的前提下，把这类文本当作“可由本地文案提取字段的分享输入”处理：

- **只提取文案实际存在的信息**：标题、参考价、卖家营销文案、销量/好评提示、来源标记；不访问快手页面或接口，不写入 Goods，不生成图片/视频/商品编号/SKU/库存/类目/平台规格。
- **不保存口令**：尾部口令只留在用户粘贴的原始文本内用于识别分享形态；解析结果、HTTP 响应、前端 DOM、日志和数据库均不包含口令。测试与文档使用占位符口令，不使用用户原始口令。
- **仍是草稿**：前端带入标题/上架名称/参考价与属性后由运营人工补全并保存，不自动保存或发布；销量/好评提示来自卖家文案，页面提示未复核。
- **不放松原有守卫**：`ShareImportService` 先执行 1–4000 字符边界与 `#小程序://` / `小程序://` / `wxaurl.cn` 私有卡片检查，命中私有卡片仍返回 `NEEDS_PUBLIC_LINK` 且**不发任何外网请求**（即使同时含快手复制文案也先拒绝）。之后才尝试纯文字解析，最后才做原 v0.17.0 URL 提取与 resolver 分派。
- **识别门槛**：必须含快手复制/打开引导语（如“复制此条消息，打开【快手】查看商品详情”“打开快手查看商品”等受支持变体）；普通文本中仅提到“快手”不会被当作商品。

### 25.2 后端实现与解析规则

新增 `shareimport/service/KuaishouPlainTextShareParser.java`（`@Component`，纯本地、无 I/O）：

1. 将输入所有连续空白折叠为单个空格并 `strip()`；空值直接返回 `Optional.empty()`。
2. 用 `CALL_TO_ACTION` 正则匹配复制引导语并记录其起点；匹配不到则不认为这是快手纯文字商品分享，返回空，让 `ShareImportService` 继续按 URL 分享或无效输入处理。
3. 在引导语之前找首个 `￥`/`¥` 金额（允许千分位逗号、1–2 位小数）：存在则 `price = BigDecimal(amount)`，标题为金额前文本，营销文案为金额后到引导语前文本；若金额解析异常则 `price=null` 并加警告。若没有金额，则在引导语前查找卖家文案起点（`好物推荐|已售…|…%好评|手慢无`）来切分标题与营销文案；都找不到时整段引导语前文本作为标题，并提示补充价格。
4. 标题为空白则返回空；标题按 Unicode code point 截断到 255，描述截断到 2000。`warnings` 如实说明截断、缺价、文案指标未经平台复核、没有素材/未生成 Goods、缺失编号/SKU/库存/类目/规格等。
5. 构造与通用分享结果相同的 `HotLinkProduct`：`platform=KUAISHOU`、`platformLabel=快手小店`、`provider=快手纯文字分享`、`dataSource=快手纯文字分享（本地解析，未访问外部链接）`、`sourceUrl=""`、`externalId=""`、`mainImageUrl=null`、`detailImages=[]`、`videoUrls=[]`、`goodsFolder=null`、`assets=[]`。`attributes` 始终含 `分享来源=快手纯文字分享`，存在时追加 `销量提示`（如 `已售300+`，去空格）与 `好评率`（如 `100%`）。`description` 为卖家文案。

`ShareImportService` 的构造器注入该解析器（隔离单测保留便捷构造器）；`resolve(String)` 在私有卡片守卫之后、`HotProductLinkService.extractUrl(text)` 之前调用。命中即 `ShareImportResponse.resolved("KUAISHOU", SERVICE_MESSAGE, product)`，状态 `RESOLVED`、`success=true`、`nextAction=REVIEW_AND_SAVE`；不会调用任何 `ShareLinkResolver`，因此零外网、零 Goods 下载。未命中则完全沿用 v0.17.0 的 URL 提取、平台限定、域名/端口/userinfo 校验与 resolver 路径。HTTP 契约、权限 `product:write`、请求字段和状态枚举均不变；无新配置项、无数据库迁移。

### 25.3 前端适配

- `WechatShareImportDialog.vue` 用 `dataSource.includes('纯文字分享')` 区分纯文字结果：弹窗说明同时写“快手纯文字在服务端本地提取……”与“公开链接才访问网页”，加入“快手纯文字本地解析 / 公开链接才访问网页 / 不读取微信聊天记录 / 不自动访问剪贴板 / 私有小程序卡片不发起外网请求”的说明标签与输入提示。
- 纯文字结果卡显示“已识别分享文案”标识、来源平台“快手小店（纯文字本地解析）”、文案信息（销量/好评提示）、图片/视频 0、无 Goods 说明和免责声明；不显示假预览。`plainTextShare` 结果不会渲染口令；接口响应本身也不含口令。
- 点击「应用到新建商品表单」复用现有字段映射：带入标题/上架名称、参考价与文案属性（`分享来源`、`销量提示`、`好评率`），图片/视频留空，Goods 字段为 0；成功后提示核对并补充素材/SKU/库存/规格。纯文字结果在**编辑已有商品**时禁用应用，避免覆盖已有宣传素材；后端响应/接口不变。`ProductsView.vue` 的候选映射同样对纯文字结果做该编辑守卫。

### 25.4 测试与验收

- 新增 `KuaishouPlainTextShareParserTest`（5 例）：真实纯文字样例无 URL 时识别；间隔/复制文案变体、缺价保持为空；千分位价格与“打开快手查看商品”；普通提及快手不误报；`ShareImportService` 纯文字本地路由、零 resolver 调用、响应不含口令。
- 全量 `mvn -B test`：**77 tests / 20 类，0 failures/errors/skipped，BUILD SUCCESS**（`logs/verification/backend-ks-plain-text-test.log`）。最终 `mvn -B -DskipTests package` 生成 `backend/target/product-warehouse-backend-0.17.1.jar`（69,247,234 字节，SHA-256 `3f66b2a6b4bbf0d5a41d8bbb11d3fc37c9e4ab24827d763e6f4566ddaeccaf29`）。带测试的重复打包在最终一次运行中因当时内存压力出现 Surefire fork 异常退出（不是断言失败），此前同一源码已通过全量测试，随后只跳过重复测试打包。
- 前端 `pnpm run build`：**1759 modules / 7.15 s，exit 0**（`logs/verification/frontend-v0171-build.log`），仅既有 chunk 体积提示。版本声明/界面版本统一 `0.17.1`。
- 默认运行实例（`http://127.0.0.1:5173`，后端 v0.17.1）上的 Edge headless UI 验收 **4 / 4、browserErrors=0**：说明文案、真实样例本地解析（标题、¥7.58、已售300+、100%好评）、不展示占位口令且 0 图片/视频/Goods 资产、应用到新建表单字段正确且未保存/发布。脚本 `logs/verification/e2e-v017/ui-v0171-plaintext.mjs`、结果 `ui-v0171-plaintext-result.json`、日志 `logs/verification/ui-v0171-plaintext.log`；截图 `docs/screenshots/v0.17.1-ks-plaintext-result.png`、`v0.17.1-ks-plaintext-form.png`。
- 默认后端 `POST /api/share-import/resolve` 实测日志 `logs/verification/ks-plain-text-live-api.log`：`code=0, success=true, status=RESOLVED, platform=KUAISHOU`，价格 7.58，`rawLeaked=false`（占位口令未回显），`sourceUrl=""`、`assets=[]`、无 Goods 目录。
- Windows 安装包：`scripts/build-installer.ps1` exit 0 重新构建 `dist/installer/ProductWarehouse-Setup-0.17.1.exe`，**118,758,750 字节（113.3 MiB）**，SHA-256 `4286a2460aade0ed34c54e94077f12f74006bd5c69b7e78e2693e76024040246`；manifest 与 `.sha256` 重新生成并一致，日志 `logs/verification/installer-v0171-build.log`。v0.17.1 只验证打包与哈希，**未重复整轮安装/覆盖/卸载实机验收**；v0.17.0 的完整安装验收与边界见 [VERIFICATION_v0.17.0.md](./VERIFICATION_v0.17.0.md) / [INSTALLER.md](./INSTALLER.md)。

### 25.5 未验证边界与演进

- 纯文字解析的结果是**卖家文案自述**，不访问平台、不复核销量/好评，也不能证明标题与当前商品完全一致；界面与 `warnings` 明确要求人工核对。拿不到商品编号/店铺/SKU/库存/类目/平台规格/图片/视频，不自动补造。
- 仅支持受支持的快手复制引导语与金额/指标书写变体；文案格式变化或缺少引导语时不猜测，会回退为原 URL/无效输入路径。若未来需要官方可信字段，应由有资质的官方接口（店铺授权或分销授权）增强，不能通过抓包、口令解码或自动化读取微信小程序。
- 仍优先拒绝私有小程序卡片；不改动 v0.17.0 的公开链接 resolver 与 Goods 下载逻辑。后续扩展平台时继续遵循 `ShareLinkResolver` SPI 或独立本地 parser，不把平台规则散落到控制器/前端 store。
- 当前证据以 [VERIFICATION.md](./VERIFICATION.md)（v0.17.1）为准；v0.17.0 的完整报告归档为 [VERIFICATION_v0.17.0.md](./VERIFICATION_v0.17.0.md)。

## 26. v0.18.0：微信快手小程序窗口读取插件（Windows 桌面）

### 26.1 可行性结论与边界

2026-12-26 在真实微信桌面环境验证：微信「文件传输助手」收到并点击快手商品卡片后，微信由 WMPF 宿主 `WeChatAppEx.exe` 打开独立窗口「快手短视频」，页面加载到「商品详情」。该窗口的 UI Automation 树暴露了 77 个 `ControlType.Text` 节点，包含标题、券后参考价（¥7.58 起）、店铺「锤子龘犇」、已售332件、近30天好评率100%、4款可选、10张轮播、卖点、服务保障、发货地、商品参数等。读取无需截屏 OCR、无需微信数据库、无需剪贴板，也不需要向微信发送任何输入。完整可行性记录与实测截图见 [WECHAT_KUAISHOU_WINDOW_PLUGIN.md](./WECHAT_KUAISHOU_WINDOW_PLUGIN.md)。

**能力范围**：仅在后端所在的**同一台 Windows 桌面**、已登录微信且小程序窗口已打开时有效；用户在 WMS 点击「读取已打开的快手商品」手动触发。仅读取当前窗口的文本控件值，不自动监听「文件传输助手」消息、不自动点击卡片、不发网络请求、不写数据库/Goods、不生成 SKU/库存/图片/视频。默认配置关闭（`APP_WECHAT_CAPTURE_ENABLED=false`）；本地开发 `.env` 与安装版首次生成 `.env` 开启，共享/无头服务器应关闭。

### 26.2 模块与调用链

```text
WechatShareImportDialog.vue（方式二 · 读取微信里已打开的快手商品小程序）
  └─ POST /api/share-import/window/kuaishou（product:write，无请求体）
       └─ ShareImportController.captureKuaishouWindow()
            └─ WechatKuaishouWindowCaptureService.captureKuaishou()
                 ├─ AppProperties.WechatCapture 开关/助手路径/窗口标题/进程名/超时/节点上限
                 ├─ ProcessBuilder: powershell.exe -NoLogo -NoProfile -NonInteractive -ExecutionPolicy Bypass
                 │    -File tools/wechat-kuaishou-reader/read-kuaishou-window.ps1 -OutputPath <tmp.json>
                 │    -WindowTitle 快手短视频 -ProcessName WeChatAppEx -MaxTextNodes 5000
                 ├─ 助手（UIAutomationClient）→ 顶层 WeChatAppEx 窗口 → 后代 ControlType.Text 节点 → JSON texts[]
                 ├─ KuaishouWindowCaptureParser.parse(texts) → Optional<HotLinkProduct>
                 └─ ShareImportResponse（status/success/platform/message/retryable/nextAction/product）
```

- **`WechatKuaishouWindowCaptureService`**：检查 Windows/启用/助手存在；在 `user.dir/tools/...` 或 `user.dir/../tools/...` 查找助手（可用 `APP_WECHAT_CAPTURE_SCRIPT` 覆盖）；在临时目录写助手 JSON 与进程日志（不写项目/数据库），20 秒默认超时，强制销毁后清理；成功 JSON 的 `texts` 交给解析器；不把原始文本/进程日志回显给前端或写入日志（仅记录文本节点数、耗时、错误码）。异常输出结构化领域状态，不抛堆栈给前端。
- **新增状态**：`CAPTURE_DISABLED`（未启用/非 Windows/无助手）、`CAPTURE_WINDOW_NOT_FOUND`（没有 WeChatAppEx 的「快手短视频」窗口）、`CAPTURE_PAGE_NOT_RECOGNIZED`（窗口有文本但无商品标题/购买区域）、`CAPTURE_FAILED`（助手超时/退出异常/JSON 无效）。均为 HTTP 200 的 `ShareImportResponse` 领域结果，携带 retryable/nextAction 与可操作中文提示。无新数据库表/迁移，不开新外部网络通道。
- **`KuaishouWindowCaptureParser`**：纯本地解析（可单测）。规范化 UIA 文本（去 U+FFFC/零宽字符、压空白）；要求有「商品详情」及购买区域（立即购买/加入购物车/立即抢购/进店/已售罄）；标题选取商品评价/店铺体验之前经长度、中文与噪声正则过滤的最长者，避免买家评价冒充；从拼接串/按行文本提取 `[¥￥]` 金额与价格类型（券后/到手/活动/秒杀/拼团等）、已优惠、已售、近30天好评率、逛过、店铺销量、N款可选、N张轮播（`a/b` 的 b）；收集服务保障、发货时效/发货地/包邮/货期；在「店铺体验」前取店铺名、后取评分；标题后到履约块之间取卖家短卖点；最后一段「商品详情」后成对文本解析商品参数。所有缺失字段不生成；警示明确券后价/未复核/无素材/未结构化 SKU/无编号链接。
- **返回 `HotLinkProduct`**：`platform=KUAISHOU`、`platformLabel=快手小店`、`provider=微信小程序窗口读取`、`dataSource=微信小程序窗口读取（快手短视频，本地 UI Automation）`；`title/listingTitle`、`shopName`、`description`（卖家卖点换行拼接）、`price`（页面参考价）、`attributes`（分享来源、价格类型/已优惠/已售/好评/热度/店铺信息/服务保障/发货/商品参数对象/卖点等，JSONB 可容纳）、`warnings`；`sourceUrl/externalId` 为空串、`mainImageUrl=null`、图片/视频/素材/Goods 为空。不把该来源加入可发布 `PlatformType` 扩展；`platform=KUAISHOU` 只是采集来源提示。
- **前端复用**：`WechatShareImportDialog.vue` 新增方式二卡片与按钮，`capturing` 与 `loading` 互斥；成功结果用 `windowCapture`（`dataSource` 含“小程序窗口”）区分结果卡：徽标“已读取小程序窗口”、来源“快手小店（微信小程序窗口读取）”、页面轮播数/页面数据（已售+好评率）、卖点为描述、警示全部显示；图片/视频计数不显示 0 张假象而显示“页面轮播 N 张，未抓取文件”。`ProductsView.vue` 的 `applyOfficialLink` 把窗口候选视为本地文本草稿：新建带入标题/上架名称/描述/属性与价格，编辑时拒绝（防止清空已有素材）；不推断上架平台，不自动保存/发布。
- **Windows 助手**：`tools/wechat-kuaishou-reader/read-kuaishou-window.ps1`，仅系统自带 UIAutomationClient/UIAutomationTypes；查找 `ControlType.Window` 且进程 `WeChatAppEx`、标题匹配、边界有效的顶层窗口；优先非离屏最大窗口；收集全部 `ControlType.Text` 的 `.Current.Name`；输出 UTF-8 无 BOM JSON（ok/code/windowTitle/processName/processId/width/height/capturedAt/textCount/nodeCount/texts）。找不到窗口返回 `WINDOW_NOT_FOUND`。不发送输入、不读 Document 原值、不截图、不联网。
- **安装/开发路径**：开发后端工作目录为 `backend/`，助手位于 `../tools/wechat-kuaishou-reader/`；安装版后端工作目录为 `app/`，`scripts/build-installer.ps1` 已将助手复制到 `app/tools/wechat-kuaishou-reader/`；安装版 `.env` 生成模板增加 `APP_WECHAT_CAPTURE_ENABLED=true`。可选环境变量见 §26.4。配置默认关闭以避免在服务器/共享节点启用桌面读取；根 `.env.example` 与本地 `.env` 已含开关说明。

### 26.3 测试、验收与边界

- **后端全量**：`mvn -B test` **83 tests / 22 类，0 failures / 0 errors / 0 skipped，BUILD SUCCESS**（`logs/verification/backend-ks-window-capture-test.log`，57.162 s）。新增 `KuaishouWindowCaptureParserTest` 5 例（真实 77 文本节点夹具、非商品/无标题拒绝、千分位人民币、缺价警告、评价不冒充标题）与 `WechatKuaishouWindowCaptureServiceTest` 1 例（默认关闭不启进程）。测试夹具 `backend/src/test/resources/shareimport/kuaishou-window-live.json` 来自真实窗口读取，含公共商品信息、无聊天数据。
- **最终后端产物**：`mvn -B -DskipTests package` 于 18:38:37 生成 `backend/target/product-warehouse-backend-0.18.0.jar`，69,266,060 字节，SHA-256 `18fbd6bd6d2d6e8c750a68313b9f3bb3a9999b5857c72e031b243a6b52da2b64`。
- **前端**：`pnpm run build` exit 0，1759 modules，7.47 s（`logs/verification/frontend-ks-window-capture-build.log`）；新增状态在 TS 联合类型/提示映射完整，`apiList.ts` 增加端点条目（61 端点）。
- **真实接口实测**：`logs/verification/ks-window-capture-live-api.json`：HTTP 200，`status=RESOLVED`，`success=true`，标题正确，`price=7.58`，`shopName=锤子龘犇`，20 个 attributes、5 条 warnings，耗时约 0.7 s；助手原始 JSON `logs/verification/ks-window-capture-uia-live.json` 为 `ok=true, textCount=77`。复跑脚本 `logs/verification/ks-window-capture-live-api.mjs`。
- **真实 UI E2E**：`logs/verification/e2e-v018/ui-v018-ks-window.mjs` 对默认 v0.18.0 实例（独立临时 Edge headless profile，不改用户浏览器）**4 / 4 checks、browserErrors=0**：入口说明；点击真实读取成功，断言标题/¥7.58/店铺/已售332件/好评率100%/页面轮播10张未抓取/警告/按钮；应用后表单带入标题/上架名称/价格 7.58/卖点/JSON 属性含店铺与主材质等，图片/视频/Goods 为空且未保存或发布；原 v0.17.1 纯文字 E2E 复跑 **4 / 4**。证据 `logs/verification/e2e-v018/ui-v018-ks-window-result.json` 与 `ui-v018-ks-window.log`，界面截图 `docs/screenshots/v0.18.0-ks-window-result.png`、`v0.18.0-ks-window-form.png`；微信证据 `v0.18.0-wechat-file-transfer-assistant.png`、`v0.18.0-wechat-ks-miniprogram.png`。
- **运行**：一键启动 v0.18.0 13 秒就绪（18:38:48→18:39:02，PID 19548/18980 在首次验收时）；`runtime-v018-smoke.json` 11 项全通过（health UP、version 0.18.0、front 200、登录、商品/店铺读取、纯文字 RESOLVED、私有卡片 NEEDS_PUBLIC_LINK）。
- **安装包**：`scripts/build-installer.ps1` exit 0，`dist/installer/ProductWarehouse-Setup-0.18.0.exe` **118,773,042 字节（113.3 MiB）**，SHA-256 `9445bfb54e1fc01ab7e27320608cf823093ef23b69096bc38e58d62fa9ea10ca`，manifest 与 `.sha256` 一致；日志 `installer-v018-build.log`。v0.18.0 **只验证打包/哈希/清单与助手被脚手架断言**，未重复整轮安装/覆盖/卸载实机验收；安装版内实际调用 UIA 助手也未实机验收。v0.17.0 的完整安装记录见旧报告。
- **未验证边界**：本机特定微信/WMPF 版本与页面；其他 Windows 版本、微信版本、不同语言或缩放/多屏环境未测；窗口最小化/关闭/未加载完可能失败。仅「快手短视频」窗口、仅当前商品详情可见文本；不保证任意快手页面、任意小程序或网页卡片；不自动监听/点击。字段交易类指标（价格、销量、好评、发货时效）为页面文案，未经官方复核；没有 SKU/库存/图/编号/链接，需要人工补全。不得通过伪造输入或抓包绕过微信，UI Automation 仅限本机已授权桌面。
- 当前完整证据以 [VERIFICATION.md](./VERIFICATION.md)（v0.18.0）为准；v0.17.1 归档 [VERIFICATION_v0.17.1.md](./VERIFICATION_v0.17.1.md)。

## 27. v0.19.0：窗口媒体抓取 — 主图 / 详情图 / 视频原文件

### 27.1 目标与数据来源

v0.18.0 只解析 UIA 文本，不含媒体地址。v0.19.0 在原有窗口读取流程中增加两段：**定位媒体 URL → 下载原文件到 Goods**，仍不调用快手商品 API、不读聊天数据库/剪贴板、不发送输入。

- **页面地址中的数字 ID**：UIA `Document` 控件的 `ValuePattern.Value` 是当前 H5 页面 URL（含分享票据）。helper 只在内存里验证 `https://app.kwaixiaodian.com/web/kwaishop-goods-detail-page-app` 路径，用正则取 `id` 与 `paramSellerId` 两个 6–24 位数字，输出 `pageProductId`/`pageSellerId`；**不返回/不记录完整 URL、shareToken 或其它 query**。`KuaishouWindowCaptureParser.parse(texts, pageProductId, pageSellerId)` 填入 `externalId` 与 `attributes["平台店铺ID"]`。
- **本机微信 WebView 缓存**：微信桌面版内置浏览器/XWeb 的磁盘缓存在 `%APPDATA%\Tencent\xwechat\radium\web\profiles\webview_<hash>\Cache\Cache_Data\`，其 `data_0..N` 块文件包含已缓存资源 URL。v0.19 用真实微信窗口首次打开快手商品时观察到的 `ITEM_IMAGE-<sellerId>-<hash>.jpg`、`ITEM_DETAIL_IMAGE-…`、`mediacloud/kwaishop-product-manage-video/video/…mp4` 地址模式定位媒体；该模式只作为本机 H5 已加载资源的索引，不带 Cookie 向任何接口查询。
- **实测规模**：当前 `sellerId=2122877456` 的缓存中 `ITEM_IMAGE` 9 个唯一 URL、`ITEM_DETAIL_IMAGE` 11 个唯一 URL、视频 1 个；页面文本 `1/10` 被用作校验：9 主图 + 1 视频 = 10 与轮播位一致；`SKU_IMAGE` 不用于角色。商品主图/详情图在页面角色上可能有相同图片字节（缓存 URL 不同），按 URL 角色分别保存。

### 27.2 后端模块与数据流

```text
WechatKuaishouWindowCaptureService.captureKuaishou()
  ├─ UIA helper → JSON: texts[77], pageProductId, pageSellerId（无票据）
  ├─ KuaishouWindowCaptureParser.parse(texts, pageProductId, pageSellerId)
  │     → HotLinkProduct 文本草稿（externalId=商品编号，attrs 含 平台店铺ID）
  └─ WechatKuaishouWindowMediaService.attach(product, pageProductId, pageSellerId)
        ├─ WechatWebViewCacheMediaLocator.locate(sellerId, expectedCarouselSlots)
        │     · resolve %APPDATA% .../webview_*/Cache/Cache_Data（或配置根）
        │     · 只读 data_*，每块 ≤64MB/总≤192MB；data_* 排序读
        │     · 仅 becukwai.com / ecukwai.com 后缀 + 固定商品媒体路径
        │     · 当前 sellerId 过滤；image 去 query 取原对象；video 规范为 ?ss=vps
        │     · 轮播位数防错配：数量超过 N 拒绝全部媒体；少于 N 用部分并 warning
        ├─ MediaRequest：ITEM_IMAGE→IMAGE/MAIN；ITEM_DETAIL_IMAGE→IMAGE/DETAIL；视频→VIDEO/VIDEO
        └─ GoodsMediaService.downloadWithRoles(product, requests)
              · 原 download(product) 保持；显式角色重载支持多张 MAIN
              · main-01..09、detail-01..11、video-01.mp4 写入 Goods/<标题片段_hash>/
              · 复用 SSRF/私网/重定向逐跳/大小/魔数/并发门限/清理旧生成文件/单飞
              → HotLinkProduct + assets[21] + goodsFolder + downloadWarnings
```

- **`WechatWebViewCacheMediaLocator`**（新增）：返回值 `LocatedMedia(mainImageUrls, detailImageUrls, videoUrls, warnings, cacheFilesScanned)`；无 seller/无缓存/无媒体/部分可读/超过轮播位/少于轮播位都有明确 warning。host 仅接受 `*.becukwai.com` / `*.ecukwai.com`；不返回签名视频变体（含 `?ss=vps:…`）、不返回其它缓存 URL；不写原始缓存到日志。`APP_WECHAT_CAPTURE_WEBVIEW_CACHE_ROOT` 可指定 `Cache_Data`、其父（含 `webview_*`）或显式根；默认自动取 `%APPDATA%` 下 profiles 最新修改优先遍历。
- **`WechatKuaishouWindowMediaService`**（新增）：图片合计上限 50、视频上限 5；把选中的主图/详情图/视频分别放入 `MediaRequest`；设置 `mainImageUrl`=首张主图原始 CDN URL（无 query）、`detailImages`=详情图原 URL 列表、`videoUrls`=视频地址（`?ss=vps`）；追加 `媒体来源` 属性；按 `app.goods.download-enabled` 决定是否下载；下载后保留 `assets`（本地 `/api/goods/files/...` URL、`sourceUrl` 原 CDN URL、size）、`goodsFolder`、`downloadWarnings`。下载失败/异常只 warning 不丢弃已解析文本。
- **`GoodsMediaService.downloadWithRoles(HotLinkProduct, List<MediaRequest>)`**（新增重载）：`MediaRequest(kind,role,url)` 仅允许 (IMAGE,MAIN|DETAIL) 或 (VIDEO,VIDEO)；内部映射 Pending 与原 `download(product)` 共享 `downloadInternal`/单飞/清理/下载逻辑。原 `download(product)` 的 `pendingMedia` 行为（单 MAIN + detailImages）不变。
- **`KuaishouWindowCaptureParser`**：v0.18 的 `parse(texts)` 保持兼容；新重载验证数字 ID 后设置 `externalId`/`平台店铺ID`；条目 `warnings` 不再包含无媒体/未抓取断言；修改为“已从当前页面地址解析出商品编号；页面文本未提供可直接分享的公开链接、类目或平台规格…”等。`READ_MESSAGE` 泛化为“补充缺失字段后保存”。
- **`WechatKuaishouWindowCaptureService`**：helper JSON 取 ID → parser → media attach；有素材时 `resolvedMessage` 返回“已从…保存 X 张图片、Y 个视频到 Goods/<folder>；…”；失败/无媒体仍 RESOLVED + warnings。
- **helper 更新**：`read-kuaishou-window.ps1` 增 `pageProductId`、`pageSellerId` 字段（只取数字 ID），仍纯 ASCII/只读 UIA。`AppProperties.WechatCapture.webviewCacheRoot`/`application.yml` `webview-cache-root` 新增可选配置；无新依赖/迁移，仍 61 端点。

### 27.3 前端与表单映射

- **`WechatShareImportDialog.vue`**：入口说明/标签更新为“主图 / 详情图 / 视频下载原文件”“缓存媒体按当前店铺校验，仅作草稿”；不再说“不下载图片/视频”。窗口结果 `assets.length>0` 时：`preview` 取首个 MAIN 本地图，字段显示 `20 张图片 · 1 个视频`，显示商品编号 `27285310105456`、`goodsFolder` 绿色块“素材已保存到 Goods/…”“已真实下载主图 9 张、详情图 11 张、视频 1 个”；只有无素材时才显示“页面轮播 N 张，未抓取文件”。warnings/免责声明注明文本字段来自 UIA、媒体来自微信 WebView 缓存/快手 CDN 原文件、缓存顺序、SKU 仍缺失。`localTextOnly` 对窗口结果仅在 assets 为空时成立，只有此时编辑态禁用。
- **`ProductsView.vue`**：`localNoMedia` = 纯文字 OR (窗口 && assets 空)；编辑有素材的窗口结果允许 `applyCandidateFields(candidate,true)`（沿用只更新素材，不覆盖 SKU 逻辑）；新建时 `localMain=images.find(role MAIN)`=`main-01.jpg`，`imagesText`=其余 19 张（main-02..09 + detail-01..11）的本地 URL，`promoVideoUrl`=`video-01.mp4`；`attributesText` 含 `平台店铺ID`、`媒体来源`、商品参数、榜单指标等。总图片数 20 符合通用图库上限 20；若未来媒体更多超限由既有表单/上限约束处理。
- **`apiList.ts`** 更新窗口接口媒体字段说明；`types.ts` 沿用 `HotLinkAsset`/`HotLinkProduct`（assets role 已含 MAIN/DETAIL/VIDEO，无需新 TS 字段）。版本 0.19.0。

### 27.4 验证摘要

- 全量 `mvn -B test`：**87 tests / 23 类**通过（45.7 s；新增 `WechatWebViewCacheMediaLocatorTest` 4 例）；首次内存压力失败已记录，停服务后重跑成功。最终 jar `69,282,922` 字节，SHA-256 `4a3c86655b5b4414223c3e94fc5fcdf2faebf2e909757f90eff1e8c066812e9d`。
- 真实接口 `POST /api/share-import/window/kuaishou`：HTTP 200/RESOLVED/**3,564 ms**/`externalId=27285310105456`/assets **21** (MAIN 9,DETAIL 11,VIDEO 1)/`goodsFolder` 非空/downloadWarnings=[]；video-01.mp4 9,530,263 B `ftypisom`；Goods 21 个文件与独立下载原对象 SHA-256 21/21 一致，总 13,798,738 B。证据 `logs/verification/ks-window-media-uia-live.json`、`ks-window-media-live-api.json`。
- 真实窗口 UI E2E `logs/verification/e2e-v019/ui-v019-ks-window-media.mjs`：**4 / 4、browserErrors=0**；截图 `docs/screenshots/v0.19.0-ks-window-result.png`（本地主图预览+20 张图片·1 个视频+Goods）与 `v0.19.0-ks-window-form.png`（主图/视频预览、图库 19 行映射）；未保存/发布。`ui-v0171-plaintext.log` 纯文字回归 4/4。
- 默认一键启动 v0.19.0 14 s（19:09:20→19:09:36，后端 PID 3204/前端 PID 2932），`runtime-v019-smoke.json` 11 项通过。
- 安装包 `ProductWarehouse-Setup-0.19.0.exe` **118,791,041 B**，SHA-256 `6ee71e15209bd42dfcd724984ef6e2159b4c19f5409db3778658ccdb943afda0`，manifest 一致；只构建/哈希核对，未重复整轮安装验收/安装版内媒体实跑。
- 未验证：其它微信/Windows 版本、缓存格式变化、同店铺多商品缓存混合（>轮播位拒绝）、缓存清理后、详情图未加载完、其它媒体 host/视频/多清晰度、CDN 防盗链/文件变更；SKU/库存/类目/品牌仍不提供。详见 [WECHAT_KUAISHOU_WINDOW_PLUGIN.md](./WECHAT_KUAISHOU_WINDOW_PLUGIN.md) 与 [VERIFICATION.md](./VERIFICATION.md)。当前记录以 [VERIFICATION.md](./VERIFICATION.md)（v0.19.0）为准；v0.18.0 归档 [VERIFICATION_v0.18.0.md](./VERIFICATION_v0.18.0.md)。

## 28. v0.20.0：下发商品复制本地 + 商品列表投影/聚合优化

### 28.1 下发只读关系不变，新增本人本地草稿

- 既有 `product_distribution` 仍是「授权可见关系」：不复制、不转移归属；接收人对下发商品仅可查看、发布、下架，`manageable=false / distributed=true`。上级下发来源仍显示在列表徽标与 `distributedByName`。本版没有取消/收回下发，也没有改动店铺下发。
- 接收人（或任何对可见商品有 `product:write` 的用户）可调用 `POST /api/products/{id}/copy-local`（无请求体，HTTP 200 / `code=0`，`ProductDetailResponse`）。这生成接收人自己的本地 `DRAFT` 副本，副本随即可通过既有 `PUT /api/products/{id}` 编辑；源商品仍只读、原归属和下发关系不变。
- 可见性：`DataScope` 汇报链范围，或 `product_distribution(productId,currentUser)`；否则统一 404。`ARCHIVED` 源返回 400 `已归档商品不能复制为本地商品`；未认证 401；缺 `product:write` 403（既有安全链）。`MEMBER` 有 `product:write` 但无 `product:delete`：可改副本，不可删；上线按钮只在「上级下发」行、未归档且 `product:write` 时显示，API 对任何可见未归档商品都可复制。

### 28.2 复制内容、隔离与微信同步边界

- 新商品身份：`nextProductNo()` 新编号、`ownerId=currentUser.id()`、`orgId=currentUser.orgId()`、`status=DRAFT`；新 SKU 行保留 `skuCode/name/price/stock/attributes`，主键重生成。
- 内容字段：`title/listingTitle/listingQuantity/subtitle/categoryName/brand/description/stockCode/mainImageUrl/promoVideoUrl/images/attributes/platformSpecs/listingPlatform/sourcePlatform/sourceProductId/wechatInfo`（仅可见键，过滤 `sourceWechatInfo` 中 `_` 开头内部上传/复用缓存）。`networkUid/origin*/received*` 不在新副本中带值；不生成网络导入记录。
- **不复制**：`product_distribution`、`publish_task`、`product_listing`、`wechat_sync_job`；**不调用** `syncWechatOnSave`。副本保存后的后续显式 `PUT` 仍按进入 `syncWechatOnSave` 的既有逻辑（异步默认入队/同步模式直接调用）；默认库有既有微信凭据，因此“复制动作”不等于“之后保存永不联网”。默认库未被本轮 E2E 写入，E2E 在无微信凭据测试库运行。
- 媒体是 URL 引用：不复制/转码 Goods 文件，不重复磁盘占用；编辑副本只更新副本行字段，源行不回写。删除副本（有 `product:delete` 的角色）不回写源；副本不跟随源变化，也不合并回原商品。

### 28.3 模块与代码位置

- `product/api/ProductController.copyLocal` → `product/service/ProductService.copyLocal`：读取源（`productRepository.findById`）、可见性/归档校验、新建 Product 并复制内容/SKU、`saveAndFlush`；返回 `detailFor(saved, scope, Map.of(), user.id())`（用于新副本详情显示名只查本人/组织）。
- `product/repository/ProductSummaryView`（接口投影）：列表仅选择摘要 16 列：id、productNo、title、listingTitle、listingQuantity、stockCode、categoryName、brand、mainImageUrl、promoVideoUrl、status、listingPlatform、ownerId、orgId、createdAt、updatedAt。不加载 description(TEXT)、images/attributes/platformSpecs/wechatInfo、subtitle、source*、network*、version。
- `product/dto/ProductSkuStats` + `product/repository/ProductSkuRepository.summarizeByProductIds`：对当前页商品 ID `GROUP BY` 一条聚合：`count(s)`、`min(price)`、`max(price)`、`sum(stock)`，替代 `@BatchSize` 装载整行 SKU 实体/attributes；无 SKU 行时回退 skuCount=0、价格 null、stock=0。
- `ProductService.list`：`productRepository.findBy(spec, query -> query.sortBy(Sort DESC id).as(ProductSummaryView.class).page(PageRequest.of(page,size)))`；`visibleProductsSpec` 在非 ALL 数据范围将下发可见性作为 `exists/in subquery (select d.productId from ProductDistribution d where d.toUserId=viewer)` 的 OR 条件，不再预取所有已下发 ID 拼 IN；`assignmentsFor(userId, pageIds)` 仅查本页 ID 的下发记录（`findByToUserIdAndProductIdInOrderByIdDesc`）；`userNames/orgNames` 只按本页 owner/fromUserId/orgId 的集合查询（新增 `DirectoryService.userDisplayNamesByIds/orgNamesByIds` 与仓库 `findDisplayNamesByIds/findOrgNamesByIds`）。`get/create/update` 的 detail 名称也按需查，不再每次加载全部用户/组织。

### 28.4 前端、API List 与版本

- `frontend/src/api/product.ts`：`productApi.copyLocal(id)` → `POST /products/{id}/copy-local`；返回 `ProductDetail`。
- `ProductsView.vue`：`copyingId` 与 `editLoadingId` 互斥/loading；`handleCopyLocal(row)` 调 `ElMessageBox.confirm('复制为本地商品', ...)`，确认文案说明复制内容/SKU/媒体 URL、原商品与下发关系不变、不复制发布/上架与同步状态；成功 toast `已复制为本地草稿 <productNo>，现在可修改并保存` → `await load()` → `await openEdit(copied)` 自动进入编辑弹窗。`openEdit` 入参收窄为 `Pick<ProductSummary,'id'>`，原只读提示原文「由…下发 · 可查看 / 发布」保留（不因列宽截断）。下发弹窗说明更新：“可复制本地生成自己的新草稿，原商品不变”。`apiList.ts` 新增端点条目、说明与响应；API 计数 62。
- 版本：pom/application.yml/Dockerfile jar 名/package.json/MainLayout/LoginView/SetupView → 0.20.0。无新迁移（V1–V9）、无新依赖。

### 28.5 验证摘要与边界

- 最终 `mvn -B test`：**90 tests / 25 类，0 failures / 0 errors / 0 skipped，59.238 s**；新增 `ProductLocalCopyIntegrationTest` 2 例与 `ProductListEfficiencyTest` 1 例。前端构建 exit 0：1759 modules，7.49 s；仅既有 chunk 警告。默认一键启动 14 秒（19:55:24→19:55:39，后端 PID 10784/前端 PID 1792），`runtime-v020-smoke.json` 8/8；纯文字 UI 回归 4/4。
- 隔离测试库真实浏览器 E2E `logs/verification/e2e-v020/ui-v020-local-copy.mjs`：**7 / 7 checks，browserErrors=0**；流程：下发行只读 → 确认复制 → 自动编辑表单带入标题/上架名/2 SKU 价格属性/微信字段 → 副本归 member/DRAFT/manageable=true/distributed=false → UI 改标题保存 → 源版本 0/标题/价格不变 → admin 清理副本/源、测试库无残留。截图 `docs/screenshots/v0.20.0-local-copy-entry.png`、`v0.20.0-local-copy-edit.png`、`v0.20.0-local-copy-edited.png`。
- 列表夹具：60 个重商品（每件 20 SKU、6000 字符描述、20 图 URL、60 属性、40 微信字段、3 平台规格），`size=50` 三回合：优化前 65.4–79.4ms/entity 1068/collection 52/statements 9；优化后 39.7–47.6ms/entity 18/collection 2/statements 9/queryExec 7（聚合查询替换实体装载）；响应 34,448 B 和摘要值一致。**只此夹具，不宣称生产 P95/吞吐/前端堆。**
- 最终 jar `product-warehouse-backend-0.20.0.jar` 69,288,612 B，SHA-256 `068b90334926b4492075b23607c4001aa2a301a56f3ca22f2be2e7a74dc02fb1`；安装包 `ProductWarehouse-Setup-0.20.0.exe` 118,792,538 B，SHA-256 `f0aca4a7ce2c728a6fc5d5d842e7cac0e1c881304a19263947da1b2c9c751b21`，manifest/.sha256/ProductVersion 一致；**未重复安装/卸载/安装版内功能验收**。
- 未验证/边界：副本不联动源、不合并回写；媒体共用引用不复制文件；复制后显式保存副本可触发既有微信同步（E2E 在无凭据测试库）；`MEMBER` 无删除权限；性能单机合成数据非并发压测；未做前端按需拆包/堆测量；真实微信窗口媒体 E2E 本轮未重跑（未改插件）；默认库只读 smoke。详见 [VERIFICATION.md](./VERIFICATION.md) §5。

## 29. v0.21.0：单管理员基线、去快捷登录、用户增改删与使用说明/mdview

### 29.1 登录页与默认账号

- `frontend/src/views/LoginView.vue` 删除 `DemoAccount`、`DEMO_PASSWORD`、`demoAccounts` 六项数组、`quickLogin()` 和本地 `.demo-block` 演示账号卡片；`form.username/password` 初始为空（无预填）；副标题改为提示初始管理员 admin。PW-LAN 的 `.network-accounts` 块改为 `v-if="networkMode"`，只有在网络启用且已初始化时显示原有「网络账号 · 点击填入」列表（仅填登录名，不填密码、不自动登录）。
- 后端 `DemoDataInitializer`：`ADMIN_PASSWORD="123456"`；`AppProperties.seedDemoTeam=false` 默认（`app.seed-demo-team` env，默认 false；`application-test.yml` 设为 true 保留旧 90 例测试用的六账号夹具）。`seedSingleAdmin()` 创建 1 个总部、15 权限、4 角色、admin（BCrypt），不创建演示店铺/商品/下发；`seedLegacyTeamDemo()` 保留旧演示 seed（仅供测试/追溯）。
- 已有库的 `consolidateLegacyDemoAccounts()`：仅在非管理员用户名集合**恰好**为旧五项 `{supervisor, leader, leader2, member, member2}` 时执行（JdbcTemplate）：`product`/`shop`/`publish_task` 的 owner_id、org_id 改为 admin 的 id/org；涉及旧账号的 `product_distribution`/`shop_distribution` 删除；其直接下级 `parent_id` 暂挂 admin；删除五个旧用户（`sys_user_role` 由数据库级联、`network_account.local_user_id` FK CASCADE）；admin 置 ACTIVE、密码重编码为 `123456`。非该精确集合仅 log、不清理，避免误删管理员新建账号。默认库从 6 人升级到 1 人时商品 5、店铺 4、listing1、jobs3 保留；升级前备份 `.dump` shasum 与验证见 [VERIFICATION.md](./VERIFICATION.md) §4.2。该逻辑只在 `app.seed-demo=true`、非网络模式、`seedDemoTeam=false` 时启用，后续可改用专用管理流程。

### 29.2 用户修改/删除 API 与权限边界

- `PUT /api/users/{id}`（`user:manage`，单机）`UpdateUserRequest(displayName @NotBlank @Size60, password 可选 ^$|8-64字母数字)` → `UserService.update`：可改 displayName、可选 BCrypt 重编码 password；**不改** username/roles/parentId/orgId。不能改自己（409 `不能修改当前登录账号`）或 ADMIN（403 `管理员账号受保护，不能修改或删除`）；不在数据范围 404。密码重置后旧密码立即失效（旧 JWT 无黑名单，到期前仍可能有效）。
- `DELETE /api/users/{id}`（`user:manage`，单机）→ `UserService.delete`：不可删自己/ADMIN；依次检查下级账号（countByParentId）、商品（ProductRepository.countByOwnerId）、店铺（ShopRepository.countByOwnerId）、发布任务（PublishTaskRepository.countByOwnerId）>0 → 409 列出数量/原因，**不删除/不转移任何业务资产**；通过后删除该成员作为 from/to 的 `product_distribution`/`shop_distribution` 记录，再删 `sys_user`（角色关联级联）。网络模式两个端点返回 400，由网络目录管理。
- 权限沿用 RBAC：ADMIN/SUPERVISOR/TEAM_LEAD 有 `user:manage`，MEMBER 无（403）；数据范围仍按汇报链，不能操作不可见成员（404）。角色/直属上级未提供变更接口，保持逐级开户模型。
- 新增仓储派生方法：`SysUserRepository.countByParentId`、`ProductRepository.countByOwnerId`、`ShopRepository.countByOwnerId`、`PublishTaskRepository.countByOwnerId`、`ProductDistributionRepository.deleteByFromUserIdOrToUserId`、`ShopDistributionRepository.deleteByFromUserIdOrToUserId`；`UserService` 增加 Product/Shop/PublishTask/Distribution 仓储依赖，`UpdateUserRequest.java` 新增。
- 前端：`api/types.ts UpdateUserPayload`、`api/user.ts update/remove`；`UsersView.vue` `networkMode`、`editVisible/editing/editingUser/editForm/deletingId`、`canEditRow`、`openEditUser/submitEditUser/deleteUser`；编辑弹窗只读登录用户名/上级，可改姓名、可选新密码+确认（同密码策略/校验）；删除二次确认说明不可恢复及依赖阻止；操作列 112→204、`.row-actions` 样式；底部说明同步。原有启停 PATCH 不变。`apiList.ts` 增 PUT/DELETE `/api/users/{id}`，登录示例密码改为 `123456`，组织树/API 说明更新。端点总数 64、无迁移 V1–V9。

### 29.3 使用说明与 mdview 旁置交付

- 新增 `docs/USER_GUIDE.md`：登录与单管理员；店铺管理（增/改/删/下发）；商品仓库（增/改/删/复制本地/发布/同步/其他入口）；人员管理（增/改/删/启停）；微信小店 API（系统不签发密钥；按微信官方文档「服务市场→经营工具→自研」获取 AppID/AppSecret；填凭据→检测 stable_token→保存→API 已接入；force_refresh 限频/敏感字段边界）；安装包/说明/mdview；常见问题、数据备份、规则速查。同一内容复制到 `使用说明.md` 和 `dist/installer/产品仓库管理系统使用说明.md`。
- `dist/installer` 与主安装包同目录：`mdview-setup-2.0.45.exe`（mdview.cn 官网社区版，2,031,400 B，VersionInfo 2.0.45，SHA-256 `bc785a295c01640c4286a9c11cc11a54629e7d982bbac880459493b1d1533433`，NotSigned）＋`.sha256`＋`mdview-installer-source.json`；官方下载页公布值 `d797…0b0c7` 与下载字节不一致（页面仍写旧 v2.0.36 校验标题），来源文件如实记录；未运行/未安装；本机原有 mdview1.0.195 未升级。Defender 自定义扫描输出 found no threats。安装包/说明书/mdview 为旁置未纳入 NSIS；`build-installer.ps1` 未改。
- 版本文件统一 0.21.0；`installer/README-INSTALL.txt` 初始凭据/提示更新；README/ARCHITECTURE/API_LIST/INSTALLER/HANDOFF/PERFORMANCE 审计对应章节与验证报告更新；`VERIFICATION_v0.20.0.md` 归档。

### 29.4 验证摘要与未验证边界

- `mvn -B test`：**92 tests / 26 类，0 failures / 0 errors / 0 skipped，BUILD SUCCESS，Total time 01:02 min**（新增 `UserManagementIntegrationTest` 2 例）。最终 jar `product-warehouse-backend-0.21.0.jar` 69,293,837 B，SHA-256 `4f49195092fb39638ca24a304f2d48632e6734cc03e093faf2a1ac4487bc6727`；前端最终 1759 modules / 8.65s（`index-tzCHprP8.js`、`LoginView-M_U2fOF8.js`、`UsersView-DiB4N1op.js`）；仅既有 chunk warning。
- E2E `logs/verification/e2e-v021/ui-v021-admin-users.mjs`：**9 / 9，browserErrors=0**（登录页无快捷登录/空输入→admin/123456→唯一 admin 行→UI 新增主管→编辑姓名+重置密码旧401/新200→删除确认→恢复仅 admin）。最终默认实例：19:55:07→19:55:22（14s），后端 PID 2416 / 前端 1908；runtime-v021-smoke **8/8**（旧密码401/新密码200/users仅admin/5商品4店铺归管理员/dashboard）。空库种子、旧库归并、重启不误删新用户均实测（见 VERIFICATION §4.2）。
- 安装包 v0.21.0：118,794,680 B，SHA-256 `8277f8df13b73f854230d8c338c314af4a56a353d7956c138c25ff279db2d3c7`；manifest version0.21.0/stagedPayloadBytes226,412,884/builtAtUtc2026-12-27T03:54:45.8861419Z；仅构建/哈希/版本核对，**未重复安装/覆盖/卸载实机**；安装版内账号升级/用户 CRUD/mdview 未实跑。
- 边界：初始弱密码 123456 适合可信本机/内网，管理员页面不能自助改密；自动归并仅识别旧五账号精确集合；删除只允许无依赖成员，无转移 UI；密码重置不吊销已发 JWT；网络模式账号目录仅保留“填用户名”，无自动登录；用户 CRUD 仅单机；微信小店真实凭据/API 未线上联调；mdview 官网哈希不一致、未签名、未安装；未重跑 v0.20 复制本地 E2E/v0.19 真实窗口 E2E。详见 [VERIFICATION.md](./VERIFICATION.md) §5。
