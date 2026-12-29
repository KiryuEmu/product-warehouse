# v0.19.0 验证记录 — 微信快手小程序窗口：文本 + 主图 / 详情图 / 视频原文件

> 当前生效版本：**v0.19.0**（2026-12-26）。上一版 [v0.18.0](VERIFICATION_v0.18.0.md)（窗口文本读取，尚无媒体）归档；v0.17.x 及更早报告保留。本报告只记录实际执行的检查；未验证边界列在 §5。

## 1. 结论摘要

| 项目 | 最终结果 |
| --- | --- |
| 本轮目标 | 在 v0.18.0 窗口文本读取基础上，真实抓取**视频、主图、详情图**原文件并接入 WMS/Goods |
| 真实媒体抓取 | **成功**：从真实微信「文件传输助手」打开的快手商品页，定位并下载 **主图 9 张（role=MAIN）+ 详情图 11 张（role=DETAIL）+ 视频 1 个（video-01.mp4，9,530,263 B）**，共 21 个文件保存到 `Goods/冬季时尚老人加绒奶奶加厚保暖女士针织毛线帽妈妈中老年帽子_e3b0c44298/` |
| 原文件校验 | Goods 的 21 个文件字节与独立从 CDN 直接下载的原对象对比 **21 / 21 SHA-256 完全一致**；视频 magic `ftypisom`，总字节 13,798,738；未裁剪、未转码（`main-05.png`/`detail-04.png` 实际 PNG 字节，按魔数保存 .png） |
| 真实接口实测 | `POST /api/share-import/window/kuaishou` HTTP 200，`status=RESOLVED`，耗时 **3,564 ms**（包含 21 个文件下载）；`externalId=27285310105456`，`assets` 21 项（MAIN 9 / DETAIL 11 / VIDEO 1），`goodsFolder` 非空、`downloadWarnings=[]` |
| 真实 UI E2E | v0.19.0 默认实例 + 真实窗口/缓存：**4 / 4 checks，browserErrors=0**；结果卡显示本地主图预览、`20 张图片 · 1 个视频`、`商品 ID 27285310105456`、素材已保存到 Goods；新建表单已带入主图、19 张图库、宣传视频；未保存/发布 |
| 后端测试 | `mvn -B test` **87 tests / 23 类，0 failures / 0 errors / 0 skipped，BUILD SUCCESS**，45.700 s（新增 `WechatWebViewCacheMediaLocatorTest` 4 例；原 83 例全通过） |
| 最终后端产物 | `backend/target/product-warehouse-backend-0.19.0.jar`，**69,282,922 字节**，2026-12-26 19:01:39，SHA-256 `4a3c86655b5b4414223c3e94fc5fcdf2faebf2e909757f90eff1e8c066812e9d` |
| 最终前端构建 | exit 0；**1759 modules，built in 7.41 s**，仅既有 chunk 体积提示 |
| 回归 | v0.17.1 纯文字 UI E2E 复跑 **4 / 4**；后端全量 87 例含全部分享导入、商品、微信、搜索等旧测试通过 |
| 默认运行 | 一键启动 v0.19.0，**14 秒**（19:09:20 → 19:09:36）；后端 PID 3204、前端 PID 2932；health UP、`app.version=0.19.0`、前端 200 |
| 运行时 smoke | `runtime-v019-smoke.json` **11 项全通过**（health/version/frontend/login/只读商品店铺/纯文字 RESOLVED 无口令/私有卡片拒绝/普通文本不误报） |
| 安装包 | v0.19.0 重建成功：`ProductWarehouse-Setup-0.19.0.exe` **118,791,041 字节**，SHA-256 `6ee71e15209bd42dfcd724984ef6e2159b4c19f5409db3778658ccdb943afda0`；manifest/.sha256 一致；**未重复整轮安装交互验收**，安装版内实际跑媒体扫描/下载未实机验收 |

## 2. 本轮目标与结果

用户要求：“要求可以抓取视频、主图、详情图”。v0.18.0 的窗口文本解析不含媒体 URL，这轮发现并实现了本地媒体链路：

1. UIA Document 的 `ValuePattern.Value` 是当前商品 H5 页面地址（含分享票据）。助手**只在内存中**解析它，输出两个纯数字标识 `pageProductId=27285310105456`、`pageSellerId=2122877456`；**完整 URL/票据不返回、不写日志、不存响应**。已断言 helper JSON 中不含 `shareToken`。
2. 本机微信 xweb 的 WebView 缓存 `…\radium\web\profiles\webview_<hash>\Cache\Cache_Data\data_*` 中的数据块包含已加载的快手 H5 资源/媒体 URL。后端只抽取允许域名与路径模式、且 sellerId 等于当前 `paramSellerId` 的媒体 URL，并去除隐私票据/转换参数。
3. 通过原有 Goods 媒体管道下载真实字节到独立 Goods 目录，并把 `assets` 的角色、文件名、本地 URL、来源 CDN URL、大小返回给前端；前端预览并映射到新建商品表单。

实际页面第一次顺序读到已售332件，恢复窗口后再读为已售336件，说明销量文案动态；最终实测接口/UI 为 336。价格 ¥7.58 仍为券后参考价。商品编号由页面地址取得，不是从官方接口验证。

## 3. 实现清单

### 3.1 后端

- **新增** `shareimport/service/WechatWebViewCacheMediaLocator.java`：只读扫描 `%APPDATA%/Tencent/xwechat/radium/web/profiles/webview_*/Cache/Cache_Data/data_*`（或 `APP_WECHAT_CAPTURE_WEBVIEW_CACHE_ROOT` 指定的 Cache_Data 目录/其父 `webview_*` 目录；`…/Cache/Cache_Data` 目录亦可）；单块上限 64MB、总计上限 192MB；`data_*` 按名排序读取，匹配：
  - 图片：`https://<host>/bs2/image-kwaishop-product/(ITEM_IMAGE|ITEM_DETAIL_IMAGE)-<sellerId>-<32hex>.(jpg|jpeg|png|webp)`，host 仅 `becukwai.com`/`ecukwai.com` 后缀；忽略 query（去掉 `?x-oss-process=image/format,webp` 取原始对象）；`ITEM_IMAGE`→MAIN，`ITEM_DETAIL_IMAGE`→DETAIL；不把 `SKU_IMAGE` 当主图/详情。
  - 视频：`https://<host>/mediacloud/kwaishop-product-manage-video/video/<file>.mp4`，canonical 化为无签名的 `?ss=vps`（缓存中的 `?ss=vps:…` 不返回）。
  - 防错配：拿页面文本 `页面图片数` 当 expected slots；`MAIN` 数或 `MAIN+VIDEO` 数等于 expected 则采用；超过 expected 视为可能混有同店铺其它商品缓存 → 不采用任何媒体并给 warning；少于 expected → 采用已找到部分并 warning。无 sellerId/无缓存/无匹配同样 warning，不抛错。
  - 不返回、不记录完整缓存内容/Cookie/Token/其它任意 URL；只记录数量/耗时。
- **新增** `shareimport/service/WechatKuaishouWindowMediaService.java`：取 expectedSlots、调用 locator；图片/视频上限 50/5；构造 `GoodsMediaService.MediaRequest`：每张 MAIN→(`IMAGE`,`MAIN`)，每张 DETAIL→(`IMAGE`,`DETAIL`)，视频→(`VIDEO`,`VIDEO`)；设置 `mainImageUrl` 为首张主图原 CDN 地址、`detailImages`/`videoUrls`；追加 `媒体来源=微信 WebView 缓存定位，快手 CDN 原文件`；调用 `downloadWithRoles` 并回传最终 `assets`,`goodsFolder`,`downloadWarnings`。下载禁用/失败/无媒体均追加明确 warning，不让整个窗口读取崩掉。
- **修改** `media/service/GoodsMediaService.java`：新增 `public record MediaRequest(String kind, String role, String url)` 和 `downloadWithRoles(HotLinkProduct, List<MediaRequest>)` 重载；原 `download(product)` 委托 `downloadInternal(product,null)` 保持原逻辑/测试；显式请求走相同 SSRF/私网/端口/重定向/大小/魔数校验、并发门限、清理旧生成文件、单飞；`MAIN` 文件名 `main-01..` 可多张、`DETAIL` `detail-01..`、`VIDEO` `video-01..`。
- **修改** `shareimport/service/KuaishouWindowCaptureParser.java`：`parse(texts)` 仍兼容旧单测；新增 `parse(texts,pageProductId,pageSellerId)`，验证纯数字 ID 后填 `externalId` 与 `attributes["平台店铺ID"]`；warning 说明“页面地址解析出商品编号，但文本未提供公开分享链接/类目/平台规格…”；去掉 v0.18 的“未抓取/未生成素材”文本由媒体服务给真实结论。
- **修改** `shareimport/service/WechatKuaishouWindowCaptureService.java`：注入 `WechatKuaishouWindowMediaService`；从 helper JSON 取两个 ID → parser → media attach；成功消息有素材时为“已从微信内快手小程序窗口读取商品信息并保存 X 张图片、Y 个视频到 Goods/<folder>；…”。
- **修改** `config/AppProperties.java` + `application.yml`：`app.wechat-capture.webview-cache-root` / `APP_WECHAT_CAPTURE_WEBVIEW_CACHE_ROOT` 默认空（自动探测）。其余同 v0.18。
- **修改** `tools/wechat-kuaishou-reader/read-kuaishou-window.ps1`：读取 Document 的 ValuePattern 只提取 `id`/`paramSellerId` 到 `pageProductId`/`pageSellerId`；不输出完整 URL/票据；仍只读 UIA、纯 ASCII、无输入、无网络、无剪贴板/数据库访问。helper JSON 字段增加两个 ID。
- **新增测试** `WechatWebViewCacheMediaLocatorTest`（4 例：当前 seller 主图/详情/视频正则与 canonical 化；父 profiles 目录显式根；超过轮播位拒绝混合缓存；非法 seller/缺缓存提示）。原 `KuaishouWindowCaptureParserTest` 更新（真实夹具带 ID：externalId/平台店铺ID、去掉无媒体旧 warning 断言）、`WechatKuaishouWindowCaptureServiceTest` 构造器加 mock media service。
- **版本**：pom/application.yml/Dockerfile/package.json/前端版本显示 0.18.0→**0.19.0**。无数据库迁移（仍 V1–V9）；端点总数仍 **61**（同 `/api/share-import/window/kuaishou`，不新增路径）。

### 3.2 前端

- `WechatShareImportDialog.vue`：方式二说明/边界标签更新为“主图 / 详情图 / 视频下载原文件”“缓存媒体按当前店铺校验，仅作草稿”，不再声称不下载图片/视频；结果卡 `windowCapture` 且有 `assets` 时使用本地素材预览/计数；无素材时才回退“页面轮播 N 张，未抓取文件”；新增截图相关文案（商品 ID、20 张图片·1 个视频、已真实下载主图9/详情11/视频1）。编辑态守卫 `localTextOnly` 改为 `plainTextShare || (windowCapture && assets.length===0)`，有真实素材的窗口结果可按原编辑素材逻辑应用。成功 toast 会提示主图/详情图/视频已下载到 Goods。
- `ProductsView.vue`：`applyOfficialLink` 中 `localNoMedia` 守卫；有资源的窗口候选编辑时继续更新当前商品素材（`applyCandidateFields(editing=true)` 用本地 MAIN/DETAIL/VIDEO 素材）；新建时 `main-01`→主图、其余主图+详情图→图库、`video-01.mp4`→宣传视频，并带入 `attributes`（含 `平台店铺ID`、`媒体来源`、商品参数等）。无素材时提示补充。
- `apiList.ts`：窗口接口描述/response 更新为真实媒体下载、角色/字段与警告；`types.ts` 无需新增结构，沿用 `HotLinkAsset`；版本显示 0.19.0。

### 3.3 安装/文档

- `scripts/build-installer.ps1` 继续将更新后的 helper 放进 `stage\app\tools\wechat-kuaishou-reader\`；安装版 `.env` 模板已有 `APP_WECHAT_CAPTURE_ENABLED=true`。
- 新增 [WECHAT_KUAISHOU_WINDOW_PLUGIN.md](WECHAT_KUAISHOU_WINDOW_PLUGIN.md) v0.19.0 当前说明；旧 v0.18.0 版归档为 `WECHAT_KUAISHOU_WINDOW_PLUGIN_v0.18.0.md`。README、ARCHITECTURE §27、API_LIST §16.5、INSTALLER 同步更新；本报告归档前一版为 `VERIFICATION_v0.18.0.md`。

## 4. 测试与验收证据

### 4.1 后端测试与构建

- `mvn -B test`（`backend`，`JAVA_HOME=E:\JDK\Java 21`，`MAVEN_OPTS=-Xms64m -Xmx640m`），日志 [backend-ks-window-media-test.log](../logs/verification/backend-ks-window-media-test.log)：**87 tests / 23 类，0 failures / 0 errors / 0 skipped，BUILD SUCCESS，45.700 s**。新增 locator 4 例；原 83 例全通过。
- 聚焦日志 [ks-window-media-focused.log](../logs/verification/ks-window-media-focused.log)（10 tests 通过：parser 5 + capture service 1 + locator 4）。
- 最终 `mvn -B -DskipTests package` 19:01:39 成功，日志 [backend-v019-package.log](../logs/verification/backend-v019-package.log)；jar **69,282,922 字节**，SHA-256 `4a3c86655b5b4414223c3e94fc5fcdf2faebf2e909757f90eff1e8c066812e9d`。
- 环境说明：在系统虚拟内存压力较大时，第一次聚焦 Maven 运行曾报 `Native memory allocation (mmap) failed / insufficient memory`，停止旧服务释放内存后以较小 Maven JVM 重跑通过；最终全量测试与打包成功。不是测试断言失败。

### 4.2 真实 UIA / 媒体 URL 发现

- 微信「文件传输助手」仍在 18:27 卡片的会话；点击卡片后 WMPF 窗口（因会话切换曾最小化，`mpw.show()` 恢复后）回载商品详情。v0.19 helper 实跑 `logs/verification/ks-window-media-uia-live.json`：`ok=true, textCount=77, pageProductId=27285310105456, pageSellerId=2122877456`，JSON 不含 `shareToken`。恢复后的窗口在未聚焦时也可读。
- 微信 WebView 缓存 `…\radium\web\profiles\webview_c36e…\Cache\Cache_Data\data_*` 中解析出当前 sellerId 的媒体：`ITEM_IMAGE` 9 个唯一 URL、`ITEM_DETAIL_IMAGE` 11 个唯一 URL、视频 1 个路径。`Cache_Data` 中有 16 个 WebP/PNG 命中缓存图片（含 AI 导购图标/占位图，不用于媒体角色）；这些只作探索证据，不打包进项目。
- 直接用 Node 对缓存的原始 CDN 路径做 HEAD/GET 探测：`ITEM_IMAGE-…jpg` 去 query 返回 `image/jpeg` 145,517 B；`ITEM_DETAIL_IMAGE-…jpg` 去 query 返回图像 80,199 B；视频 `…720p.mp4?ss=vps` 返回 `video/mp4` 9,530,263 B。逐文件直接下载 21 个原文件到临时目录（不交付）确认全部 200。随后与 WMS Goods 文件比较 **21/21 SHA-256 相同**。

### 4.3 后端真实接口与 Goods 产物

- 后端 v0.19.0 于 19:01:45 启动（PID 9636）后执行 `logs/verification/ks-window-capture-live-api.mjs logs/verification/ks-window-media-live-api.json`；结果文件 [ks-window-media-live-api.json](../logs/verification/ks-window-media-live-api.json)：
  - HTTP 200，`success=true`，`status=RESOLVED`，`elapsedMs=3564`，`platform=KUAISHOU`，`nextAction=REVIEW_AND_SAVE`；`product.externalId="27285310105456"`；`goodsFolder="冬季时尚老人加绒奶奶加厚保暖女士针织毛线帽妈妈中老年帽子_e3b0c44298"`；`assets.length=21`（`IMAGE,MAIN`=9，`IMAGE,DETAIL`=11，`VIDEO,VIDEO`=1）；`downloadWarnings=[]`；warnings 4 条（UI Automation 未调用官方接口、券后价、4款可选不生成 SKU、已解析商品编号但无公开链接等）。
  - assets 文件名：`main-01..09`（main-05 为 .png，其余 .jpg）、`detail-01..11`（detail-04 为 .png，其余 .jpg）、`video-01.mp4`；全部 `url=/api/goods/files/…`、`sourceUrl=https://p66-ec.becukwai.com/…` 或 `https://v4-ec.ecukwai.com/…mp4?ss=vps`（无签名 token）。总大小 13,798,738 B。
  - `assets` 中 `kind/role` 由 Goods 保存角色明确给出，不再只有单个 main；`mainImageUrl` 为首个 ITEM_IMAGE 原 URL；`attributes` 22 项（新增 `平台店铺ID`、`媒体来源`）。`externalId` 为页面 URL 数字 id；`sourceUrl` 仍为空（不提供公开分享链接）。
  - Goods 目录实际存在 21 个文件（`Get-ChildItem`）；`video-01.mp4` magic `ftypisom`、size 9,530,263、SHA-256 `020a4cbb61b045ded36bfb048650a34b3e6a31a4975b7a5ef63ee279c7b8f1b3`；21 个文件与独立原对象下载逐一 SHA-256 相同。
- 结果文件的 `product.warnings` 不再包含 v0.18 的“未下载素材”；`resultMessage` 动态为“已从微信内快手小程序窗口读取商品信息并保存 20 张图片、1 个视频到 Goods/…”。

### 4.4 真实 UI E2E（v0.19.0，通过）

- 脚本 `logs/verification/e2e-v019/ui-v019-ks-window-media.mjs`（由 v0.18 E2E 改造）在默认服务 `http://127.0.0.1:5173` 上，用临时 Edge headless（端口 9366、`pw-edge-v019` 独立 profile、1440×1500）操作；真实微信窗口和缓存保持可用；**checks=4 passed=4 browserErrors=0，退出码 0**。证据 `logs/verification/e2e-v019/ui-v019-ks-window-media-result.json`、日志 `logs/verification/ui-v019-ks-window-media.log`。
- 检查：

| # | 检查 | 结果 |
| --- | --- | --- |
| 1 | 弹窗入口说明更新：读取可见文本、从本机微信 WebView 缓存定位主图/详情图/视频原文件、经快手 CDN 下载到 Goods；仅 Windows 桌面；不读聊天记录/剪贴板 | PASS |
| 2 | 真实读取成功：结果包含 `已读取小程序窗口`、`商品 ID 27285310105456`、`¥7.58`、`锤子龘犇`、`已售336件`、`好评率 100%`、`20 张图片 · 1 个视频`、`已真实下载主图 9 张、详情图 11 张、视频 1 个`、`素材已保存到 Goods/`；结果卡 `<img>` 预览从 `/api/goods/files/` 加载成功（naturalWidth>0）；images>0；应用按钮可用；警告含“未调用快手官方接口”“券后价”“主图/详情图/视频来自本机微信 WebView 缓存” | PASS |
| 3 | 点击应用后新建商品表单：标题/上架名称正确；价格 7.58；扩展属性含媒体来源/平台店铺ID/商品参数/店铺等；主图字段为 `/api/goods/files/…/main-01.(jpg|png)`；宣传视频字段为 `/api/goods/files/…/video-01.mp4`；图库 `imagesText` 为 19 行（main-02..09 + detail-01..11 的本地 Goods URL）；无云端 HTTP 图片 URL；dialogCount=1；未保存或发布 | PASS |
| 4 | 浏览器控制台无运行时错误（browserErrors=[]） | PASS |

- 截图：`docs/screenshots/v0.19.0-ks-window-result.png`（本地主图预览、20 张图片/1 个视频、已保存到 Goods）、`v0.19.0-ks-window-form.png`（主图预览、宣传视频播放器、媒体字段已填）。测试后点击取消关闭，未创建商品记录；Goods 中保留本次真实媒体产物用于验收（非测试垃圾）。
- 旧的 `v0.18.0-*` 截图保留作为无媒体阶段历史；v0.19.0 新截图为新验收。

### 4.5 回归、默认运行与 smoke

- **v0.17.1 纯文字 UI E2E** 在最终 v0.19.0 默认实例上复跑：**4 / 4 checks，browserErrors=0**（`logs/verification/ui-v0171-plaintext.log`）。v0.18 的窗口 UI E2E 旧断言不再适用于有媒体的新结果，已由 v0.19 脚本替代。
- 最终一键启动：19:09:20 启动，后端 19:09:24 启动（PID **3204**），19:09:34 就绪；前端 19:09:34 启动（PID **2932**），19:09:36 就绪，**14 秒成功**；当前 8080/3204、5173/2932 在监听。之前 19:01:45 启动的 PID 9636/23028 已为最终配置重启时停止。
- [runtime-v019-smoke.json](../logs/verification/runtime-v019-smoke.json)（脚本 [runtime-v019-smoke.mjs](../logs/verification/runtime-v019-smoke.mjs)）`allPassed=true`，11 项全通过：health UP、`app.version=0.19.0`、frontend 200、admin 登录、只读商品/店铺 code0、portals 三项、纯文字 RESOLVED 且 `rawLeaked=false`、私有卡片 `NEEDS_PUBLIC_LINK` 无商品、普通提及不误报。
- 验证只使用管理员登录、只读接口、窗口读取/媒体下载和未保存的表单草稿；未写入默认库商品记录、未触发真实发布/购买。

### 4.6 Windows 安装包 v0.19.0

- 最终重跑 `scripts/build-installer.ps1` exit 0，日志 [installer-v019-build.log](../logs/verification/installer-v019-build.log)。首次构建尝试在本机虚拟内存不足时 jlink 失败（`Native memory allocation mmap failed`），停止服务并释放内存后重试成功；最终产物完整。
- `dist/installer/ProductWarehouse-Setup-0.19.0.exe` **118,791,041 字节（113.3 MiB）**，SHA-256 `6ee71e15209bd42dfcd724984ef6e2159b4c19f5409db3778658ccdb943afda0`；`.sha256` 与 `Get-FileHash` 一致；manifest：version 0.19.0、bytes 118791041、sha256 同上、stagedPayloadBytes 226,395,433、builtAtUtc 2026-12-26T11:09:14.0847238Z；EXE FileVersion/ProductVersion=0.19.0、ProductName=产品仓库管理系统。
- 打包输入：`backend/target/product-warehouse-backend-0.19.0.jar` 与最终前端 `frontend/dist/`；更新后的 helper 打到 `app\tools\wechat-kuaishou-reader\`（build-installer 断言）。
- **未做**：v0.19.0 静默安装/覆盖/卸载/保留数据/清理实机回归；安装版内实际 UIA、WebView 缓存扫描或 CDN 媒体下载实机验收。v0.17.0 的完整安装验收见 [VERIFICATION_v0.17.0.md](VERIFICATION_v0.17.0.md) 与 [INSTALLER.md](INSTALLER.md)；这部分是当前主要未验证范围。

## 5. 未验证范围与已知边界

1. **媒体 URL 的来源是微信 WebView 缓存，不是官方接口**：缓存格式/位置/文件命名可能随微信更新变化；缓存清理、图片/视频尚未加载、页面只加载部分详情图都可能使发现数量不全或为 0。接口仍会返回文本草稿并带 warning，不伪造文件。仅当前微信 WMPF（4065599801）/小程序 0.707/Windows 实测；未验证其它微信版本、其它 Windows/缩放/多显示器。
2. **当前商品匹配是 sellerId + 轮播位启发式**：媒体 URL 路径只有 seller 数字 id，无商品 id。同店铺多个商品缓存同时存在且数量恰好与当前 1/N 一致时仍可能选到混合集合；超过预期则拒绝媒体，少于则接受可用部分并 warning。未验证“关闭/清理微信缓存后再打开”的长期行为、缓存淘汰、其它店铺、视频多清晰度/多条视频、其它详情图总数。
3. **字段与用途边界不变**：价格/销量/好评/发货等来自 UIA 文本，未经官方复核；规格、条码、分款库存/价格、品牌/类目/平台规格仍缺失；`externalId` 来自页面 URL 数字 id，并非官方接口验真；`sourceUrl` 不保留分享链接。商品主图/详情图/视频顺序以缓存块中出现顺序为准，主图与详情图有内容重复的可能性（本次多个文件字节相同但 URL 角色不同，按角色保存）。不把“4款可选”生成为 SKU，不自动保存/发布/购买。
4. **HTML/网页端不能直接读取本机**：仍为 Windows 桌面同机插件，后端必须与微信同机同用户；Linux/Docker/远程节点/局域网客户端无法用。helper 不发送输入、不读聊天/剪贴板/微信数据库，但媒体下载会从快手公开 CDN 发起 HTTPS GET；不调用快手商品 API。只支持当前 `app.kwaixiaodian.com/web/kwaishop-goods-detail-page-app` 页面地址与 `becukwai.com`/`ecukwai.com` 上指定商品媒体路径，平台其它图片来源/对象存储不保证可用。
5. **原文件边界**：去掉 webp 转换 query 取原始 CDN 对象，按魔数识别扩展名（URL `.jpg` 可能得到 PNG 字节，保存为 `.png`）；视频取 `?ss=vps` 基础 URL，签名变体不采用；未重编码/未裁剪；CDN 文件变更、过期、限流会导致下载失败并记 `downloadWarnings`，不影响文本返回。此版本未重写内存中已有的旧 Goods 目录清理逻辑之外的行为，旧 `download(product)` 契约保持。
6. **安装版未实测**：v0.19.0 只做构建/哈希核对；安装目录内的 helper/缓存/网络下载需目标机再跑一次完整验收。v0.18.0 安装版也无实机 UIA 验证；v0.17.0 的安装记录为历史。
7. **未用真实凭据的官方快手接口**：这是界面读取 + 缓存媒体下载的效率工具，不是快手开放平台授权通道，不保证任意快手商品、跨版本长期可用；需要长期稳定、可信数据请走官方开店/分销授权接口。

## 6. 证据、归档与清理

- 归档：`docs/VERIFICATION_v0.18.0.md`、`docs/WECHAT_KUAISHOU_WINDOW_PLUGIN_v0.18.0.md`、`docs/VERIFICATION_v0.17.1.md`、`v0.17.0` 等历史。
- 本轮关键证据文件：`logs/verification/backend-ks-window-media-test.log`、`ks-window-media-focused.log`、`backend-v019-package.log`、`frontend-ks-window-media-build.log`、`ks-window-media-uia-live.json`、`ks-window-media-live-api.json`、`ks-window-capture-live-api.mjs`、`ui-v019-ks-window-media.log`、`e2e-v019/ui-v019-ks-window-media.mjs`、`e2e-v019/ui-v019-ks-window-media-result.json`、`ui-v0171-plaintext.log`、`runtime-v019-smoke.json`、`runtime-v019-smoke.mjs`、`installer-v019-build.log`。
- 截图：`docs/screenshots/v0.19.0-ks-window-result.png`、`v0.19.0-ks-window-form.png`；v0.18.0 微信卡片/小程序/无媒体结果截图保留。
- Goods 产物：`Goods/冬季时尚老人加绒奶奶加厚保暖女士针织毛线帽妈妈中老年帽子_e3b0c44298/` 保留 21 个真实文件（主图 9、详情图 11、视频 1）作为本轮验收与用户可用抓取结果；没有写入商品记录。
- 会话临时目录 `_wxmedia/` 等探索文件不随交付，验收后清理；缓存/媒体 URL 中任何签名参数、Cookie、Token、页面 shareToken 未写入报告/脚本/响应。
