# 微信快手小程序窗口读取插件（v0.19.0 基线；v0.25.5 重抓目录更新）

> **v0.25.5 当前抓取落盘口径（2027-01-02；保留下方 v0.19.0 实测历史原文）**：本插件角色感知的多素材下载每次读取都新建不可变快照 `Goods/<抓取日期YYYY-MM-DD>/<完整商品标题>/`；同一天再次抓同一商品（包括已抓过的旧版商品）保存到 `…/商品全称 (2)/`，继续 `(3)`…`(9999)`，不再清理覆盖旧文件。旧版 `Goods/<短标题_来源哈希>/` 历史目录继续可读、不迁移不删除；普通公开链接下载仍用旧布局。商品全称做 Windows 文件名安全清理并受单目录255 UTF-16单元上限约束，路径各段独立编码/解码后仍限定 Goods 根内。小程序抓取前端等待由30s延长到300s，结果卡/成功提示指向本次新快照；下方 v0.19.0 原始实测路径与数量只作历史证据，并非 v0.25.5 重抓结果。v0.25.5 本轮实际通过快照/并发单测9项和构建，未在真实微信窗口重新抓取验收，详见 [VERIFICATION.md](VERIFICATION.md) 顶部。

> **v0.21.0 现状**：本轮仍未修改本插件代码/接口/配置，以下说明与 v0.19.0 实测结果仍为当前插件基线（v0.21.0 全量后端 92 例包含窗口解析/缓存定位/服务单测；本轮真实微信窗口媒体 E2E 未重跑）。v0.21.0 的单管理员/去快捷登录/用户增改删与使用说明见 [VERIFICATION.md](VERIFICATION.md) 与 [USER_GUIDE.md](USER_GUIDE.md)。

> 目标：从微信「文件传输助手」打开快手商品小程序链接时，把仓库所需的信息与真实媒体抓取出来。v0.18.0 先完成窗口文本读取；**v0.19.0 增加主图、详情图、视频原文件下载**。旧版文档归档为 [WECHAT_KUAISHOU_WINDOW_PLUGIN_v0.18.0.md](WECHAT_KUAISHOU_WINDOW_PLUGIN_v0.18.0.md)。

## 1. 实测结论

**在当前 Windows 桌面版微信上可行**，链路是：

```text
微信「文件传输助手」真实快手商品卡片
  → 点击后在 WMPF（WeChatAppEx.exe）打开「快手短视频」窗口「商品详情」
  → ① UIA 读取窗口可见文本与 H5 Document 地址
        → 标题 / 券后价 / 店铺 / 已售 / 好评 / 款式数 / 卖点 / 发货 / 商品参数
        → 从页面地址只取数字 id=27285310105456、paramSellerId=2122877456（不保留/不回传 shareToken 等票据）
  → ② 读取本机微信 WebView 缓存块 data_* 中的 CDN URL
        → 按当前 sellerId + 页面轮播位数校验后，定位原始图片/视频地址
  → ③ 后端经既有 Goods 媒体管道下载（SSRF/重定向/大小/文件魔数校验）
        → 主图 9 张、详情图 11 张、MP4 视频 1 个，保存到 Goods/
  → WMS 结果卡预览并人工确认 → 应用到新建商品表单（主图/图库/宣传视频已填）→ 人工补全 SKU/库存后保存
```

本次真实样例结果：

| 项目 | 实测结果 |
| --- | --- |
| 页面 | 「商品详情」，`1/10` 轮播，`4款可选`，`券后 ¥7.58 起`，`已优惠2元` |
| 标题 | 冬季时尚老人加绒奶奶加厚保暖女士针织毛线帽妈妈中老年帽子 |
| 商品编号 / 店铺 | `externalId=27285310105456`（从页面地址的 `id` 参数取得）；店铺「锤子龘犇」；`平台店铺ID=2122877456` |
| 已售 / 好评 | 第一次读取 `已售332件`，重新加载后 `已售336件`（页面动态文案）；近30天好评率100%；页面数据以每次实际读取为准 |
| 文本属性 | 价格类型/已优惠/已售/好评率/浏览热度/店铺销量/可选款式/页面图片数/服务保障/发货时效/发货地/运费/货期状态/店铺体验/客服表现/商品参数（5项）/卖点 等 |
| **主图** | **9 张**，`role=MAIN`，文件名 `main-01..09`（原 CDN `.jpg` 原对象，未转码） |
| **详情图** | **11 张**，`role=DETAIL`，文件名 `detail-01..11` |
| **视频** | **1 个**，`role=VIDEO`，`video-01.mp4`，**9,530,263 字节**，`video/mp4`，可被表单视频预览播放 |
| 原始文件保存 | `Goods/<标题>_e3b0c44298/` 下共 21 个真实文件；接口 `assets[]` 给出本地 URL；`goodsFolder` 非空；无 `downloadWarnings` |
| 页面轮播对应 | 页面显示 10 个轮播位：缓存中 `ITEM_IMAGE` 9 张 + 1 个视频 = 10，校验一致；`ITEM_DETAIL_IMAGE` 11 张。主图与详情图 URL 可能有相同图片内容，本插件按页面角色分别保存，不做裁剪/去重 |
| 仍缺失字段 | 具体 SKU 规格/条码/各款库存/各款价格、品牌、标准类目、平台规格、可直接分享的公开链接；不补造 SKU，不自动保存或发布 |

媒体证据：文件真实字节（非截图）保存于 Goods；测试时 `main-05.png` 与 `detail-04.png` 的 URL 后缀是 `.jpg`，但 CDN 返回的字节魔数是 PNG，Goods 按实际魔数保存为 `.png`，**字节原样未重编码**。示例商品由「文件传输助手」18:27 的真实卡片打开，截图见 [文件传输助手卡片](screenshots/v0.18.0-wechat-file-transfer-assistant.png) 与 [快手短视频商品详情](screenshots/v0.18.0-wechat-ks-miniprogram.png)。v0.19.0 界面见 [带媒体的结果卡](screenshots/v0.19.0-ks-window-result.png)、[带入主图/视频的新建表单](screenshots/v0.19.0-ks-window-form.png)。

## 2. 实现

### 2.1 窗口文本与数字标识（UIAutomation）

`tools/wechat-kuaishou-reader/read-kuaishou-window.ps1`（纯 ASCII，Windows PowerShell 5.1 + 系统 UIAutomationClient/UIAutomationTypes）：

- 筛选 `WeChatAppEx` 进程、标题匹配「快手短视频」、边界有效的顶层窗口；优先非离屏最大窗口。
- 收集后代所有 `ControlType.Text` 的 `.Current.Name`（实测 77 条），按原顺序输出 `texts[]`。
- 读取 `ControlType.Document` 的 `ValuePattern.Value` 即当前页面 URL；**只在内存中**校验 host/path 为 `app.kwaixiaodian.com/web/kwaishop-goods-detail-page-app`，用正则提取数字 `id`（商品编号）和 `paramSellerId`（店铺编号）写入 `pageProductId` / `pageSellerId`；不输出、不记录完整 URL 或分享票据（shareToken）。实测返回 JSON 中 `shareToken` 不存在。
- 只读 UIA；不发送键盘/鼠标输入、不截图、不读剪贴板、不访问微信聊天数据库、不联网。窗口加载后即使不在前台仍可读取（Windows 上实测）；窗口被关闭/最小化到无文本时返回 `WINDOW_NOT_FOUND`。

### 2.2 后端调用链

```text
WechatShareImportDialog.vue「读取已打开的快手商品」
  → POST /api/share-import/window/kuaishou（product:write，无请求体）
       → WechatKuaishouWindowCaptureService
            → UIA 助手（临时 JSON，默认 20s 超时）
            → KuaishouWindowCaptureParser.parse(texts, pageProductId, pageSellerId)
                 → HotLinkProduct（文本字段、externalId、平台店铺ID 等）
            → WechatKuaishouWindowMediaService.attach(product, productId, sellerId)
                 ├─ WechatWebViewCacheMediaLocator.locate(sellerId, 页面轮播位数)
                 │    └─ 只读 %APPDATA%/Tencent/xwechat/radium/web/profiles/webview_*/Cache/Cache_Data/data_*
                 │         按当前 sellerId + 允许的 CDN host/path 提取主图/详情图/视频 URL
                 └─ GoodsMediaService.downloadWithRoles(product, List<MediaRequest>)
                      → 原图（main-01.. / detail-01..）+ 视频（video-01.mp4）写入 Goods/
                      → assets[]、goodsFolder、downloadWarnings 回填
            → ShareImportResponse RESOLVED（含最终 HotLinkProduct）
```

- **`KuaishouWindowCaptureParser`**（v0.19.0 更新）：解析文本同 v0.18.0；新增合法数字 ID 的参数（不合法/缺失则为空）；把合法 `pageProductId` 作为 `externalId`，`pageSellerId` 作为 `attributes["平台店铺ID"]`。有编号时 warning 改为“已从当前页面地址解析出商品编号；页面文本未提供可直接分享的公开链接、类目或平台规格…”。不再由解析器断言“未抓取/未生成素材”，由媒体服务给出真实结果说明。
- **`WechatWebViewCacheMediaLocator`**（新增）：只读，自动在 `%APPDATA%/Tencent/xwechat/radium/web/profiles/webview_*/Cache/Cache_Data` 查找 `data_*` 缓存块（或 `APP_WECHAT_CAPTURE_WEBVIEW_CACHE_ROOT` 指定的 Cache_Data 目录/其上级 `webview_*` 目录；也支持 `…/Cache/Cache_Data`）；每个块上限 64MB、总上限 192MB；读取失败/部分不可读会给出可操作 warning。
  - 图片正则仅匹配 `https://<host>/bs2/image-kwaishop-product/(ITEM_IMAGE|ITEM_DETAIL_IMAGE)-<sellerId>-<32hex>.(jpg|jpeg|png|webp)`，host 仅接受 `becukwai.com` / `ecukwai.com` 域（实测 `p66-ec.becukwai.com`），sellerId 必须等于当前页面 `paramSellerId`。
  - 视频正则仅匹配 `https://<host>/mediacloud/kwaishop-product-manage-video/video/<文件名>.mp4`，归一化为无签名的基础地址 `?ss=vps`（实测可下载）。缓存里带 `ss=vps:…` 的签名变体不返回、不写日志。
  - 图片 URL **去掉 `?x-oss-process=image/format,webp`**，保留下载原始对象（`.jpg` 请求返回 JPEG；个别实际为 PNG 的对象由 Goods 魔数识别保存为 `.png`，不转码）。`SKU_IMAGE` 不当作主图或详情图，也不生成 SKU。
  - **防错配**：把当前页面文本的 `页面图片数`（`1/N` 的 N）作为校验。`ITEM_IMAGE` 数量或 `ITEM_IMAGE + 视频` 数量与 N 一致时采纳；如果找到数量**超过**轮播位（说明缓存可能混有同店铺其它商品）则不下载任何媒体并 warning；若少于 N 则说明可能未加载完，只使用已找到部分并 warning。无 sellerId / 无缓存 / 无 URL 也各自给出 warning，页面结果仍可为 RESOLVED 但素材为空。
  - 只扫描 `data_*` 里的媒体 URL 模式；不返回缓存中的分享票据、Cookie、Token、请求头或其它任意 URL，不写原始缓存内容到日志。
- **`WechatKuaishouWindowMediaService`**（新增）：校验主图/详情图/视频数量上限（图片合计最多 50、视频最多 5）；构造角色明确的 `MediaRequest`；调用 `GoodsMediaService.downloadWithRoles`；把 `mainImageUrl` 设为首张主图原始 CDN 地址，`detailImages` 为 11 张详情图，`videoUrls` 为视频地址；增加 `媒体来源=微信 WebView 缓存定位，快手 CDN 原文件` 属性；成功时返回 `assets`（21 项）及 `goodsFolder`。下载关闭/找不到/部分失败均以 warning 或 `downloadWarnings` 明示，不假装成功。
- **`GoodsMediaService.downloadWithRoles`**（新增重载）：原 `download(product)` 只支持一个 `mainImageUrl`；新重载接受显式 `MediaRequest(kind, role, url)`，允许保存多张 `MAIN` 主图，并按原有并发门限、SSRF/私网检查、逐跳重定向校验、Content-Type/大小/魔数识别、单飞与清理旧生成文件逻辑保存为 `main-01..`、`detail-01..`、`video-01..`。原 `download(product)` 行为不变，旧测试通过。
- **`WechatKuaishouWindowCaptureService`**（修改）：读取 helper JSON 的 `pageProductId`/`pageSellerId` 传给解析器与媒体服务；最终消息在有素材时改为“已从微信内快手小程序窗口读取商品信息并保存 20 张图片、1 个视频到 Goods/<folder>；…”。任何媒体失败不会抛到前端堆栈，保留文本结果并追加 warning。
- **配置**（`app.wechat-capture`）：新增 `webview-cache-root`（环境变量 `APP_WECHAT_CAPTURE_WEBVIEW_CACHE_ROOT`，默认空=自动找 `%APPDATA%/Tencent/xwechat/radium/web/profiles/webview_*/Cache/Cache_Data`）。其余开关 `APP_WECHAT_CAPTURE_ENABLED`（默认 false，本机 `.env`/安装版模板 true）、超时、窗口标题、进程名、文本上限同 v0.18.0。无数据库迁移；API 总数仍 **61**。
- **Windows 桌面限制不变**：后端必须与登录微信在同一台 Windows 电脑；缓存位置是当前用户 xwechat 的 radium WebView 缓存；安装版 helper 仍由 `build-installer.ps1` 放入 `app\tools\wechat-kuaishou-reader\`。安装版中扫描缓存依赖同一用户权限与环境（本次安装版未重新实机验收）。

### 2.3 前端

- `WechatShareImportDialog.vue`：入口/说明改为“读取窗口文本 + 从本机微信 WebView 缓存定位主图、详情图、视频地址，经快手 CDN 下载原文件到 Goods”，说明不调用快手商品接口、不读聊天/剪贴板/不发送输入；顶部不再声称“不下载图片/视频/不访问外网”。警告标签改为“主图 / 详情图 / 视频下载原文件”“缓存媒体按当前店铺校验，仅作草稿”。
- 结果卡在 `windowCapture` 且有 `assets` 时：预览首个 `MAIN` 本地图（`/api/goods/files/...`）、显示“20 张图片 · 1 个视频”、绿色“素材已保存到 Goods/<folder>/”“已真实下载主图 9 张、详情图 11 张、视频 1 个”；显示 `商品 ID 27285310105456`；无素材时才回退显示“页面轮播 N 张，未抓取文件”。警告/免责声明更新为原始 CDN 文件、顺序以缓存为准、SKU 等仍不造假。
- 编辑态：仅纯文字结果或“窗口结果且无任何资源”时禁止应用；有真实素材的窗口结果允许按既有编辑素材逻辑应用到已有商品（`applyCandidateFields(candidate,true)` 只更新素材相关字段）。新建时通过 `assets` 映射：`main-01`→主图，其他主图 + 详情图→图库，`video-01.mp4`→宣传视频；`attributes` 含平台店铺ID、媒体来源和商品参数。
- `apiList.ts` 的窗口接口说明/响应已同步媒体能力；`Types` 中 `HotLinkAsset` 既有结构用作 assets（`role: MAIN/DETAIL/VIDEO`，`url` 本地 Goods 地址，`sourceUrl` 原始 CDN 地址）。版本号/显示更新为 0.19.0。

## 3. 使用步骤

1. 同一台 Windows 电脑上后端运行 v0.19.0、`.env` 开启 `APP_WECHAT_CAPTURE_ENABLED=true`；已登录桌面微信。
2. 在微信「文件传输助手」点击快手商品卡片，等待独立「快手短视频」窗口显示「商品详情」，**让主图、详情图加载完成**（可滚动浏览详情图，等待图片出现），保持小程序窗口打开。不需要点击购买。
3. WMS 商品仓库 → 微信分享导入 →「读取已打开的快手商品」。后端读 UIA、定位缓存、下载媒体到 Goods，结果卡显示预览与统计。
4. 核对后用「应用到新建商品表单」：主图已填 `main-01`，图库含其余主图和详情图，宣传视频已填 `video-01.mp4`，描述/属性/商品编号已带入；补充 SKU、库存、类目等并手动保存。插件不自动保存、不购买、不发布。

直接运行助手（只读 UIA，提取 IDs 与文本）：

```powershell
powershell.exe -NoLogo -NoProfile -NonInteractive -ExecutionPolicy Bypass `
  -File 'E:\DSH WorkState\Management Syetem\tools\wechat-kuaishou-reader\read-kuaishou-window.ps1' `
  -OutputPath "$env:TEMP\ks-window.json" -WindowTitle '快手短视频' -ProcessName 'WeChatAppEx'
```

## 4. 实测验收（2026-12-26，v0.19.0）

| 验收 | 结果 | 证据 |
| --- | --- | --- |
| 真实窗口 UIA | `ok=true, textCount=77`；`pageProductId=27285310105456`、`pageSellerId=2122877456`（合法数字）；helper JSON 不含 `shareToken` | `logs/verification/ks-window-media-uia-live.json`（v0.18 基线文本见 `ks-window-capture-uia-live.json`）；ID 也在 `ks-window-media-live-api.json` 的 `product.externalId` 与 attributes 中体现 |
| 媒体地址发现与下载 | 从本地微信 WebView 缓存 data_* 找到该 seller 主图 9、详情图 11、视频 1；`Goods/<folder>/` 21 个文件，`downloadWarnings=[]`；视频 9,530,263 字节；`main-05.png`、`detail-04.png` 按魔数保存为 PNG | `logs/verification/ks-window-media-live-api.json`；Goods 目录；证据文件 `logs/verification/ks-window-media-live-api.json` |
| 后端真实接口 | POST `/api/share-import/window/kuaishou` HTTP 200，RESOLVED，3,564ms（含 21 文件下载，其中视频约 9.5MB）；`assets` 21 项：MAIN 9 / DETAIL 11 / VIDEO 1；`externalId=27285310105456`；`goodsFolder` 非空 | 同文件；调用脚本 `logs/verification/ks-window-capture-live-api.mjs`（输出参数指向 `ks-window-media-live-api.json`） |
| 真实窗口 UI E2E（v0.19） | **4 / 4 checks，browserErrors=0**：说明已更新；结果卡有本地主图预览、`20 张图片 · 1 个视频`、`商品 ID 27285310105456`、`素材已保存到 Goods/`、`已真实下载主图 9 张、详情图 11 张、视频 1 个`；应用后新建表单主图为本地 `main-01`、宣传视频为本地 `video-01.mp4`、图库 19 行含 main-02/detail-11、媒体来源/平台店铺ID 在扩展属性中；dialogCount=1；未保存或发布 | `logs/verification/e2e-v019/ui-v019-ks-window-media.mjs`、`ui-v019-ks-window-media-result.json`、`logs/verification/ui-v019-ks-window-media.log`；截图 `docs/screenshots/v0.19.0-ks-window-result.png`、`v0.19.0-ks-window-form.png` |
| 后端全量测试 | **87 tests / 23 类，0 failures / 0 errors / 0 skipped，BUILD SUCCESS，45.7 s**；含新增 `WechatWebViewCacheMediaLocatorTest` 4 例 | `logs/verification/backend-ks-window-media-test.log` |
| 构建 | `mvn -B -DskipTests package` 成功，日志 `backend-v019-package.log`；前端 `pnpm build` exit 0，1759 modules / 7.41 s，日志 `frontend-ks-window-media-build.log` | 产物见 [VERIFICATION.md](VERIFICATION.md) §1 |
| 运行 smoke | `runtime-v019-smoke.json` 11 项通过（health UP/version 0.19.0/front 200/纯文字 RESOLVED/私有卡片拒绝等）；默认服务 v0.19.0 | `logs/verification/runtime-v019-smoke.json` |
| 旧功能回归 | v0.17.1 纯文字 UI E2E 重新执行（见 VERIFICATION 的回归说明）；后端全量 87 tests 含所有旧套件通过 | `logs/verification/backend-ks-window-media-test.log`、`logs/verification/ui-v0171-plaintext.log` |
| 安装包 | v0.19.0 构建结果见 [VERIFICATION.md](VERIFICATION.md) §4.9 / [INSTALLER.md](INSTALLER.md)；只做构建/哈希/manifest 核对，未重复整轮安装交互验收 | `logs/verification/installer-v019-build.log` |

## 5. 边界与风险

1. **仍是同机桌面能力**：后端需与已登录微信同机 Windows；不是远程、批量、自动监听、自动点卡片。需要手动在 WMS 点击；不读聊天/剪贴板/不发键盘鼠标输入、不读微信数据库。下载媒体会请求快手公开 CDN（HTTPS GET）；不调用快手商品接口、不绕过验证码/登录。缓存中的 shareToken 不进入 helper JSON、JAVA 对象字段、日志、响应或文档。
2. **依赖微信 WebView 缓存格式**：本轮只在当前微信版本（WMPF 4065599801 / 小程序 0.707）/当前 Windows 上验证。`Cache_Data/data_*` 是 WebView 内部缓存格式，微信升级可能改变位置/布局/文件命名；缓存被清理、页面媒体尚未加载、缓存损坏、滚动未触发详情图加载等都可能使 URL 列表为空或不全。无媒体时接口仍可能 RESOLVED 但带 warnings，不把文本结果丢掉。
3. **店铺 ID + 轮播位启发式**：媒体 URL 文件名只含店铺 ID，不含商品 ID；插件按当前 `paramSellerId` 过滤并用 `1/N` 轮播位数量排除同店铺多商品混合缓存。若同一店铺多个商品缓存且数量恰好一致仍可能误配；若缓存发现数量超过页面轮播位则拒绝媒体（warning）。`SKU_IMAGE`/`ITEM_DETAIL` 之外的图片不在角色范围，不保证其它商家自定义模板、透明图、视频变体或多样式画廊的绝对正确性。详情图顺序/主图顺序以缓存块中 URL 出现顺序为准（不保证与页面画廊顺序完全一致）；按 URL 类别分主图/详情图，可能同一图片内容在不同角色重复保存。
4. **下载原始对象而非转码**：图片 URL 去掉 webp 转换参数得到原始对象（可能 JPEG 或 PNG，按魔数落盘）；视频取 `?ss=vps` 基础地址（带签名的变体不采用）。CDN 可能改变鉴权/过期/防盗链导致失败，失败会进 `downloadWarnings`，不伪造本地文件。视频保存完整原字节，不剪辑、不截帧；本次只有一个 720p MP4，其他清晰度/多视频未覆盖。
5. **字段可信度**：标题/价格/销量/好评等来自 UIA 文本，未调用官方接口复核；已售从 332 变 336 说明页面动态。规格、条码、分款库存/价格、品牌、类目、平台规格仍需人工补；可选款数“4款可选”不生成 SKU。`externalId` 为页面 URL 的 id，非官方接口校验；没有可直接分享的公开链接。
6. **不写业务库**：验证读取未保存/发布商品；Goods 中本次真实下载了 21 个产物文件作为可用证据，未创建 SKU/商品记录。删除/清理由运营自行决定，不自动清理用户既有 Goods。
7. **安装版**：v0.19.0 只重建/核对哈希/manifest，未重复整轮静默安装/覆盖/卸载实机验收，也未在安装副本内端到端调用新缓存扫描/媒体下载；若部署到安装版请按 §4 实测一次。
