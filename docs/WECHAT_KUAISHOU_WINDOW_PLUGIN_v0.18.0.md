# 微信快手小程序窗口读取插件（v0.18.0）

> 目标：验证“从微信文件传输助手打开快手商品小程序链接 → 仓库系统读取商品所需信息”的可行性，并把可用的 Windows 桌面插件接入现有「微信分享导入」流程。

## 1. 实测结论

**可行（限定条件）**：在 Windows 桌面版微信中，把快手商品卡片发到「文件传输助手」并点击打开后，微信使用 WMPF 宿主进程 `WeChatAppEx.exe` 显示「快手短视频」小程序的商品详情窗口。该窗口在本机暴露了完整的 UI Automation 文本树，后端可以通过同机 PowerShell 脚本读取到商品标题、券后参考价、店铺、已售、好评率、款式数量、卖点、服务保障、发货信息与商品参数，并归一化为仓库草稿。

实测使用的是用户已打开的「文件传输助手」会话，卡片由微信 `18:27` 发送，标题为「冬季时尚老人加绒奶奶加厚保暖女士针织毛线帽妈妈中老年帽子」，打开后标题栏为「快手短视频」，页面内可见：

| 字段 | 实测读取结果 |
| --- | --- |
| 页面 | `商品详情`，`1/10` 轮播，页面图片数 10 |
| 标题 | 冬季时尚老人加绒奶奶加厚保暖女士针织毛线帽妈妈中老年帽子 |
| 参考价 | `券后 ¥7.58 起`（`price=7.58`，`价格类型=券后价`），`已优惠2元` |
| 店铺 | 锤子龘犇；店铺体验优秀；粉丝数 1.0万·总销量 50.1万；客服平均45秒回复 |
| 销量/热度 | 已售332件；2.7万+人逛过；近30天好评率100%；店铺销量50万+ |
| 款式 | `4款可选`（只记录数量，不生成 4 条 SKU） |
| 卖点 | 加绒加厚柔软包裹；冬季锁温神器 |
| 商品参数 | 主材质=醋酯纤维、帽顶款式=圆顶、帽檐款式=短檐、适用人群=通用、款式细节=磨边 |
| 发货/服务 | 现货、预计36小时内发货 12月29日送达、包邮、浙江省金华市发出、7天无理由退货、破损包退、晚发立赔、资质保障 |

**没有从窗口文本中得到的字段（不补造）**：商品编号、公开商品链接、图片/视频文件 URL 或二进制、具体 SKU 规格/条码/各款库存/各款价格、品牌、标准类目、平台规格。插件不会下载素材到 `Goods/`，也不会保存或发布商品。

窗口截图见 [微信文件传输助手卡片](screenshots/v0.18.0-wechat-file-transfer-assistant.png)、[打开后的快手短视频小程序](screenshots/v0.18.0-wechat-ks-miniprogram.png)。

## 2. 为什么用 UI Automation，而不是读微信数据库

- 微信主窗口是自绘界面，消息卡片无法由普通 Web API 读取；小程序由微信 WMPF（`WeChatAppEx.exe`）承载，是独立窗口。
- 小程序渲染完成后，其 Chromium 内核向 Windows UI Automation 暴露 `Document` / `Text` 节点。实测 `WeChatAppEx` 同时存在多个后台进程，只有当前打开且加载完成的「快手短视频」窗口有可读文本；窗口在后台（未聚焦、被其他窗口覆盖）时仍可读取，实测工具耗时约 0.8 秒。
- 只读 UIA 不需要截屏 OCR、不需要解密微信数据库、不读取聊天记录、不读剪贴板、不模拟点击/输入、不发网络请求，也不调用快手官方接口。读取内容仅限当前小程序窗口可见文本。
- 该能力依赖微信桌面版实现：微信版本升级、小程序页面改版、窗口被关闭或停留在非商品页都会影响结果；不是快手授权接口，不应被当作长期稳定的平台数据通道。

## 3. 架构与代码

```text
ProductsView.vue（商品仓库）
  └─ WechatShareImportDialog.vue — 新增「方式二 · 读取微信里已打开的快手商品小程序」按钮
       └─ POST /api/share-import/window/kuaishou（product:write）
            └─ ShareImportController
                 └─ WechatKuaishouWindowCaptureService
                      ├─ 读取 app.wechat-capture 配置；默认关闭
                      ├─ 定位 tools/wechat-kuaishou-reader/read-kuaishou-window.ps1
                      ├─ 启动 powershell.exe -NoProfile -NonInteractive -File ... -OutputPath <tmp>
                      │    └─ read-kuaishou-window.ps1
                      │         └─ UIAutomationClient：找 WeChatAppEx 的「快手短视频」窗口 → 收集所有 Text 节点
                      ├─ 解析助手 JSON（ok / code / texts）
                      └─ KuaishouWindowCaptureParser → HotLinkProduct（与其它分享导入同一形状）
                           └─ 前端展示结果卡 → 人工点击「应用到新建商品表单」→ 现有表单映射
```

### 3.1 后端

| 文件 | 作用 |
| --- | --- |
| `backend/src/main/java/com/productwarehouse/shareimport/api/ShareImportController.java` | 新增 `POST /api/share-import/window/kuaishou`，要求 `product:write` |
| `backend/src/main/java/com/productwarehouse/shareimport/service/WechatKuaishouWindowCaptureService.java` | 开关/系统/助手定位、启动本机 PowerShell 助手、超时与错误映射、解析 JSON 文本、调用解析器 |
| `backend/src/main/java/com/productwarehouse/shareimport/service/KuaishouWindowCaptureParser.java` | 把 UIA 文本节点归一化为 `HotLinkProduct`，只提取实际存在字段，给出警告 |
| `backend/src/main/java/com/productwarehouse/shareimport/dto/ShareImportStatus.java` | 新增 `CAPTURE_DISABLED`、`CAPTURE_WINDOW_NOT_FOUND`、`CAPTURE_PAGE_NOT_RECOGNIZED`、`CAPTURE_FAILED` |
| `backend/src/main/java/com/productwarehouse/config/AppProperties.java`、`application.yml` | 新增 `app.wechat-capture`（默认 `enabled=false`）配置组 |
| `backend/src/test/java/com/productwarehouse/shareimport/service/KuaishouWindowCaptureParserTest.java` | 5 例：真实窗口文本夹具全字段、非商品页拒绝、千分位价格、缺价警告、评价不当标题 |
| `backend/src/test/java/com/productwarehouse/shareimport/service/WechatKuaishouWindowCaptureServiceTest.java` | 默认关闭且不启动助手 |
| `backend/src/test/resources/shareimport/kuaishou-window-live.json` | 从真实微信窗口 UIA 读取并脱敏的 77 条 Text 节点夹具 |

配置（环境变量）：

| 变量 | 默认 | 说明 |
| --- | --- | --- |
| `APP_WECHAT_CAPTURE_ENABLED` | `false` | 必须为 `true` 才启用；仅在同一台 Windows 电脑的后端有效。根 `.env` 的本地开发配置与安装版首次生成 `.env` 已设为 `true`；`.env.example` 默认 `true` 并提示在共享/无头服务器关闭 |
| `APP_WECHAT_CAPTURE_POWERSHELL` | `powershell.exe` | Windows PowerShell 5.1 路径 |
| `APP_WECHAT_CAPTURE_SCRIPT` | 空 | 可选助手路径；留空按 `工作目录/tools/...`、`../tools/...` 查找。安装版由打包脚本放入 `app/tools/wechat-kuaishou-reader/` |
| `APP_WECHAT_CAPTURE_WINDOW_TITLE` | `快手短视频` | 目标 WMPF 窗口标题 |
| `APP_WECHAT_CAPTURE_PROCESS` | `WeChatAppEx` | 目标宿主进程名 |
| `APP_WECHAT_CAPTURE_TIMEOUT_SECONDS` | `20` | 助手超时 |
| `APP_WECHAT_CAPTURE_MAX_TEXT_NODES` | `5000` | 最多处理 Text 节点 |

**返回形状**：复用 `ShareImportResponse`。成功时 `success=true`、`status=RESOLVED`、`platform=KUAISHOU`，`product` 为 `HotLinkProduct`，其中 `provider=微信小程序窗口读取`、`dataSource=微信小程序窗口读取（快手短视频，本地 UI Automation）`、`platformLabel=快手小店`。`price` 为页面币种金额（本样例 7.58），`shopName` 与 `attributes` 含店铺字段，`description` 为卖家卖点；`sourceUrl`/`externalId` 为空字符串，`mainImageUrl=null`，图片/视频/素材/Goods 列表为空。返回不回显原始窗口完整文本，也不包含聊天内容。默认关闭、找不到窗口、非商品页或助手失败时返回上述新状态与可操作中文提示（HTTP 200 领域结果）。

**解析规则要点**：先正则找币种前的“券后/到手价/活动价”等记录价格类型；用全文 UIA 文本中的 `已售…件`、`近30天好评率…`、`人逛过`、`店铺销量…` 等匹配可取字段；`款式数` 仅来自 `N款可选`；参数取最后一段「商品详情」之后成对文本直到「展开/价格说明」；标题选取商品评价/店铺体验前、满足中文与长度/噪声过滤的最长文本，防止把买家评价当标题。页面结构变化导致无法确认标题或购买区域时返回 `CAPTURE_PAGE_NOT_RECOGNIZED`，不输出半猜测结果。

### 3.2 Windows 助手

`tools/wechat-kuaishou-reader/read-kuaishou-window.ps1`（UTF-8 无 BOM、纯 ASCII 源码）只使用系统自带 `UIAutomationClient`/`UIAutomationTypes`：

- 顶层窗口筛选：`ControlType.Window`、所属进程 `WeChatAppEx`、标题等于参数（默认「快手短视频」）、边界有效；优先非离屏、最大窗口。
- 在窗口后代查找全部 `ControlType.Text`，按出现顺序收集 `.Current.Name`，最多 `-MaxTextNodes`。找不到目标窗口返回 JSON `ok=false, code=WINDOW_NOT_FOUND`。
- 输出 JSON 到 `-OutputPath`（UTF-8 无 BOM）：`ok/code/windowTitle/processName/processId/width/height/capturedAt/textCount/nodeCount/texts[]`。不读取 Document 的原始值，不记录截图。
- 助手直接调用示例（需先打开快手商品详情）：

```powershell
powershell.exe -NoLogo -NoProfile -NonInteractive -ExecutionPolicy Bypass `
  -File 'D:\Management Syetem\tools\wechat-kuaishou-reader\read-kuaishou-window.ps1' `
  -OutputPath "$env:TEMP\ks-window.json" -WindowTitle '快手短视频' -ProcessName 'WeChatAppEx'
```

### 3.3 前端

- `frontend/src/components/WechatShareImportDialog.vue`：在原有粘贴文案/公开链接区域上方增加方式二卡片，明确写“先在微信「文件传输助手」点开快手商品卡片，停留在「快手短视频」小程序的商品详情页，再回到这里点击读取”“仅同一台 Windows 电脑”“只读可见文本/不读聊天记录与剪贴板/不下载图片视频/不调用快手接口”。按钮 `读取已打开的快手商品` 调用新接口；结果卡展示“已读取小程序窗口”“页面轮播 N 张，未抓取文件”“页面数据 已售… · 好评率 …”，警告与免责声明明确标注本地 UI Automation、非官方接口、券后价与缺失字段。编辑已有商品时禁用应用，避免用无素材草稿覆盖已有宣传图。
- `frontend/src/api/types.ts` 增加 4 个新状态；`frontend/src/api/media.ts` 增加 `captureKuaishouFromWechatWindow()`；`frontend/src/views/ProductsView.vue` 识别 `dataSource` 含“小程序窗口”的候选：非编辑时带入标题/上架名称/描述/属性到新建表单，编辑时拒绝并提示；不把自己的 `sourcePlatform` 推断成上架平台。
- `frontend/src/data/apiList.ts` 增加接口一览条目；页面接口计数自动变为 **61（57 业务 + 4 系统）**。

## 4. 使用步骤

1. 确认后端与微信登录在同一台 Windows 电脑；服务端 `.env` 中 `APP_WECHAT_CAPTURE_ENABLED=true`，重启后端。
2. 在微信「文件传输助手」里点击快手商品卡片，等待独立的「快手短视频」窗口出现并显示「商品详情」「立即购买」「券后…」等内容。**不要关闭或最小化窗口**，也无需点击购买。
3. 打开 WMS「商品仓库」→ 点击「微信分享导入」→ 点击「读取已打开的快手商品」。服务端本机助手读取窗口文本并返回结果卡。
4. 核对标题/参考价/店铺/页面数据/商品参数后，点击「应用到新建商品表单」。在新的商品表单中补充主图、详情图、SKU、库存、类目、上架平台等信息并手动保存。插件不自动保存、不购买、不发布。

## 5. 实测验收（2026-12-26）

| 验收 | 结果 | 证据 |
| --- | --- | --- |
| 微信文件传输助手真实卡片打开 | 成功；卡片在「文件传输助手」，打开后是独立 WMPF 窗口「快手短视频」，页面：商品详情 | `docs/screenshots/v0.18.0-wechat-file-transfer-assistant.png`、`v0.18.0-wechat-ks-miniprogram.png` |
| UIA 助手直接读取 | `ok=true`，`textCount=77`，约 0.8 秒；UIA 文本与页面可见字段一致 | `logs/verification/ks-window-capture-uia-live.json`、`logs/verification/ks-window-capture-focused.log` |
| 后端实调接口 | HTTP 200，`status=RESOLVED`，`price=7.58`，`shopName=锤子龘犇`，20 个 attributes，5 条 warnings；约 0.7 秒 | `logs/verification/ks-window-capture-live-api.json`，复跑脚本 `logs/verification/ks-window-capture-live-api.mjs` |
| 默认界面真实 E2E | **4 / 4 checks，browserErrors=0**：入口说明；点击真实读取；结果卡标题/参考价/店铺/已售/好评率/图片轮播提示正确；应用到新建表单带入标题、价格、描述/卖点与 JSON 属性（含店铺、主材质等），图片/视频/Goods 为空；未保存或发布 | `logs/verification/e2e-v018/ui-v018-ks-window.mjs`、`ui-v018-ks-window-result.json`、`logs/verification/ui-v018-ks-window.log`；截图 `docs/screenshots/v0.18.0-ks-window-result.png`、`v0.18.0-ks-window-form.png` |
| 旧功能回归 | 后端全量 **83 tests / 22 类，0 failures / 0 errors / 0 skipped**；原 v0.17.1 纯文字 UI E2E **4 / 4** 复跑通过；前端 `pnpm run build` exit 0，1759 modules / 7.47 s | `logs/verification/backend-ks-window-capture-test.log`、`logs/verification/ui-v0171-plaintext.log`、`logs/verification/frontend-ks-window-capture-build.log` |
| 默认服务 | 一键启动 **v0.18.0**，13 秒（18:38:48 → 18:39:02），health UP，前端 HTTP 200 | `logs/one-click/launcher.log` |
| 安装包 | 构建脚本新增把 UIA 助手打入 `app/tools/wechat-kuaishou-reader/`；运行环境生成 `.env` 时写入 `APP_WECHAT_CAPTURE_ENABLED=true`。构建结果见 [VERIFICATION.md](VERIFICATION.md) §4.5 与 [INSTALLER.md](INSTALLER.md) | `logs/verification/installer-v018-build.log` |

## 6. 已知边界与后续

- **只在同一台 Windows 电脑有效**：后端运行在服务器/局域网其他节点时，不能读取使用者电脑上的微信窗口；默认关闭该能力。
- **需要用户先打开商品卡片**：插件不自动监听「文件传输助手」的新消息、不自动点击卡片、不读取聊天数据库；没有后台定时抓取。要自动触发，需要额外开发 Windows UIA 事件订阅或托盘触发，并评估对微信的侵入性与脆弱性。
- **读取依赖页面的可访问性树**：本机微信版本/小程序版本、权限、窗口最小化/关闭、页面未加载完等都可能造成 `WINDOW_NOT_FOUND` / `PAGE_NOT_RECOGNIZED`。不保证跨微信版本、跨系统语言或将来版本永久可用。
- **数据仅来自可见文本**：非快手官方接口，价格/销量/好评未经平台复核；券后价仅为页面显示；未读取图片/视频二进制、Goods、SKU 明细、库存、品牌/类目、商品编号、公开链接。没有货号/ID 去重，需人工核对后再保存。
- **安全**：助手只读 UIA，不发送输入、不写数据库、不访问网络、不读取剪贴板；不输出原始 UI 文本到 API/日志（只输出归一化字段和警告）；仍建议只在内网/单用户桌面启用，共享后端或多用户不要把此开关当作远程采集合规通道。
- 真正的长期稳定方案仍是快手官方开放平台/分销授权接口；本插件解决的是“用户已在微信中打开商品，希望把当前页面资料一键带入仓库”的桌面效率问题。
