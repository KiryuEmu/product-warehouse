# v0.17.0 验证记录 — 独立微信分享导入模块

> 当前生效版本：**v0.17.0**（2026-12-25）。上一版记录归档为 [v0.16.0](VERIFICATION_v0.16.0.md)。本报告只记录本轮实际执行的检查；未验收的真实平台能力单列在 §5。

## 1. 结论摘要

| 项目 | 最终结果 |
| --- | --- |
| 后端构建与测试 | `mvn -B package` BUILD SUCCESS；**72 tests / 19 类，0 failures / 0 errors / 0 skipped** |
| 最终后端产物 | `backend/target/product-warehouse-backend-0.17.0.jar`，69,242,497 字节，2026-12-25 10:23:27 |
| 最终前端生产构建 | exit 0；**1759 modules，built in 5.78 s**，仅原有 chunk 体积提示 |
| 隔离浏览器 E2E | **7 / 7**，`browserErrors=0`，使用隔离数据库、临时 Vite/后端、本地 HTTP 契约桩与本地真实图片/视频素材 |
| 默认一键启动 | v0.17.0 冷启动成功，用时 12 秒；后端 PID 29244、前端 PID 30460；health UP、前端 HTTP 200 |
| 默认服务只读 smoke | `/actuator/info.app.version=0.17.0`、管理员登录正常、旧官方入口/商品/店铺接口正常、私有小程序卡片返回 `NEEDS_PUBLIC_LINK` 且无商品、无外网调用 |
| 真实平台边界 | **未用真实拼多多登录会话或微信用户数据完成线上导入验收**；公开网页 SSR、下载和 UI 流程由本地官方形状夹具验证 |

所有数据检查在 `product_warehouse_e2e_v17` 隔离库执行；测试结束已停止隔离 Vite/后端/桩并删除临时库，没有写入默认库业务数据。默认服务保留在 <http://127.0.0.1:5173/>。

## 2. 本轮目标与边界

用户要求设计独立的微信分享导入模块：从微信里复制过来的分享文案读取商品信息，当前快手小店、拼多多可用，未来可扩展微信小店，同时让模块边界保持清楚、便于后续接入其他平台。

本版实际交付：
- 独立「微信分享导入 · 快手小店 / 拼多多」弹窗入口，不复用热链/关键词搜索弹窗状态；通用商品表单原有的「采集链接素材」能力保持不变。
- 独立后端 `com.productwarehouse.shareimport` 模块：一个 HTTP 门面、稳定输入输出契约、厂商解析 SPI、各平台独立 resolver。V0.17.0 注册快手、拼多多两个解析器；微信仅是产品界面已预留导入入口与清晰的「尚不支持」位置，不冒充已有微信解析能力。
- 输入只读用户手动粘贴的文案；不读取剪贴板、微信聊天记录、浏览器 Cookie 之外的用户信息，不自动抓取微信私域内容。
- 仅识别 http(s) 公开链接。微信小程序私有卡片/口令没有任何普通网页可读取的公开 URL，明确显示 `NEEDS_PUBLIC_LINK` 和操作指引，**在任何出网前拒绝**；如果同一段文案还混杂公开链接，仍以私有卡片拒绝，不能诱导用户以为已解析私有内容。
- 解析结果先展示标题、参考价、来源、图片/视频、属性等，再显式点击「应用到新建商品表单」进入现有表单，由人工核对、补价格/库存/SKU 并保存；不自动保存、不自动发布、不绕过通用或上架平台校验。

## 3. 实现清单

### 3.1 后端分享导入模块

- `shareimport/api/ShareImportController.java`：`POST /api/share-import/resolve`，`product:write` 权限，请求 `{ "text": "..." }`，文本 1–4000 字符。
- `shareimport/service/ShareImportService.java`：前置文本边界、私有卡片识别、从混杂分享文案提取首个 http(s) 地址、URL 合法性校验，按平台选择唯一 resolver；输入原文不写日志，异常不外泄原文。
- `shareimport/spi/ShareLinkResolver.java`：平台解析 SPI；新增平台只需提供独立 resolver bean，不把平台判断散落到控制器、前端存储或其他模块。
- `shareimport/service/PinduoduoShareLinkResolver.java`：复用 `PinduoduoProductSearchClient.resolveProductLink` 读取移动商品页 SSR 数据，再复用 Goods 下载服务保存真实返回的主图、详情图和视频；不生成缺失 SKU/库存/规格。
- `shareimport/service/KuaishouShareLinkResolver.java`：复用既有官方网页 Reader `HotProductLinkService.resolveLink`，返回其公开页解析与 Goods 结果，不新增第三方来源。
- `shareimport/dto/ShareImportResponse.java` / `ShareImportStatus.java`：返回 `success/status/platform/message/retryable/nextAction/product`；状态为 `RESOLVED`、`INVALID_LINK`、`NEEDS_PUBLIC_LINK`、`NEEDS_AUTH`、`UNSUPPORTED_PLATFORM`、`CONTENT_UNAVAILABLE`、`UPSTREAM_CHANGED`、`RATE_LIMITED`、`BLOCKED_UNSAFE_TARGET` 等稳定错误类别。
- `ShareImportFailures` 把登录失效、限流、上游页面变更、配置缺失等业务异常归一为可操作状态；不把服务端 Cookie、Token、密钥、原始内部响应写入响应或日志。

### 3.2 前端

- `frontend/src/components/WechatShareImportDialog.vue`：独立分享导入弹窗；多行文本框、长度计数、清空、读取按钮、加载态、明确错误原因和下一步操作、成功结果卡；说明独立边界、支持平台及未来微信入口，不承诺读取小程序卡片。
- `frontend/src/views/ProductsView.vue`：在商品仓库工具栏增加「微信分享导入」独立入口，成功后调用现有新建商品表单映射；用户取消不产生商品。保留原官方商城采集入口。
- `frontend/src/api/media.ts` / `types.ts`：新增 share-import API 包装与响应/状态类型。
- `frontend/src/data/apiList.ts`：接口一览新增分享导入条目，描述短文本输入、解析边界与状态类别。

### 3.3 契约与配置

- 配置沿用已存在的拼多多 H5 读取设置：`APP_PINDUODUO_H5_COOKIE` 只在服务端读取，前端不接触。未配置或 Cookie 失效时，独立弹窗展示后端返回的可操作错误，不绕过登录/验证码。
- 快手继续使用既有官方网页链接读取能力；该能力不等同于快手开放平台关键词 API，真实商品页可访问性受平台控制。
- 本版**不新增数据库表或 Flyway 迁移**，不改变已保存商品结构、V1–V9 脚本、发布流程或上架平台规则。

## 4. 测试与验收证据

### 4.1 后端

命令（`backend` 目录）：`mvn -B package`。日志：[backend-v017-package.log](../logs/verification/backend-v017-package.log)。

最终 Surefire 汇总：**72 tests / 19 类**。其中新增 `shareimport.service.ShareImportServiceTest` 9 例，覆盖：
1. 私有小程序卡片在提取 URL 或调用任何 resolver 之前被拒绝；
2. 私有卡片与公开链接混在同一文案时仍拒绝；
3. 缺失或超长输入返回结构化 INVALID_LINK；
4. 公开分享文案提取链接并且只委托支持该平台的 resolver；
5. 非官方域 Unsupported 且零请求；
6. 非标准端口、带 userinfo 的 URL 在 resolver 前阻止；
7. resolver 非预期异常返回安全消息，不泄漏原始输入；
8. 业务失败映射为稳定可操作状态；
9. 快手分享文案只使用官方 Reader，原样保留其返回商品。

关联测试仍通过：解析器 11、热链 3、Goods 下载 3、并发许可 4、搜索/PDD 网页夹具 6、微信同步 8 等。后端最终打包时间 2026-12-25 10:23:27，说明见日志。Maven/Mockito 动态 agent 提示属于构建环境提示，不是测试失败。

### 4.2 前端

最终 `pnpm.cmd run build`（`frontend` 目录）exit 0，`✓ 1759 modules transformed`，`✓ built in 5.78s`。日志：[frontend-v017-final-build.log](../logs/verification/frontend-v017-final-build.log)。本轮修改了 API 一览条目后重新构建，最终 dist 与 v0.17.0 接口说明一致；仅继续提示已有的大 chunk（主包约 1.13 MB），未引入编译/类型错误。

### 4.3 隔离浏览器 E2E（实际通过）

环境：隔离库 `product_warehouse_e2e_v17`（WSL UbuntuDev / `ms-postgres` / 127.0.0.1:15432），独立后端 18080、Vite 15177、本地 Node HTTP 契约桩 19446；临时媒体与 Goods 均在 `logs/verification/e2e-v017/`，没有污染默认库和正式 Goods。运行脚本 `e2e-v017/ui-v017-share-import.mjs`，日志 [ui-v017-share-import.log](../logs/verification/ui-v017-share-import.log)，结构化结果 [ui-v017-result.json](../logs/verification/e2e-v017/ui-v017-result.json)。

- 结果：**7 checks 全通过，browserErrors=0，退出码 0**；实际检查见下表。
- 界面截图：`docs/screenshots/v0.17-share-private-card.png`（私有卡片错误指引）、`v0.17-share-import-pdd.png`（读取结果）、`v0.17-share-applied-form.png`（应用后表单）。

| # | 检查 | 结果 |
| --- | --- | --- |
| 1 | 商品仓库保留官方商城采集，并新增独立「微信分享导入」按钮 | PASS |
| 2 | 新弹窗独立打开，初始空文本不可读取，未复用旧采集弹窗状态 | PASS |
| 3 | 粘贴微信私有小程序卡片 → `NEEDS_PUBLIC_LINK`，提示如何复制公开网页链接，无商品、无上游请求（桩调用计数保持 1 为预置状态） | PASS |
| 4 | 微信混排分享文案包含拼多多公开链接 → 读取夹具商品，标题「E2E·拼多多详情验收保温杯」、参考价 ¥29.90、3 图 1 视频，保存 Goods 独立目录 | PASS |
| 5 | 桩收到一次带服务端 Cookie 的 `goods.html` 读取，参数 `goods_id=2003001`；本地服务器提供真实像素图、合法格式视频，Goods 下载成功 | PASS |
| 6 | 点击应用到新建表单后，自动填入标题/上架名称/分类家居日用/品牌 E2E 品牌/主图/两详情图/视频/属性 goodsId=2003001；5 个素材字段指向本地 Goods，未自动保存 | PASS |
| 7 | 浏览器控制台无运行时错误；前面用例亦确认应用后表单未自动保存，来源仅作素材采集、不替代用户选择上架平台 | PASS |

E2E 使用的商品图片和视频是本地生成/下载的测试素材，拼多多页面由自写契约桩按公开 SSR 形状返回；**这不是实际拼多多网页在线读取成功的证据**。桩测试也证明服务端携带的是临时测试 Cookie，响应中不回显 Cookie。

### 4.4 最终默认服务 smoke

- 冷启动：detached 方式执行 `一键启动.exe -NoBrowser -NoPause`，启动器日志 `logs/one-click/launcher.log` 显示 10:28:30 后端启动、10:28:38 v0.17.0 就绪、10:28:39 前端就绪、12 秒成功；保留后端 PID 29244 / 前端 PID 30460。
- 只读断言保存在 [runtime-v017-smoke.json](../logs/verification/runtime-v017-smoke.json)：`version=0.17.0`、`health=UP`、`frontendStatus=200`、`frontendTitle=产品仓库`、`login=ok`、产品/店铺读取 code=0、`privateCard.status=NEEDS_PUBLIC_LINK`、`success=false`、`productPresent=false`。通过 Node UTF-8 方式写入，避免 Windows PowerShell 5.1 对中文响应解码造成乱码。
- `/api/hot-products/portals` 仍返回三个可发布平台的官方入口（DOUYIN/WECHAT/KUAISHOU），这是兼容旧采集契约；拼多多「只读链接采集入口」由 `HotCollectDialog.vue` 前端追加，不冒充可发布的 `PlatformType`。
- 默认服务验收未调用真实拼多多商品页、未创建/修改商品、未触发任何真实外部写入。

### 4.5 同一版本 Windows 安装包补充验收（2026-12-25 下午）

安装包不改动应用业务源码与上述后端/前端构建；打包最终 `dist/installer/ProductWarehouse-Setup-0.17.0.exe`（118,748,975 B，SHA-256 `041f5b7414e70e38d138ed77a2338da1501b862f52a79d7f6716fcc8cd9de4f2`）。详细说明与复现见 [INSTALLER.md](INSTALLER.md)。

- 隔离目录静默安装、同目录覆盖：exit 0；`.env` SHA-256、上传/Goods/日志保留标记均保持，脚本更新生效。
- 初次验收发现安装版一直报告未就绪：后端实际已启动，Windows PowerShell 5.1 的 `Invoke-WebRequest` 对 Actuator vendor JSON 返回 `byte[]`，旧脚本直接转 `[string]` 得不到 JSON。修复为判断字节数组后 UTF-8 解码，重建安装包并再次同目录覆盖；最终安装版约 **12 秒 READY v0.17.0**。
- 安装版实际进程来自 `installed/runtime/jre/bin/java.exe` 与 `installed/runtime/node/node.exe`；`/actuator/health=UP`、`/actuator/info.app.version=0.17.0`、前端200「产品仓库」；经安装版前端网关调用 `/api/auth/login`、`/api/products`、`/api/shops` code 0。未写入默认业务数据、未触发外部写入。
- `-Status` 返回 RUNNING exit0；`-Stop` 后 15180/18180 无监听、应用进程停止、数据库容器保留；再次启动 READY，数据 markers 与 `.env` 保留。
- 最终安装包卸载保留模式：程序文件/快捷方式/注册表项/容器移除，业务数据 marker 与 `.env` 保留；重装可恢复可见。`/PURGEDATA=1`：安装目录、专属容器与命名卷均移除。测试安装副本与专属资源已全部清理，交付物仅 `dist/installer` 与源码脚本；默认开发服务另行恢复。
- 环境注意：本机 WSL `UbuntuDev` 曾因无活跃会话挂起导致全部 Docker 容器短暂重启；验收期间已启动保活（PID 记录 `logs/verification/installer-v017/wsl-keepalive.pid`），不是应用/卸载器发出的 down。安装版仍需可用 Docker 引擎与 Compose v2，未在第二台干净机器或代码签名环境中验证。
- 清理后已用根启动器恢复默认开发服务：15:54:17 后端 PID 30712，15:54:31 前端 PID 32144，用时16秒；默认只读 smoke 记录 `logs/verification/runtime-v017-final-restart-smoke.json`：health UP、版本0.17.0、前端200「产品仓库」、admin 登录 product/shops/portals 读取 code 均为0。未修改默认业务数据。

## 5. 未验证范围与已知边界

1. **真实拼多多网页在线读取未验收**：需有效服务端 `APP_PINDUODUO_H5_COOKIE`，且拼多多公开 H5 字段可能变化、可能要求验证、可能只返回部分素材。本版没抓私有接口、没生成反爬 Token、没破解验证码；失败会作为 NEEDS_AUTH / CONTENT_UNAVAILABLE 等显示，不保证每个链接可读。
2. **微信私有小程序卡片不能直接读取**：本版按桌面 HTTP 公开 Reader 边界只接受 http(s) 分享文案或商品链接，不接入微信客户端/私有协议。界面已预留未来「微信小店」能力位置，但本版未宣称完成微信分享解析。
3. **图片/视频只来自实际返回页面**：不会生成未返回的详情图、视频、SKU、库存、规格或已发布证明；平台素材下载后需人工核对，保存商品仍经过现有校验。
4. **快手链接解析依赖官方页面可访问性**；快手关键词搜索开放平台仍需其独立凭据，与本分享链接 Reader 不是同一能力。抖音分享文案在本模块按 unsupported 提示，仍可使用原官方商城采集入口。
5. **未做真实外部发布/同步验收**；微信/快手已有 MOCK/真实适配器边界未在本轮改变。没有新建数据库迁移；默认库和服务运行状态不能被用作真实线上采集成功证明。
6. 最终前端构建晚于隔离 E2E 仅因为补写接口一览条目；E2E 已覆盖新弹窗与后端契约。最终后端 jar 与 E2E 后端使用相同实现；没有额外宣称运行中人工桌面操作验收。

## 6. 证据、归档与清理

- 归档：`docs/VERIFICATION_v0.16.0.md`；前序 v0.15.0、v0.14.0、v0.13.x、v0.12.0、v0.11.0、v0.10.x 等历史报告保留。
- 后端最终日志 `logs/verification/backend-v017-package.log`；最终前端日志 `logs/verification/frontend-v017-final-build.log`；E2E 脚本/结果/日志/截断桩数据 `logs/verification/e2e-v017/` 与 `logs/verification/ui-v017-share-import.log`。
- 临时隔离 Vite/后端/桩已停止；隔离数据库 `product_warehouse_e2e_v17` 已删除；E2E 失败截图已清理。默认服务保持运行，默认库未添加测试商品。
- 复跑测试前确认 WSL Docker 中 `ms-postgres` 健康且 15432 可访问；不要把隔离端口/假凭据带入默认 `.env`。
