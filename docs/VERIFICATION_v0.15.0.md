# v0.15.0 验证记录 — 库存商品不强制选择上架平台，上架必须选择对应平台

> 日期：2026-12-24。当前版本 v0.15.0；上一版记录归档在 [VERIFICATION_v0.14.0.md](./VERIFICATION_v0.14.0.md)，更早记录见文末历史归档链接。本记录只陈述实际完成并核对过的内容；本地契约桩、人工网页观察和真实商户联调分别标注，不混称。

## 1. 本次改动

- 商品模型新增独立可空字段 `listingPlatform`，与只表示采集出处的 `sourcePlatform` 解耦。允许值仅为 `DOUYIN`、`WECHAT`、`KUAISHOU`，新建/编辑仓库库存时都可以不选择，也可以先保存库存后补充。
- PostgreSQL 与 MySQL 各自新增 `V9__product_listing_platform.sql`，为 `product` 表增加可空 `listing_platform VARCHAR(32)`；历史数据为 `NULL`，不根据来源或已有店铺猜测平台。后端 SQL 映射、详情、列表、创建与修改请求同步支持该字段；省略仍兼容，传入非法平台由枚举绑定拒绝为 HTTP 400。
- `POST /api/tasks/publish` 创建任务前检查商品上架平台：`null` 返回 HTTP 400「商品尚未选择上架平台，请先编辑商品并在「上架平台」中选择目标平台，再创建发布任务」；有值时为该平台且启用的店铺逐个创建任务，平台不匹配的店铺不建任务并进入 `skipped`，原因写明商品平台与店铺平台。下架 `/delist` 仍按已有上下架记录/店铺语义处理，不要求先选上架平台。
- 前端通用商品表单新增「上架平台」可空下拉，包含抖音小店、微信小店、快手小店和库存占位；详情回显、更新请求与清空操作贯通。商品列表在名称下显示「上架平台：快手小店」或「上架平台：未选择（仅库存）」。发布弹窗提示当前上架平台，只显示匹配的已启用店铺；未选平台时不能继续创建，提示先设置。
- 未新增 HTTP 路径、未修改权限或 `PlatformType` 发布平台集合；拼多多仍只用于选品采集，不能被误设为上架平台。抖音/快手未配置真实适配器的 MOCK 边界未变；微信已有真实适配器路径未改。

## 2. 后端自动化

最终全量命令：在 `backend` 目录执行 `mvn -B test`（JDK 21，Maven 3.9.16；测试数据库 `127.0.0.1:15432/management_system_test`）。

- 日志：`logs/verification/backend-v015-tests.log`。
- **61 tests / 18 个测试类，Failures: 0，Errors: 0，Skipped: 0，BUILD SUCCESS。**
- 新增 `ProductListingPlatformIntegrationTest` 1 例：创建时省略平台成功并保持 `null`；非法平台值拒绝；未选择平台直接发布返回 HTTP 400 且没有任务残留；选择平台后只为匹配平台店铺创建任务、其他平台店铺被跳过且原因明确。
- 其余回归通过：`HotSearchIntegrationTest` 4（v0.14 拼多多移动网页 `rawData` 映射、显式广告过滤、缺会话/验证页/过期不泄漏 Cookie；快手契约保留）；`WechatSyncOutboxIntegrationTest` 1；`GoodsMediaDownloadConcurrencyTest` 4；`WeChatProductSyncIntegrationTest` 8；`WeChatAccountCatalogIntegrationTest` 1；`OfficialProductParserTest` 11；其余账号/权限/媒体/发布/网络模块用例保持通过。
- 测试类逐项计数见日志与 `backend/target/surefire-reports/`；`auth-agent` 未改动且本轮未重跑（历史 2 tests）。

## 3. 最终打包与前端构建

- 后端最终打包命令 `mvn -B -DskipTests package` 成功，日志 `logs/verification/backend-v015-package.log`；由于只在界面徽标层做了不涉及后端的改动并重编前端，后端全量测试先于增量打包执行，源码一致。最终产物 `backend/target/product-warehouse-backend-0.15.0.jar`，**69,217,134 字节，2026-12-24 20:35:13**。
- 前端最终 `pnpm.cmd run build`（vue-tsc + Vite）成功，日志 `logs/verification/frontend-v015-build.log`：**1756 modules transformed，built in 7.91 s**。仅保留已有主包超过 500 kB 的体积提示，未新增依赖或宣称完成按需拆包。最终构建包含上架平台下拉、列表徽标和发布筛选文案。
- 版本资源：`backend/pom.xml`、`backend/Dockerfile` COPY、`backend/src/main/resources/application.yml`、`frontend/package.json` 及前端布局/登录/初始化可见版本均更新为 0.15.0。

## 4. 隔离浏览器验收

### 4.1 环境与隔离措施

- Edge headless（1440×1200）→ Vite `127.0.0.1:15176` → 隔离后端 `127.0.0.1:18082` → 本地契约桩；独立数据库 `product_warehouse_e2e_v15`（仅初始演示种子和本脚本创建的商品）、隔离 `uploads` / `Goods`、临时测试 JWT 与加密密钥、`APP_WECHAT_WORKER_ENABLED=false` 等。没有连接默认运行库进行写入。
- 首次运行时脚本错误读取了不存在的响应字段（应为 `skus` 数组），不是产品失败；修正脚本后重置隔离库重跑。另在首次失败运行中尝试清理测试夹具时微信同步任务进入队列，接口返回删除保护 409。最终的正式证据来自重新创建隔离库后的干净运行；旧隔离库已删除。未改动默认库的数据。
- 脚本与数据：`logs/verification/e2e-v015/ui-v015-listing-platform.mjs`、`ui-v015-result.json`；运行日志 `logs/verification/ui-v015-listing-platform.log`。
- **最终结果：14 / 14 项检查通过，browserErrors=0，E2E v0.15 LISTING PLATFORM PASS。** 证据运行时间 2026-12-24T12:39:23Z–12:39:28Z，测试商品 ID=4（仅存在于已删除的隔离库）。

### 4.2 实际通过的用户路径

1. 只读初始商品，确认默认演示商品均未指定上架平台。
2. 通过表单/API 创建库存夹具 `E2E-v015-库存商品`，不选上架平台，创建成功且 `listingPlatform=null`、`sourcePlatform=null`；SKU 已保存。
3. 对未选平台商品调用发布，HTTP 400，文案明确要求先设置上架平台；发布任务列表无残留。
4. 打开商品仓检验列表实际显示「上架平台：未选择（仅库存）」。
5. 打开编辑弹窗，下拉显示抖音小店 / 微信小店 / 快手小店，初始不预选平台；选择快手小店并保存。
6. 刷新后 API 与页面均保留 `listingPlatform=KUAISHOU`、`sourcePlatform=null`，SKU 仍为原有项；列表显示「上架平台：快手小店」。
7. 打开发布弹窗：对快手商品只列出匹配平台的启用店铺「快手小店·二组好物」（KUAISHOU），不显示抖店或微信店；说明文案明确当前平台。
8. 选择该店铺创建，结果「已创建 1 / 已跳过 0」，任务 API 只有 1 条：商品 ID 4、平台 KUAISHOU、店铺 ID 3、类型 PUBLISH、状态 PENDING。
9. 直接向后端发布接口传入同一商品 + 抖音店铺，返回 `created=[]`，`skipped` 原因「上架平台不一致：商品选择的是「快手小店」，该店铺属于「抖音小店」」；没有跨平台错投任务。
10. 全程控制台无运行时错误。

截图（已目视核对）：

| 场景 | 截图 |
| --- | --- |
| 未选择平台的库存商品（干净重跑后的列表） | [v0.15-inventory-list.png](./screenshots/v0.15-inventory-list.png) |
| 编辑弹窗选择快手小店 | [v0.15-edit-platform-selected.png](./screenshots/v0.15-edit-platform-selected.png) |
| 保存后列表显示上架平台 | [v0.15-list-platform.png](./screenshots/v0.15-list-platform.png) |
| 发布弹窗只列匹配平台店铺 | [v0.15-publish-matching.png](./screenshots/v0.15-publish-matching.png) |
| 创建 1 条发布任务，0 条跳过 | [v0.15-publish-task-created.png](./screenshots/v0.15-publish-task-created.png) |

### 4.3 清理

最终 E2E 完成后，逐项核对命令行并停止隔离的 Java 后端（PID 18812，18082）与 Vite（PID 13000，15176）；DROP 独立数据库 `product_warehouse_e2e_v15`。18082 / 15176 / 9358 无残留监听，隔离测试商品与任务随库删除。保留脚本、结果 JSON、日志和截图作为证据。默认运行服务在验收前已不存在，需以最终 v0.15.0 一键启动结果为准（见 §6）。

## 5. 真实边界与未完成项

- **上架平台功能**：通过后端集成测试和隔离真实浏览器端到端验证；MySQL V9 仅代码同步，未实机执行；未验证所有细分 MOCK/真实适配器的发布结果，但平台筛选发生在适配器分发之前，已通过接口和任务记录验证不会向错误平台建任务。
- **拼多多关键词搜索（v0.14.0，保持不变）**：真实登录 Chrome 中已人工观察 `search_result.html?search_key=保温杯` 返回保温杯商品及首屏 SSR `rawData` 字段；后端已按真实字段映射并有本地脱敏夹具测试。默认后端没有有效 `APP_PINDUODUO_H5_COOKIE`，仍只返回登录壳/提示，因此**不宣称服务端已用真实登录会话成功搜索或采集**。没有破解验证码、没有调用私有分页 API，不保证长期站点兼容；会话仅来自服务端私密配置。
- **快手关键词查找**：官方开放平台 API 适配保留，但默认缺 `APP_KUAISHOU_APP_KEY / APP_KUAISHOU_SIGN_SECRET / APP_KUAISHOU_ACCESS_TOKEN`，未用真实商户完成线上验收。
- **微信小店同步（历史功能）**：默认库有已配置商户店；本轮未执行任何真实微信写入/上架验收。历史真实验证仅观察到视频分片 45002 并完成对应 1MiB 修复；之后的完整重传、审核结果未确认。
- **开源选品项目调研**：见 [OPEN_SOURCE_SOURCING_RESEARCH.md](./OPEN_SOURCE_SOURCING_RESEARCH.md)。当前检索到候选（pdd-relay、OpenCLI 等）并记录许可、依赖与适配成本；未把第三方 CLI/浏览器扩展作为本系统运行依赖，未声称发现可直接无配置替代本项目采集链的成熟项目。上架平台只接受本系统现有发布枚举，拼多多仅采集。
- 认证助手、Docker 8088 镜像、真实多机网络未在本轮重新验证；未新增外部服务或真实密钥。

## 6. 最终默认启动验收

- 最终使用项目根 `.\一键启动.exe -NoBrowser -NoPause` 冷启动成功，日志 `logs/verification/launcher-v015-smoke.log`：20:42:18 开始，PostgreSQL/Redis 健康，20:42:20 启动后端 PID **7780**，20:42:30 就绪为 **v0.15.0**；启动前端 PID **28396**，20:42:31 前端就绪，约 13 秒；服务保留运行在 <http://127.0.0.1:5173/> / `http://127.0.0.1:8080`。
- 后续以独立进程冷启动并保留最终服务：后端 PID **30096**（8080）/ 前端 PID **2160**（5173）；执行 `一键启动.exe -NoBrowser -NoPause` 复用检测成功（0 秒，`logs/verification/launcher-v015-reuse.log`）。最终保留实例上运行的只读 smoke 脚本 `logs/verification/runtime-v015-smoke.mjs`，结果 `logs/verification/runtime-v015-smoke.json`：**13 / 13 通过**。健康 UP、`/actuator/info.app.version=0.15.0`、前端 200、管理员登录成功、商品分页 4 条且每项含独立 `listingPlatform`（历史值均为 `null`，符合 V9 不回填猜测）、商品详情同时返回 `listingPlatform=null` / `sourcePlatform=WECHAT` 且 SKU 1 可读，证明 V9 读取链路与响应字段已装配；公开链接三平台入口保留、搜索渠道状态可诊断、无凭据泄漏。
- smoke 只读，未在默认库创建/修改/删除商品，未调用真实平台发布。未选平台发布的 HTTP 400 与跨平台跳过已由隔离自动化及浏览器 E2E 验证（§2/§4），没有向默认库写入测试数据。默认库现有商品都未指定上架平台，因此并不会被发布到任何 MOCK 或真实店铺；运营上架前需先编辑选择平台。

## 7. 历史归档

- [v0.14.0：拼多多网页版搜索](./VERIFICATION_v0.14.0.md)
- [v0.13.1：拼多多来源入口](./VERIFICATION_v0.13.1.md)
- [v0.13.0：异步同步/重试/自动定位](./VERIFICATION_v0.13.0.md)
- [v0.12.0：来源主页与性能优化](./VERIFICATION_v0.12.0.md)
- [v0.11.0：关键词查找与批量带入](./VERIFICATION_v0.11.0.md)
- [v0.10.1：微信规则/Goods/视频分片热修复](./VERIFICATION_v0.10.1.md)
- [v0.9.0](./VERIFICATION_v0.9.0.md)、[v0.8.0](./VERIFICATION_v0.8.0.md)
