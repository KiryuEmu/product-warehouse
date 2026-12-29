# v0.20.0 验证记录 — 下发商品复制本地可编辑 + 商品列表内存/速度优化

> 当前生效版本：**v0.20.0**（2026-12-26）。上一版验证报告归档为 [VERIFICATION_v0.19.0.md](VERIFICATION_v0.19.0.md)（窗口媒体抓取历史）。本报告只记录实际执行的检查；未验证边界见 §5。

## 1. 结论摘要

| 项目 | 最终结果 |
| --- | --- |
| 本轮目标 | ① 上级下发的只读商品可复制成自己名下的本地草稿并自由修改，原商品不变；② 优化商品列表运行路径，降低实体/JSON 装载内存占用并缩短响应。 |
| 复制本地 | 新增 `POST /api/products/{id}/copy-local`（`product:write`）。成员对上级下发商品调用后得到新 `DRAFT`：新商品编号、归属本人、`manageable=true / distributed=false`，内容/SKU/媒体地址/可见微信字段完整复制；原商品版本、标题、价格与下发关系不变。 |
| 隔离边界 | 不复制下发关系、发布/上架任务、`product_listing`、`wechat_sync_job`；复制动作本身**不触发**微信同步。`wechatInfo` 的内部 `_` 上传缓存不带入副本；媒体按 URL 引用共用、不重复落盘。之后显式保存副本仍走现有商品保存流程。 |
| 列表优化 | 列表改为摘要投影（不含大描述/JSON 字段）；SKU 数量/最低最高价/库存用单条聚合查询；下发可见性用子查询；下发标记与用户/组织名只取当前页涉及的 ID。 |
| 性能对照（同机、隔离测试库、合成重数据） | `GET /api/products?size=50` 三回合：优化前 **65.4–79.4 ms / 6 次 query execution / 实体加载 1068 / 集合加载 52**；优化后 **39.7–47.6 ms / 7 次 / 实体加载 18 / 集合加载 2**。中位耗时约 **70.0 → 40.5 ms（约 −42%）**；响应字节仍 34,448。仅此夹具的测量，不是生产压测。 |
| 后端全量测试 | 最终 v0.20.0 代码 `mvn -B test`：**90 tests / 25 类，0 failures / 0 errors / 0 skipped，BUILD SUCCESS**，59.238 s。新增 `ProductLocalCopyIntegrationTest`（2 例）与 `ProductListEfficiencyTest`（1 例）。 |
| 前端构建 | `pnpm.cmd run build` exit 0：**1759 modules，7.49 s**；入口 `index-BvlNL1m-.js` 1,132.02 kB（gzip 376.25 kB），`ProductsView-Cilhvg-B.js` 193.67 kB（gzip 58.94 kB）；仅有既有 >500 kB chunk 提示。 |
| 最终后端产物 | `backend/target/product-warehouse-backend-0.20.0.jar` **69,288,612 字节**，2026-12-26 19:46:40，SHA-256 `068b90334926b4492075b23607c4001aa2a301a56f3ca22f2be2e7a74dc02fb1`。 |
| 隔离 E2E | 真实 v0.20 jar + 测试库（`management_system_test`、显式数据源、同步模式 SYNC、worker 关闭）+ Edge headless：**7 / 7 checks，browserErrors=0**。member 看到上级下发商品 → 确认复制 → 自动打开带入内容的编辑表单 → 改标题保存成功；副本可编辑，原商品版本 0 / 标题 / 价格未变；测试副本与源商品均已清理（leftovers=0）。 |
| 默认实例与 smoke | 一键启动 v0.20.0：19:55:24 → 19:55:39（**14 秒**），后端 PID 10784、前端 PID 1792；后端 `health=UP`、`app.version=0.20.0`，前端 200。`runtime-v020-smoke.json` **8 / 8 全通过**。旧版纯文字分享 UI 回归 **4 / 4**，browserErrors=0。 |
| 安装包 | v0.20.0 重建：`ProductWarehouse-Setup-0.20.0.exe` **118,792,538 字节**，SHA-256 `f0aca4a7ce2c728a6fc5d5d842e7cac0e1c881304a19263947da1b2c9c751b21`；manifest/.sha256/Get-FileHash/EXE ProductVersion 一致。**未重跑安装/覆盖/卸载交互与安装副本内功能验收**。 |

## 2. 目标与实现语义

用户要求：“通过下发获得的商品内容可以复制一份到本地进行修改。优化运行逻辑，降低内存占用的同时提高运行速度”。

- 现有下发仍是 **授权可见关系，不复制、不转移归属**：接收人可见/可发布/可下架，但不能编辑或删除原商品。本轮不改变该只读边界。
- “复制本地”是接收人主动生成一个**归属于自己**的新草稿，之后按普通商品编辑自己的副本。它不是“申请修改原商品”，也不回写原商品；原商品后续变更不会同步到副本。
- 复制接口只对**可见且未归档**的商品生效（可见 = 汇报链数据范围或直接下发给当前用户）；入口在「上级下发」行显示，要求 `product:write`。`MEMBER` 没有 `product:delete`，因此可编辑但不可删除自己或被下发的商品（既有 RBAC 未放宽；测试清理使用管理员）。
- 性能优化只改读取路径与映射，不改列表分页/筛选/排序契约、响应字段或权限结果。

## 3. 实现清单

### 3.1 复制为本地商品（后端）

- `product/api/ProductController.java` 新增 `POST /api/products/{id}/copy-local`（`@PreAuthorize("hasAuthority('product:write')")`，无请求体，返回 `ApiResponse<ProductDetailResponse>`）。HTTP 成功仍为 200 / `code=0`。
- `product/service/ProductService.copyLocal(id, user)`：
  - 可见性：`scope.allows(...)` 或 `product_distribution` 中存在 `(source, currentUser)`；否则 404 `商品不存在或无权访问`。
  - `ARCHIVED` 源返回 400 `已归档商品不能复制为本地商品`；未认证由既有安全链返回 401。
  - 新商品：新 `productNo`、`ownerId=user.id()`、`orgId=user.orgId()`、`status=DRAFT`；新 SKU 行（新主键）保留 skuCode/name/price/stock/attributes。
  - 内容复制：title、listingTitle、listingQuantity、subtitle、categoryName、brand、description、stockCode、mainImageUrl、promoVideoUrl、images、attributes、platformSpecs、listingPlatform、sourcePlatform、sourceProductId、wechatInfo（仅可见字段；`_` 开头内部上传缓存不带入）与 SKU 内容/属性。
  - 新对象默认不带上网络传输身份（`networkUid / origin* / received*` 为空）；不创建 `product_distribution`、`publish_task`、`product_listing`、`wechat_sync_job`；**不调用 `syncWechatOnSave`**。
  - 媒体是字符串 URL；副本与源共用已有素材地址，不复制/转码文件；编辑副本只改副本字段，不改源字段。
- `product/repository/ProductDistributionRepository` 新增 `findByToUserIdAndProductIdInOrderByIdDesc`；`SysUserRepository`/`SysOrgRepository` 新增按 ID 集合的显示名投影查询；`DirectoryService` 新增 `userDisplayNamesByIds` / `orgNamesByIds`。

### 3.2 列表内存/速度优化（后端）

- 新增 `product/repository/ProductSummaryView`（Spring Data 接口投影）：商品列表只选择 summary 所需 16 个列：id、productNo、title、listingTitle、listingQuantity、stockCode、categoryName、brand、mainImageUrl、promoVideoUrl、status、listingPlatform、ownerId、orgId、createdAt、updatedAt；不装载 `description`（TEXT）、`images`、`attributes`、`platformSpecs`、`wechatInfo`、`subtitle`、`source*`、`network*`、`version` 等大/未展示字段。
- 新增 `product/dto/ProductSkuStats` + `product/repository/ProductSkuRepository.summarizeByProductIds`：按当前页商品 ID 一次 `GROUP BY` 聚合 `count(s)`、`min(price)`、`max(price)`、`sum(stock)`，不再为列表加载每个 SKU 实体及其 `attributes`。无 SKU 行时映射回 0/null，列表响应字段语义不变。
- `ProductService.list` 使用 `JpaSpecificationExecutor.findBy(spec, q -> q.as(ProductSummaryView.class).page(...))`；下发范围的 OR 条件改为相关子查询（不再先查全部 `productIds` 再拼 `IN` 列表）；下发标记只查当前页商品 ID；用户/组织名只批量查当前页 owner、下发人、org 涉及 ID。
- `ProductService.get/create/update` 的详情响应同样改用按需显示名查询，不再每次加载全量用户/组织名。
- `ProductListEfficiencyTest` 的 `PRODUCT_LIST_BENCH` 行直接记录 Hibernate 计数器；优化后断言实体加载 <100、集合加载 <10（防止回退）。
- 未改前端依赖/包体；构建产物仍有既有大 chunk 提示。本轮没有数据库迁移（仍 V1–V9），HTTP 端点 +1（59 → **62 = 58 业务 + 4 系统；13 公开 / 49 需鉴权**）。

### 3.3 前端与版本

- `frontend/src/api/product.ts` 新增 `productApi.copyLocal(id)`。
- `ProductsView.vue`：对 `row.distributed && status !== 'ARCHIVED' && product:write` 的行显示「复制本地」按钮（loading/互斥，保留既有下发只读提示原文）；确认框说明会复制内容/SKU/媒体地址、原商品与下发关系不变、不复制发布/上架记录与微信同步状态。确认成功后 toast `已复制为本地草稿 <productNo>，现在可修改并保存`，重新加载列表并自动 `openEdit` 打开新副本的编辑表单。`openEdit` 参数收窄为 `Pick<ProductSummary,'id'>` 以复用详情响应。取消确认/请求失败不写入副本。
- 下发弹窗两处说明更新：接收人可查看/发布/下架，原归属与编辑删除权不变；如需改内容可在自己仓库「复制本地」新草稿。
- `frontend/src/data/apiList.ts` 新增接口条目（权限/参数/响应/语义），API 计数自动 62。
- 版本号：`backend/pom.xml`、`application.yml` `info.app.version`、`backend/Dockerfile` jar 名、`frontend/package.json`、`MainLayout.vue`、`LoginView.vue`、`SetupView.vue` 统一 **0.20.0**。
- **实施注意**：改 `application.yml` 版本时第一次补丁误改了 `version` 缩进，导致 YAML `mapping values are not allowed` 启动失败；已从 v0.19.0 旧 jar 恢复为 `info.app.name/version/description` 同级 4 空格（见 4.4）。这不是最终遗留问题。

## 4. 测试与验收证据

### 4.1 后端全量测试与构建

- 最终 `mvn -B test`（`JAVA_HOME=E:\JDK\Java 21`、`MAVEN_OPTS=-Xms64m -Xmx640m`，服务已停）：`logs/verification/backend-v020-test.log`，**90 tests / 25 类 / 0 failures / 0 errors / 0 skipped，BUILD SUCCESS，59.238 s**。旧 87 例全部通过；新增：
  - `ProductLocalCopyIntegrationTest` 2 例：① 下发→复制→内容/SKU/wechatInfo `_` 清理/无任务记录/列表标记→成员 PUT 改标题与价格→源版本/标题/价格不变、成员仍不能删除（403）；② 未认证 401、非下发不可见 404、未知 ID 404、已归档源 400，且失败未创建任何商品。
  - `ProductListEfficiencyTest` 1 例：隔离测试库临时造 60 个重商品（每件 20 SKU、约 6,000 字符描述、20 图 URL、60 属性、40 微信字段、3 平台规格），`size=50` 三回合测 Hibernate 统计并校验响应摘要与断言阈值；清理自己创建的商品/SKU。
- 聚焦测试日志 `v020-copy-focused-test.log`：`ProductLocalCopyIntegrationTest` 2 + `ProductListEfficiencyTest` 1 通过；另有 `perf-v020-baseline-test.log`（优化前同夹具）与 `perf-v020-after-projection-test.log`（投影改造后）。
- 最终打包 `mvn -B -DskipTests package` 成功：`logs/verification/backend-v020-package.log`；jar **69,288,612 B**，2026-12-26 19:46:40，SHA-256 `068b90334926b4492075b23607c4001aa2a301a56f3ca22f2be2e7a74dc02fb1`。jar 构建晚于 YAML 修复；之后重跑 package 因内容不变复用同一产物哈希。

### 4.2 内存 / 速度前后对照（实证）

夹具：隔离测试库，60 个重商品 × 20 SKU，只取最新一页 50 条；先 warm-up，再测 3 回合；日志 `perf-v020-baseline-test.log` 与 `backend-v020-test.log` 的 `PRODUCT_LIST_BENCH` 行。响应 JSON 仍 34,448 字节（50 条 summary 字段一致）。

| 指标（3 回合） | 优化前 v0.20 基线（原列表逻辑，版本号未改时） | 优化后最终 v0.20.0 | 说明 |
| --- | --- | --- | --- |
| 响应耗时 | 79.4 / 70.0 / 65.4 ms；中位 **70.0 ms** | 47.6 / 40.5 / 39.7 ms；中位 **40.5 ms** | 测试机单实例 MockMvc + 同步计时；约 −42% 中位耗时，非生产保证 |
| Hibernate entity loads | **1068** | **18** | 18 为安全主体/角色等固定加载；50 个 Product + 1000 个 ProductSku 实体不再为列表 hydrate（−98.3%） |
| collection loads / fetches | **52 / 2** | **2 / 1** | 不再初始化每个商品的 SKU 集合（@BatchSize 批量查询也省掉） |
| prepare statements / query executions | 9 / 6 | 9 / 7 | 总语句数相同；HQL 计数器增加 1（SKU 聚合查询并入，替代将 SKU 实体集合进内存） |
| max query time（Hibernate 统计，ms） | 14 / 11 / 12 | 3 / 1 / 1（最终回合） | 单次 SQL 最大值显著下降 |
| 响应摘要正确性 | 50 条、skuCount=20、stock=2000、min=10.00、max=10.95 | 同左，三回合断言通过 | 字段和值未改变 |

> 指标边界：这是本机同库夹具对照，以 Hibernate 计数器与 HTTP/MockMvc 耗时衡量；**不是**生产负载、P95/P99 或并发吞吐。没有测前端堆内存；没有降低 JVM 默认堆/常驻 RSS 的改动。优化收益来自减少数据库读取列/实体/集合与映射工作。

### 4.3 API 真实浏览器 E2E（7/7）

- 为了不触碰默认库已有微信凭据，正式 E2E 使用 `management_system_test` 隔离库（测试库当时 `shop_wechat_credential=0`）：真实 v0.20.0 jar，显式 `--spring.datasource.url=jdbc:postgresql://127.0.0.1:15432/management_system_test --spring.datasource.username=pw_admin --spring.datasource.password=...`（值只在启动参数中，不写文档），`--app.wechat.sync-mode=SYNC --app.wechat.sync-worker-enabled=false --app.publish.worker-enabled=false --app.goods.download-enabled=false`，Vite dev `127.0.0.1:5173` 代理到它；Edge headless 独立 profile，端口 9367，1440×1200。
- 脚本 `logs/verification/e2e-v020/ui-v020-local-copy.mjs` → `logs/verification/e2e-v020/ui-v020-local-copy-result.json`、`logs/verification/ui-v020-local-copy.log`，**7 / 7 checks，browserErrors=0，exit 0**。
- 7 项 checks：
  1. 夹具：leader 新建商品（ready、2 SKU、带完整可见 `wechatInfo`）并下发给 member，`created=1`。
  2. member 搜索标题后仅 1 行：有「上级下发」徽标与原只读提示；该行按钮仅「查看状态 / 发布 / 下架 / 复制本地」，无编辑/删除。
  3. 确认框标题「复制为本地商品」：说明复制内容/SKU/媒体地址、原商品与下发关系不变、不复制发布/上架记录与微信同步状态。
  4. 点击「复制为本地草稿」后自动出现唯一「编辑商品」弹窗：标题/上架名称一致，2 个 SKU 名称/价格（99.50、109.50）/属性与通用属性、微信字段带入。
  5. 后端副本状态：`ownerId=member`、`status=DRAFT`、`manageable=true`、`distributed=false`、标题/SKU 一致；源仍 `manageable=false`、`distributed=true`。
  6. 在 UI 输入新标题点「保存修改」成功，编辑弹窗关闭、列表刷新显示新标题；API 读取副本标题已更新、仍归 member 可管理；源标题/版本（0→0）/价格未变，仍只读下发。
  7. 浏览器会话无运行时错误。
- 截图：`docs/screenshots/v0.20.0-local-copy-entry.png`（member 筛选后的上级下发行，复制本地按钮）、`v0.20.0-local-copy-edit.png`（确认后自动打开的编辑表单，含「已复制为本地草稿」toast）、`v0.20.0-local-copy-edited.png`（保存后列表）。
- 清理：E2E `finally` 用 admin 删除副本与源；测试库 `title like '本地副本E2E-%'` 计数 **0**（清理后 `test_products=72` 为库中原有测试数据）。
- 一次尝试说明：中途曾用 `--spring.profiles.active=test` 启动打包后的 jar，但 `src/test/resources/application-test.yml` 不在可执行 jar，profile 实际仍连默认库；创建夹具请求在微信校验（主图≥3）返回 502，事务回滚。随后立即停止该临时实例并核对默认库计数/标题无 E2E 残留（products=5、distributions=2、jobs=3、listings=1、leaked_e2e_products=0）；正式 E2E 改用上文明示数据源参数并已验证 Flyway 连接 `management_system_test`。默认库最终没有新增/删除任何商品。

### 4.4 默认实例、smoke 与回归

- `application.yml` 修复后 `mvn package` 成功，`一键启动.exe -NoBrowser -NoPause` 于 19:46:41 首次成功起 v0.20.0（后端 PID 24376/前端 14948）；后来为隔离 E2E 停掉，最终 19:55:24 → **19:55:39（14 秒）**重新起默认 v0.20.0：后端 PID **10784**、前端 PID **1792**；8080/5173/15432/16379 LISTEN；`/actuator/health=UP`、`/actuator/info app.version=0.20.0`。
- `runtime-v020-smoke.mjs` → `runtime-v020-smoke.json`：`allPassed=true`，**8 项**：healthUp、version0200、frontendOk（200/标题产品仓库）、loginOk（admin）、readApisOk（products/shops code0）、summaryProjectionOk（items 均有 skuCount/stockQuantity/manageable/distributed/minPrice/maxPrice，且不含 description/attributes/platformSpecs/wechatInfo）、distributionStillVisible（member 视角仍有 distributed=true 行）、portalPlatformsOk（DOUYIN/KUAISHOU/WECHAT）。smoke 只做登录+只读 GET；默认库当前 productCount=5（含既有运营/历史数据）。
- 旧 `e2e-v017/ui-v0171-plaintext.mjs` 在最终默认 v0.20.0 复跑：`ui-v0171-plaintext.log` **4 / 4，browserErrors=0**（微信分享导入弹窗及纯文字行为未回归，截图重写为 v0.17.1-*）。后端全量 90 例含分享导入/窗口解析/缓存定位/同步/发布/网络/店铺等旧套件全部通过。
- **未重跑**：真实微信窗口媒体 E2E（`ui-v019-ks-window-media.mjs`）、真实 Goods 重下载；本轮未改 helper/WeChat 窗口/媒体下载代码。仅依赖既有 v0.19.0 记录与全量单测覆盖。

### 4.5 构建与安装包

- 前端最终 `pnpm.cmd run build`（`NODE_OPTIONS=--max-old-space-size=1536`）exit 0：`logs/verification/frontend-v020-build.log`；1759 modules，7.49 s；`dist/assets/index-BvlNL1m-.js` 1,132.02 kB / gzip 376.25 kB，`ProductsView-Cilhvg-B.js` 193.67 kB / gzip 58.94 kB，`ProductsView-f2Xwt7Xl.css` 51.89 kB / gzip 9.36 kB，`index-CnTUslNi.css` 370.62 kB / gzip 50.46 kB。仍有既有的 >500 kB chunk 警告。与 v0.19.0 入口大小基本一致（未做 Element Plus 按需拆包）。
- `scripts/build-installer.ps1` 单独运行（服务已停，`JAVA_TOOL_OPTIONS=-Xmx256m -XX:ReservedCodeCacheSize=64m`）exit 0：`logs/verification/installer-v020-build.log`。产物 `dist/installer/ProductWarehouse-Setup-0.20.0.exe` **118,792,538 字节**（113.3 MiB），SHA-256 `f0aca4a7ce2c728a6fc5d5d842e7cac0e1c881304a19263947da1b2c9c751b21`；`.sha256` 与 Get-FileHash 一致；manifest version=0.20.0、bytes=118792538、stagedPayloadBytes=226,402,996、builtAtUtc=2026-12-26T11:55:19.4150905Z；EXE ProductVersion/FileVersion=0.20.0、ProductName=产品仓库管理系统。
- 安装版内的复制本地/列表优化未在安装副本实机验收；**未重跑** v0.20.0 静默安装/覆盖保留数据/卸载；v0.17.0 历史安装记录仍见 [INSTALLER.md](INSTALLER.md)。
- 文档一致性：`node logs/verification/check-doc-links-v0131.mjs` → `logs/verification/doc-links-v020.log`：**27 files / 384 localLinks / broken []**；`frontend/src/data/apiList.ts` 中 method 条目 **62**、`docs/API_LIST.md` 总表 1–62 行对应，且含 `POST /api/products/{id}/copy-local`。

## 5. 未验证范围与已知边界

1. **副本非联动**：副本是独立商品，不跟随源商品后续编辑/删除；没有“合并回原商品”或“同步更新源”的能力，符合“复制一份本地修改”的语义。源删除不影响副本（媒体按 URL 共用，应用不因删除商品清理 Goods）。
2. **保存副本仍可能触发既有微信同步**：复制请求本身不创建同步任务/不调微信；但用户之后点击「保存修改」时，`ProductService.update → syncWechatOnSave` 仍按现有流程，对已配置凭据的启用微信店铺校验并同步（默认库有 1 条既有凭据；本轮 UI E2E 在无凭据测试库避免触发）。因此“本地草稿”不等于“以后保存永不联网”；如需完全不外发微信，应使用无微信凭据/离线环境或后续单独开关（未实现）。
3. **RBAC 未变**：复制需 `product:write` 且源可见未归档；入口只在「上级下发」行显示。MEMBER 仍无 `product:delete`，不能删除副本；上级/管理员可删除自己/下辖范围的副本。副本属于 member 后，有 `product:distribute` 的上司可将其再次下发（与普通商品一致）。
4. **性能数据有限**：只测单机 MockMvc、隔离库、60 个合成重商品、3 回合；未测并发、长稳、真实生产数据、V8/JVM 堆 RSS、前端内存与 LCP/INP；没有把服务默认堆改小。列表投影依赖 16 个字段与 `ProductSummaryView` 属性名一致；若以后 summary 要新增字段需同步投影 + Native/JPQL 映射与测试。
5. **wechatInfo 复制范围**：复制可见字段（title/shortTitle/headImages/categoryIds/attributes/…）；`_` 开头内部上传缓存不带入，因此副本首次保存同步可能需要重新上传素材。不同微信账号的媒体/地址有效性未在真实凭据下验证。
6. **无新迁移**：V1–V9 不变；`networkUid/origin*/received*` 在新副本为空，不是跨设备导入记录。端点计数 **62（58 业务+4 系统；13 公开 / 49 需鉴权）**。前端接口一览已加条目。
7. **浏览器回归有限**：已验证本地副本流程、纯文字分享、只读 smoke；未逐一重跑历史所有 E2E（v0.10–v0.19 UI 弹窗/发布/网络/安装版）。全量后端 90 例通过提供旧业务单测回归保护。

## 6. 证据、归档与清理

- 归档：`docs/VERIFICATION_v0.19.0.md`（旧当前报告）；更早的 `VERIFICATION_v0.18.0.md`、`v0.17.1` 等保留。插件文档 [WECHAT_KUAISHOU_WINDOW_PLUGIN.md](WECHAT_KUAISHOU_WINDOW_PLUGIN.md) 仍为 v0.19.0 当前插件说明，本轮未改插件代码。
- 新证据：`logs/verification/backend-v020-test.log`、`v020-copy-focused-test.log`、`perf-v020-baseline-test.log`、`perf-v020-after-projection-test.log`、`backend-v020-package.log`、`frontend-v020-build.log`、`installer-v020-build.log`、`runtime-v020-smoke.mjs/json`、`e2e-v020/ui-v020-local-copy.mjs`、`e2e-v020/ui-v020-local-copy-result.json`、`ui-v020-local-copy.log`、`ui-v0171-plaintext.log`。
- 截图：`docs/screenshots/v0.20.0-local-copy-entry.png`、`v0.20.0-local-copy-edit.png`、`v0.20.0-local-copy-edited.png`；旧的 v0.19.0 真实窗口截图保留。
- 清理：E2E 临时副本/源用 admin API 删除，测试库 `本地副本E2E-%` 残留 0；默认库最终商品 5、下发 2、任务 3、listing 1（仅只读 smoke/login，无业务写；尝试误连默认库的创建已在事务回滚）。Edge 临时 profile 已清理，临时隔离 java/node（PID 29444/20300 等）已停止，最终默认服务为 10784/1792。没有把微信凭据、令牌或密码写入报告。
