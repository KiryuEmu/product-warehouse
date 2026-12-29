# v0.12.0 验证记录：来源主页修正、响应与模块化优化

- 记录日期：2026-12-23（Asia/Shanghai）。
- 适用版本：v0.12.0；上一版原始记录已归档为 [VERIFICATION_v0.11.0.md](VERIFICATION_v0.11.0.md)。
- 本轮范围：把快手小店 / 拼多多关键词搜索候选的来源链接改为对应商城主页；在不改变外部业务语义的前提下降低响应体积、数据库重复读取和后台轮询开销；整理 HTTP 公共边界并对全项目进行模块化 / 性能审计。
- 验证边界：真实快手、拼多多、微信开放平台均**未用真实商户凭据联调**。本文证明的是自动化测试、本地 HTTP 契约桩与隔离浏览器流程，不证明真实平台权限、线上字段变更或最终审核结果。

## 1. 最终结果摘要

| 检查 | 最终结果 | 证据 |
| --- | --- | --- |
| 后端测试 / 打包 | **53 tests / 15 个测试类，0 failures / 0 errors / 0 skipped，BUILD SUCCESS**；总耗时 49.084 s | `logs/verification/backend-v012-package.log` |
| 后端最终产物 | `backend/target/product-warehouse-backend-0.12.0.jar`，**69,184,280 字节**，2026-12-23 21:22:12 | Maven 与文件元数据 |
| 前端类型检查 / 生产构建 | 成功，**1752 modules，6.92 s**（文档补充后最终重编）；只有既有 chunk 体积提示 | `logs/verification/frontend-v012-final-build.log` |
| 搜索契约测试 | 3 例通过，更新主页来源与同标题独立 Goods 目录断言 | `HotSearchIntegrationTest` |
| 隔离 Edge E2E | **26 / 26 checks 通过，browserErrors=0**；测试商品 ID 4、5 已清理 | `logs/verification/ui-v012-search.log`、`logs/verification/e2e-v012/ui-e2e-result.json` |
| 默认启动 smoke | 健康 UP；版本 **0.12.0**；admin 登录成功；4 商品列表 gzip 993 字节 / 解码后 2,680 字节，**-62.9%**；前端 200 | `logs/verification/runtime-v012-smoke.json` |
| 数据迁移 | 无新增，仍为 V1–V7 | 源码与 Flyway 日志 |
| 认证助手 | 本轮未修改，2 tests 未重跑 | 既有记录 |

## 2. 自动化测试

命令（后端目录，本机 Java 21；先停止占旧 jar 的运行进程）：

```powershell
$env:JAVA_HOME='E:\JDK\Java 21'
& 'D:\dev-tools\apache-maven-3.9.16\bin\mvn.cmd' -B clean package
```

最终 Maven 退出码 0；Surefire 汇总 `Tests run: 53, Failures: 0, Errors: 0, Skipped: 0`。15 个测试类为 `UuidV7Test`、`CredentialCipherTest`、`GoodsMediaIntegrationTest`、`HierarchyDistributionIntegrationTest`、`OfficialHotProductLinkIntegrationTest`、`OfficialProductParserTest`、`NetworkTransferServiceTest`、`ProductMediaIntegrationTest`、`PublishFlowIntegrationTest`、`SecurityIntegrationTest`、`ShopDistributionIntegrationTest`、`WeChatAccountCatalogIntegrationTest`、`WeChatCredentialIntegrationTest`、`WeChatProductSyncIntegrationTest`、`HotSearchIntegrationTest`。

本轮回归重点：

1. `HotSearchIntegrationTest` 仍为 3 例：快手签名 / 当前页游标翻页、拼多多 MD5 / `list_id` 翻页和字段映射、批量采集 / 会话 / 权限边界。
2. 快手、拼多多搜索结果 `sourceUrl` 现在分别严格等于 `https://www.kwaixiaodian.com/`、`https://mobile.yangkeduo.com/`，不是旧推测详情地址。
3. 测试给同一映射分布加入同标题、不同 ID 的拼多多候选，确认旧详情身份只用于后端 Goods 目录 hash，两个候选落入不同目录，返回的 `sourceUrl` 仍是首页；重复采集同一商品复用缓存不重复下载。
4. 签名、价格分→元、64 位 ID 字符串、会话过期 410、非法平台 / 关键词 / 游标、未知或跨平台 externalId 零下载、未认证 401/403 保持通过。
5. 既有 Goods / 微信 / 网络 / 发布 / 权限等测试继续通过；`Product.skus` 批量加载、目录显示名投影、压缩配置未改变序列化契约。

测试环境：隔离宿主使用 WSL `UbuntuDev` 内 Docker 的 PostgreSQL 测试库（端口 15432）；首次执行 focused 时数据库端口未开放，启动基础设施后通过。未向默认开发库写入测试商品。

## 3. 前端构建

- 命令：`pnpm.cmd run build`（`frontend/`）。
- 结果：`vue-tsc` 与 Vite 均成功；1752 modules，6.92 s，exit 0（最终重编日志 `logs/verification/frontend-v012-final-build.log`）。
- 保留的构建告警：Element Plus / 主入口 chunk 大于 500 kB。本轮未新增依赖、未做激进按需拆包，避免在缺少真实低端设备基准时引入图标 / 样式遗漏风险；审计报告给出分阶段验证方案。
- 本轮修改的 v0.12 文件：`frontend/src/components/HotSearchPanel.vue`、`frontend/src/views/ProductsView.vue`、`frontend/src/stores/network.ts`、`frontend/src/layout/MainLayout.vue`、`frontend/src/views/NetworkView.vue`、`frontend/src/views/InboxView.vue` 与前端版本元数据。源码构建为最终版本，供默认 Vite 开发入口使用。

## 4. 隔离浏览器验收（v0.12.0）

### 4.1 环境

- 新复制并调整的脚本与证据目录：`logs/verification/e2e-v012/`；前端脚本 `ui-e2e.mjs`，来源桩 `stub.mjs`，微信桩沿用 `e2e-v010/wechat-stub.mjs`（写日志到本轮目录）。
- 栈：Edge headless 通过 CDP 操作 Vite `15174` → 隔离后端 `18081`（最终 0.12.0 jar）→ 本地搜索契约桩 `19445` / 微信契约桩 `19446`。
- 数据：临时库 `product_warehouse_e2e_v12`、隔离 `Goods` / `uploads`、临时伪凭据、本地 PNG/MP4 夹具。完成后删除临时库、停止隔离进程；未使用真实平台密钥。

### 4.2 最终结果

`ui-e2e-result.json` 为 **26 项 checks 全 true，browserErrors=[]，createdIds=[4,5]**。退出码 0，`logs/verification/ui-v012-search.log` 末尾 `E2E UI PASS`。测试脚本 `finally` 已删除创建的品牌测试商品；新测试库也已整库删除。

新增 / 更新的检查：

- 快手关键词结果均显示「打开商城首页」，每条链接的 href 是 `https://www.kwaixiaodian.com/`，在新窗口打开并带 `noopener noreferrer`。
- 拼多多关键词结果同样显示「打开商城首页」，href 是 `https://mobile.yangkeduo.com/`。
- 来源链接文字不再展示推测商品详情 URL，也不再使用旧的 `goodsId` / `goods_id` 详情地址。

原有流程回归通过：

- 弹窗保留官方链接入口并新增关键词模式，空关键词禁用搜索。
- 快手首页返回结果、显示价格 / 原价 / 佣金率 / 店铺 / 销量；加载更多去重并跨页保留已选项。
- 选两件采集：文件保存到不同 Goods 目录，第一件带入新建表单；通用主图 / 图库 / 视频与微信头图 / 详情图优先使用本地素材。
- 两平台各选择两件，共实际创建并保存四件隔离商品；快手连续保存两件、拼多多支持跨页批量新建且 `sourcePlatform=null`，退出批次后剩余未保存数量如实提示。
- 批量创建过程统一刷新商品列表后，第二件自动载入与批次状态正常；编辑已有商品时关键词模式只提示不会覆盖规格，原官方链接采集路径保留。

### 4.3 验证环境事件（非产品缺陷）

本机约 16 GB 内存，首轮隔离浏览器运行时触发 Node `Zone Allocation failed - process out of memory` 与后续 Java 本地内存不足，产生隔离进程崩溃文件（已清理）。这不是断言失败，也不是应用返回的业务错误。处置：停止当次隔离与默认服务释放内存后，用较小堆参数重启隔离后端 / Vite，再次运行同一最终 jar 与浏览器脚本全部通过。生产容量不能由本次复验推断；审计报告没有把“浏览器通过”当性能基准。

## 5. 默认入口与最终运行状态

- 最终产物打包后，通过根 `一键启动.exe -NoBrowser -NoPause` 启动；启动器日志显示等待就绪后返回成功，全部正式服务保持运行。
- 最终 smoke（2026-12-23，重启后重跑 `logs/verification/runtime-v012-smoke.mjs`）：
  - `GET /actuator/info` → 200，`app.version = 0.12.0`。
  - `GET /actuator/health` → 200，`UP`。
  - `admin / Admin@123456` 登录成功，`GET /api/products?page=1&pageSize=4` → 200，返回 4 条；响应头 `Content-Encoding: gzip`，wire 993 字节，解码后 2,680 字节，减少 62.9%。
  - 前端 `http://127.0.0.1:5173/` → 200，标题「产品仓库」。
- 最终结果保存在 `logs/verification/runtime-v012-smoke.json`；默认服务仍运行，未删除开发数据。最终默认服务未用于写验收商品。

## 6. 本轮实际改动与边界

### 6.1 功能与性能

- 来源链接：`OfficialMallCatalog.storefrontHome(HotSearchPlatform)` 集中返回商城主页；两个搜索客户端映射 `sourceUrl` 时调用。`HotSearchPanel` 链接文案「打开商城首页」。页面只打开首页，不声称落到某件商品。
- Goods 目录身份：`ProductKeywordSearchService` 向下载服务提供后端内部旧详情形态身份，保持每商品独立目录及 v0.11 已保存目录稳定性；公开返回模型仍保持首页 `sourceUrl`。这是有意的数据兼容设计，不代表来源链接被还原为详情 URL。
- `SearchApiHttp`：抽离搜索客户端相同 HTTP / 响应大小 / 安全错误处理；平台签名、请求参数、分页、字段映射与业务判断仍独立。
- 压缩：`server.compression.enabled` 默认 `true`；实测只针对启用压缩的客户端。2,680→993 是本机本数据集的传输字节结果，不是延迟或吞吐基准。
- 数据库：`Product.skus` `@BatchSize(size=50)` 减少分页主表后的逐行 SKU 查询；`DirectoryService` 使用 `UserNameView` / `OrgNameView` 投影减少为显示名加载整账号实体的成本。无 schema 变更。
- 网络刷新：`refreshThrottleMs=5000` 合并被动刷新；显式同步与主动操作保留原语义；设置 0 可关闭。未把它推广到所有服务或改成持久缓存。
- 前端：收件箱角标 single-flight，`/inbox` / `/network` 子页自行轮询时布局不再重复拉取，隐藏标签页停止定时刷新；批量创建提交期间不逐件请求列表，批次结束统一刷新一次，单件与编辑保存仍刷新。

### 6.2 明确未做

- 没有接入 Redis/队列、没有把微信商品同步移出请求事务、没有改异步 outbox、没有拆微服务、没有改数据库 schema。
- 没有引入 Element Plus 按需插件、没有仅靠 manualChunks 消除主入口体积、没有改 UI 框架或状态管理方案。
- 没有新增搜索过滤参数、没有绕过官方平台权限、没有抓取快手 / 拼多多登录页或私有接口。
- 没有声称真实平台响应格式、权限、库存 / SKU、审核或性能容量已验收。公开页 Goods 解析仍只适用于公开可读页面，微信对接仍是原有边界。

上述优化的优先级、预期收益、成本、回归风险、建议验证方式在 [PERFORMANCE_AUDIT.md](PERFORMANCE_AUDIT.md)。

## 7. 证据清单

- 构建 / 自动化：`logs/verification/backend-v012-package.log`、`logs/verification/frontend-v012-build.log`（初始构建）、`logs/verification/frontend-v012-final-build.log`（文档补充后最终重编）、`logs/verification/hot-search-focused.log`（本轮更新）。
- 浏览器：`logs/verification/e2e-v012/ui-e2e.mjs`、`ui-e2e-result.json`、`logs/verification/ui-v012-search.log`。
- 截图（`docs/screenshots/`）：`v0.12-ks-search.png`、`v0.12-ks-paginated.png`、`v0.12-ks-batch-form.png`、`v0.12-ks-batch-next.png`、`v0.12-pdd-search.png`、`v0.12-pdd-selected.png`、`v0.12-pdd-batch-form.png`、`v0.12-pdd-batch-next.png`、`v0.12-edit-guard.png`。旧 `v0.11-*` 保留。
- 运行：`logs/verification/runtime-v012-smoke.json`、`logs/verification/launcher-v012-final.log`、`logs/one-click/`。
- 历史：[VERIFICATION_v0.11.0.md](VERIFICATION_v0.11.0.md)（v0.11 搜索与批量带入）、[VERIFICATION_v0.10.1.md](VERIFICATION_v0.10.1.md)、[VERIFICATION_v0.9.0.md](VERIFICATION_v0.9.0.md)、[VERIFICATION_v0.8.0.md](VERIFICATION_v0.8.0.md)。

> 说明：隔离进程崩溃时产生的 `backend/hs_err_pid*.log`、`replay_pid*.log` 已删除；临时测试库已删除，浏览器 Edge 子进程由脚本退出。原始验证日志保留供复核。
