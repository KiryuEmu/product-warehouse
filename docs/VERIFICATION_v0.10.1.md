# 验证记录（Verification）· v0.10.1

> 日期：2026-12-23。范围：微信小店类目规则 / 账号资料实时读取、按规则驱动商品表单、公开商品页素材下载到 `Goods/`、视频分片上传与账号绑定保护。
> **v0.10.1 视频分片热修复（2026-12-23 19:15–19:17）**：真实微信账号保存带 2,526,705 字节 MP4 的商品时，`initupload` 已成功，但 `uploadpart` 分块 1 返回 `errcode 45002：content size out of limit`（第三方请求 rid 保留在原始后端日志）。根因是旧实现每请求发送 1 个 2MiB 文件分块，加上 multipart 头部与结束边界后超过微信单请求 2MB 限制。修复为每请求 1MiB 文件数据（末尾按实际长度）；回归桩拒绝总请求体超 2MiB，测试样本 2MiB+137 字节由 2 块变为 3 块并逐字节核对，防止回退。最终全量 **50 / 0 / 0 / 0**，BUILD SUCCESS（`logs/verification/backend-v0101-package.log`）；产物 `backend/target/product-warehouse-backend-0.10.1.jar`（69,133,377 字节，19:17:00），前端重建并含 3 处 v0.10.1 标签；19:17:33 一键启动成功（后端 PID 7268 / 前端 PID 5900，13 秒），`/actuator/info` 返回 `app.version=0.10.1`、前端 HTTP 200。**修复只用本地回归桩验证，尚未以真实账号完成后续分块、finish、转码与商品保存验证。**
> **诚实边界：v0.10.0 功能验收全部使用本地 HTTP 契约桩、隔离 PostgreSQL 数据库、本机 Edge headless 与测试用伪造凭据。v0.10.1 的唯一真实接口证据是下述一次真实账号视频上传报错（`initupload` 成功、`uploadpart` 返回 45002）；修复后未再使用真实账号重传，不证明微信审核通过、线上已生效或真实页面一定能提取全部详情媒体。**
> v0.9.0 的历史验证记录已归档为 [VERIFICATION_v0.9.0.md](./VERIFICATION_v0.9.0.md)；更早的 v0.8.0 归档为 [VERIFICATION_v0.8.0.md](./VERIFICATION_v0.8.0.md)。

## 1. 结论摘要

| 项目 | 最终结果 |
| --- | --- |
| 后端构建 / 测试（v0.10.1 最终） | `mvn -B package` **BUILD SUCCESS**；`Tests run: 50, Failures: 0, Errors: 0, Skipped: 0`，14 个测试类；日志 `logs/verification/backend-v0101-package.log`，19:17:00 完成 |
| 后端产物 | `backend/target/product-warehouse-backend-0.10.1.jar`，**69,133,377 字节**，2026-12-23 19:17:00；`pom.xml` / `package.json` / `application.yml info.app.version` / Dockerfile 与三处界面版本标签已同步 0.10.1；Flyway 无新迁移（仍 V1–V7） |
| 前端 | `pnpm run build`（vue-tsc + vite）成功，1749 modules，7.28s，仅既有大 chunk 提示；dist 包含动态表单与 3 处 v0.10.1 界面版本标签 |
| Edge headless UI E2E | v0.10.0 隔离栈 20 / 20 检查通过、浏览器运行时错误 0；v0.10.1 仅改视频分片后端常量及版本标签，未重跑 Edge E2E |
| 最终默认一键启动 | v0.10.1 exe 冷启动 13 秒成功（后端 PID 7268 / 前端 PID 5900）；`/actuator/info` 返回 appVersion 0.10.1，前端 HTTP 200、标题正确；此前 v0.10.0 的登录 / 微信资料 / 商品列表 smoke 通过 |
| 真实微信视频上传 | v0.10.0 实测触发 `uploadpart` 45002，已定位并修复；**v0.10.1 完整真实上传与线上审核待重传确认** |

## 2. 自动化测试（50 tests / 14 类）

命令（`backend/`，Maven 3.9.16，Java 21.0.12.1）：

```powershell
mvn -B clean package
```

最终日志 `logs/verification/backend-v010-final-test.log`：BUILD SUCCESS，Total time 45.469s，Finished at 2026-12-23T18:46:13+08:00，最终 jar 同次打包产出。50 / 0 / 0 / 0。第一次 `clean package` 日志 `logs/verification/backend-v010-package.log`（Total time 57.959s，18:37:31）同样为 50 / 0 / 0 / 0；随后修正版本资源，最终以本次 package 为准。Surefire XML 统计：

| 测试类 | 数量 | 类型 / 与上版关系 |
| --- | ---: | --- |
| UuidV7Test | 1 | 既有 |
| CredentialCipherTest | 2 | 既有 |
| GoodsMediaIntegrationTest | 3 | **新增**：下载 / 独立目录 / 路径保护 / 大小 / 类型 / 重定向 / 跳过与重新下载 |
| HierarchyDistributionIntegrationTest | 3 | 既有 |
| OfficialProductParserTest | 11 | 既有 10 + **新增 1**：微信 window.data 多图 / 封面 / 视频 / 排除图标 |
| NetworkTransferServiceTest | 1 | 既有 |
| OfficialHotProductLinkIntegrationTest | 3 | 既有 |
| ProductMediaIntegrationTest | 3 | 既有 |
| PublishFlowIntegrationTest | 3 | 既有 |
| SecurityIntegrationTest | 5 | 既有 |
| ShopDistributionIntegrationTest | 1 | 既有 |
| WeChatAccountCatalogIntegrationTest | 1 | **新增**：实时店铺 / 类目 / 运费 / 地址 / 售后文本 / 规则 |
| WeChatCredentialIntegrationTest | 5 | 既有 |
| WeChatProductSyncIntegrationTest | 8 | 既有 5 + **新增 3**：视频分片 / 复用 / 清空、账号换绑保护、GIF 首帧转 PNG |

相对 v0.9.0 的 42 tests 净增 8 tests / 2 个测试类。独立 `auth-agent` 本轮未改，沿用 `LanAgentIntegrationTest` 2 tests，**本轮未重跑**，不将历史通过当作本轮新结果。

### 2.1 本轮关键覆盖

- **账号动态资料**：本地 HttpServer 响应类目 `cats_v2` 三级树（名称 / 父 ID / 层级 / 路径 / 叶子）、运费模板列表与逐条详情、地址列表与逐条详情（展示文本）、商品列表与详情中的 `aftersale_desc`（去重）；断言上游调用路径与 `cat_id / release_mode / brand_id` 数值；验证有权限账号才读取、非数字类目被 400 拒绝且不新增上游调用。
- **类目规则**：断言 `single_select / multi_select / integer / integer_unit / decimal4_unit` 等归一化、选项与 `appendAllowed`、hint、必填与**条件必填**的 `or_combinators → and_combinators → text_conditions` 映射、销售属性、额外服务；`required_rule.rule_type=1` 必填、`2` 选填、`3` 条件必填。
- **Goods 下载**：用本地 PNG / JPG / 伪 WEBP / MP4 / 302 / 404 / HTML 伪装 / 伪装视频 / 超大图响应，断言每来源独立文件夹、主图 / 详情图 / 视频按角色命名并保持原字节、文件可经 `/api/goods/files/...` 读取、重复下载清理旧生成文件、不同来源分目录；无效或超限素材仅进 warning；生产模式拒绝私网与非默认端口，测试用 allow-private-hosts 仅访问本地夹具；`resolveLocalFile` 拒绝路径穿越；测试专用 Goods 根覆盖，不向真实根目录写夹具。
- **微信商品同步视频**：2MiB+137 字节 MP4 经 init → **三块（各 1MiB、1MiB、137 字节）** uploadpart → finish → getplayinfo（首次返回“转码中”错误后重试）→ add payload 的 `head_videos[0].video_url` 为官方临时 URL；再次编辑复用稳定 uploadKey，仅重新获取临时地址，不上传第二次；清空宣传视频后 update 发送空 `video_url` 表示删除；内部缓存不暴露给前端。回归桩按真实接口行为拒绝总请求体超 2MiB 的分块（返回 45002），确保 multipart 头部/边界也计入大小。
- **账号换绑保护**：已经有真实 WECHAT listing 的商品不能直接改绑另一账号，本地保存回滚、远端不变；旧数据未指定 `sourceShopId` 的 fan-out 兼容路径仍保留。
- **GIF**：Goods / 本机来源的 GIF 在内存中转首帧 PNG 再上传官方图片接口（不修改 Goods 原件，不保留动画）；对应测试桩只接受 PNG 字节签名。
- **类目 / 支付字段**：同步时 `cats_v2` 支持非固定三级路径，动态 `attributes` / `saleAttributes` 与 `extraServices` 写进官方 `attrs / sku_attrs / extra_service`；SKU 同名属性覆盖商品级销售属性默认值。v0.9 原有生命周期 / 回滚测试全部仍通过。

日志除最终 package 外，保留定向记录：`goods-media-focused.log`、`wechat-catalog-focused.log`、`wechat-product-sync-video-focused.log`（定向阶段的中间日志，不作为最终计数；以 `backend-v010-final-test.log` 为准）。

## 3. 前端构建

```powershell
cd D:\Management Syetem\frontend
pnpm run build
```

最终日志 `logs/verification/frontend-v010-build.log`（修正界面版本标签后重新构建）：先 `vue-tsc --noEmit` 类型检查再 Vite，1749 modules transformed，✓ built in 6.74s；输出 `ProductsView-DBBoj03j.js`（119.84 kB，gzip 36.18 kB）+ CSS `ProductsView-jVT5d8W-.css`（31.46 kB，gzip 5.83 kB），`ApiListView-*` 仍包含新增接口条目，构建产物中包含可见版本 `Product Warehouse v0.10.0`。仅有 element-plus 主包约 1.13 MB 的既有体积警告，无编译 / 类型错误。`powerShell Tee-Object` 会把子进程 stderr 包装成 NativeCommandError 文本；构建工具自身正常完成，退出状态以命令返回 0 为准。

## 4. 隔离栈 Edge headless E2E

### 4.1 环境

- Vite `127.0.0.1:15173` → 隔离后端 `127.0.0.1:18080` → Node 本地契约桩 `127.0.0.1:19444`；全量使用 loopback 与隔离端口，**默认 8080 / 5173 未参与 E2E**。
- 隔离 PostgreSQL 库 `product_warehouse_e2e`（容器本地开发实例上的独立数据库，不是默认库，更不是生产库）；`APP_MEDIA_STORAGE_DIR` 与 `APP_GOODS_STORAGE_DIR` 指向 `logs/verification/e2e-v010/` 下目录；`APP_HOT_ALLOW_PRIVATE_HOSTS=true`（仅测试夹具）、测试用临时 JWT / 微信凭据主密钥、伪造 AppID/AppSecret。未打印密钥，不调用真实微信域名。
- 隔离后端使用版本号更新**前**打包的同一 v0.10 功能源码构建（当时产物名仍为 `0.9.0`）。此后改版本号、文档 / 静态接口清单，并修正后端 `info.app.version` 与三处界面版本标签；最终 `0.10.0` jar 重新全量测试 / 打包并另行完成默认入口实际运行 smoke（见 §4.4）。不把版本号不同的中间构建冒充最终二进制 E2E；行为代码与最终源码相同，最终二进制只多了版本元数据修正且重新通过全部 50 tests。
- 验收脚本保留在 `logs/verification/e2e-v010/ui-e2e.mjs`、`wechat-stub.mjs`；本地夹具文件在 `e2e-v010/Goods/e2e-goods/`；证据 `ui-e2e-result.json`（20 checks 全部 ok、browserErrors=[]）、上游调用 `stub-calls.jsonl`。脚本为验证工件，不随产品功能运行。

### 4.2 最终通过路径（20 检查）

1. **采集结果卡片**：本地公开商品页夹具解析为“秋日重磅连帽卫衣”，显示商品素材已保存目录 `Goods/e2e-goods/`、已下载主图 1 / 详情图 2 / 视频 1，并显示候选本机路径；卡片截图 `docs/screenshots/v0.10-goods-result.png`。
2. **应用到新建商品**：主图、图库、宣传视频和 19 个字段映射到表单；Goods 的 3 张图自动带入微信主图与详情图文本；视频路径带入宣传视频，商品为可发布草稿待用户核对。
3. **实时账号资料与类目树**：UI 自动选择已配置凭据并启用的测试微信店，显示 3 个类目、2 个运费模板、1 个售后地址、2 条账号已有售后内容；通过官方形状夹具加载类目级联并选中末级，截图 `v0.10-wechat-catalog.png`。
4. **规则渲染与校验**：选“卫衣”末级类目后实时得到商品参数 4 / 销售属性 1 / 额外服务 2。材质为必填单选（允许自定义），适用场景为多选，领型为文本选填；克重为整数 + 单位（单位下拉）。商品级销售属性“尺码”必填默认值。
5. **必填拦截**：空材质提交被前端口径拦截，提示“商品参数「材质」为必填项”。
6. **条件必填**：选材质=`涤纶` 后领型“当前条件必填”即时生效；未填领型再次被拦截；填领型后才继续。选销售属性尺码=`M`、额外服务下拉与整数项、运费模板 / 售后地址 / 售后内容，从账号选项取出保存；截图 `v0.10-wechat-rule.png` 与 `v0.10-wechat-shipping-aftersale.png`。
7. **服务端真实约定**：商品创建后 GET 回读动态 `attributes`、`saleAttributes`、`extraServices`、`sourceShopId`、运费 / 售后及 Goods 本机相对图；上游契约桩收到 `cats_v2`（非固定旧三级）、`attrs`、SKU `sku_attrs`、`extra_service`、`express_info`、`after_sale_info`；图片上传 3 张与 MP4 分片 init / uploadpart / finish / getplayinfo 均成功，payload 使用临时播放 URL，不写入商品本地字段。
8. **编辑回显与账号锁定**：点商品编辑，账号下拉锁定为已保存店铺；规则按已存类目重新读取，并回显材质=涤纶、领型、尺码=M、额外服务、模板 ID、地址 ID、售后说明；截图 `v0.10-wechat-edit-locked.png`。
9. **编辑态带入素材**：在编辑弹框打开采集弹框重新解析同一夹具；只拦截/更新当前主图、图库、宣传视频，保留已有标题、SKU 编码 / 价格 / 库存、类目、动态属性；点击保存更新成功，GET 回读 `sourceShopId` / 动态属性仍一致。
10. **更新仅作用所选账号**：最终检查上游 `product/update` 恰为 1 次，带真实远端 `product_id` 且 `attrs` 含 `领型=半高领`，未向其他账号发 update。
11. **浏览器运行时错误**：0。完整开始 2026-12-23T10:32:07.051Z、结束 10:32:23.127Z（约 16 秒；headless Edge CDP，1440×1100 视图）；结束时脚本 `finally` 删除本地 E2E 商品并清理临时浏览器 profile / 自身子进程。隔离服务随后全部停止。

### 4.3 截图目视检查

已查看并通过最终结果截图：`docs/screenshots/v0.10-goods-result.png`、`v0.10-wechat-catalog.png`、`v0.10-wechat-rule.png`、`v0.10-wechat-shipping-aftersale.png`、`v0.10-wechat-edit-locked.png`。账号/规则文案、单位控件、必填标签、Goods 目录与视频预览可见，无空白 / 遮挡；v0.9 的旧表单截图仍保留为历史。

### 4.4 最终默认一键启动入口 smoke

- 在项目根目录执行 `.\一键启动.exe -NoBrowser -NoPause`：**18:46:16 开始，18:46:30 启动成功（13 秒）**，输出后端 `v0.10.0` 就绪 `http://127.0.0.1:8080`、前端 `http://127.0.0.1:5173/` 就绪；记录后端 **PID 22964**、前端 **PID 19308**（`logs/one-click/*.pid`），未停止 DB / Redis。启动日志 `logs/one-click/launcher.log`、`logs/verification/launcher-v010-smoke.log`。
- 再次执行同命令：**0 秒成功复用**相同版本的运行中后端与前端，未重复启动。
- 运行中 HTTP smoke（结果 `logs/verification/runtime-v010-smoke.json`）：`/actuator/health` = `UP`；`/actuator/info` `app.version` = `0.10.0`；Vite `/` HTTP 200 且 `<title>产品仓库</title>`；admin 登录 `code=0` 且返回非空 token；带 token `GET /api/wechat/shops` `code=0`、`GET /api/products?page=1&pageSize=5` `code=0`；构建后的前端 bundle 可以查见 `Product Warehouse v0.10.0`。未在 smoke 中打印或写入 token / 密钥。

## 5. 本轮发现并修复的问题

| 问题 / 发现 | 处理 |
| --- | --- |
| 最终默认一键启动首跑 180 秒后报“后端未能在预期时间内就绪（Timeout）”，但后端实际上已启动并监听 8080 | 定位为版本不一致：仓库版本已改 0.10.0，但 `backend/src/main/resources/application.yml` 的 `info.app.version` 仍写死 0.9.0（前端 `MainLayout / LoginView / SetupView` 三处可见标签也仍是 0.9.0）。启动器 `/actuator/info` 读到 0.9.0 与期望 0.10.0 不符而持续等待；不是网络探针挂死。四处版本统一为 0.10.0，最终重新 `mvn -B package`（50 tests 通过）、前端重新 build、默认 exe 13 秒成功启动且复用 0 秒成功 |
| 带单位属性（integer_unit / decimal4_unit）只看自由文本，rawType 与归一化 type 不同导致数值校验跳过 | 按 rawType 判单位型，拆数值 / 单位分别校验并匹配官方单位；`row.value` 写为单空格“数值 单位”；其余按归一化 type 校验整数 / 最多 4 位小数；增加“整数 + 单位”显示 |
| 编辑已绑定账号的商品时自动重选首个店铺，可能换绑旧真实 listing | 编辑态不自动重选；已绑定账号锁定，后端对存在其他真实微信 listing 的商品拒绝换绑并回滚；旧无 sourceShopId 数据不自动绑定，保留兼容 fan-out |
| Goods 可下载 GIF，但微信图片上传不支持 GIF | 同步时用 ImageIO 取首帧转 PNG；仅改变发往微信的字节，其余图片原样；增加测试桩验证 |
| 微信 head_videos 需要官方视频 URL，不能发本机 Goods 路径 | 新增 init / uploadpart / finish / getplayinfo，稳定 uploadKey 缓存、重试转码；临时播放 URL 只用于当次 payload；清空视频更新发空 video_url；GIF 之外仍只允许 MP4 |
| 旧 v0.9 只发旧 cats 三级；新版目录是 cats_v2 多级树 | 商品只发 `cats_v2` 的有序 ID 路径（根据官方说明设置 cats_v2 时 cats 被忽略）；前端末级类目支持多级并保存完整 ID 数组 |
| 售后内容没有独立“官方模板”列表 | 不编造接口：从最近 2 页 × 每页 30 个账号商品安全读取 `aftersale_desc`，去重展示，用户可编辑；并显示 warning 当读取不完整。售后地址用账号地址簿并标明是售后 / 退货地址选择 |
| 普通公开分享页不一定暴露全部详情图 / 视频 | 仅解析公开 HTML / window.data 中实际出现的可信媒体，不绕过登录、不调用卖家私有页面；真实公开样例只返回一张 poster，因此可能只有主图，下载清单 / warning 明示限制。不声称已验证任意链接都能取到全套原图或视频 |
| 某商品选定了账号私有模板 / 地址后又向其他店 fan-out 会造成无效 ID | v0.10 选择账号后写 `sourceShopId`，保存只同步该店；已有真实 listing 不允许直接换绑（新商品 / 原店铺管理）；旧数据无 sourceShopId 保留兼容 fan-out，文档说明 |
| 下载素材可能 SSRF 或伪装类型 / 超大 | 仅 http(s)、拒绝 userinfo / 内网 / 本机 / 非标准端口（测试逃逸仅夹具）、手动重定向逐跳验证、拒绝 HTML/JSON、16B 魔数核对类型、限制大小，自主命名写入 .part 后原子替换；非法地址与失败只记 warning；既有来源短哈希分目录只清本目录生成文件 |
| 编辑态曾不能应用采集结果 | 编辑弹框开放“导入素材到当前商品”，仅拦截当前素材相关字段，保持其余表单与 SKU 不变；覆盖标题 / 规格未被采集结果覆盖的 E2E |
| E2E 初期误以为初始就应显示“条件必填”，或未填通用必填项就期待规则提示 | 修正验收脚本：条件未命中时不显示；先补齐通用字段再检验规则拦截；属测试脚本预期错误，不是放水让校验通过 |

## 6. 未验证与已知限制

| 范围 | 状态 |
| --- | --- |
| 真实微信商家账号 | **无真实凭据，未验证**。类目 / 规则 / 模板 / 地址 / 商品列表与视频上传的成功与错误路径全部为自写契约桩；官方线上权限、限流、响应细节 / 版本变更仍可能不同，生产先在小店测试店铺核实 |
| 真实商品详情页素材提取 | 已用一个小型公开页 / window.data 夹具及微信公开样例核对。真实公网样例当前公开数据只给一张海报图，详情图 / 视频可能在登录态或客户端渲染中，**本功能只能下载公开响应实际暴露的白名单媒体**；不绕登录、不抓卖家后台、不执行页面 JS。页面可能只有 1 张图，而微信商品要求 3–9 张主图时需用户补足 |
| 售后模板 / 内容 | 官方未发现独立“售后内容模板”只读接口；账号已有商品 `aftersale_desc` 汇总仅最近 2 页 × 30 个商品（最多约 60 条已读），更老 / 空文本不会出现。物流模板 / 地址最多各 100 条（超过给 warning）；这些为实时读取，不建立跨商品模板库，保存的是商品所选值 |
| 类目规则保真 | 归一化覆盖单选 / 多选 / 文本 / 整数 / 小数 / 单位与基础条件必填；`new_attr_list` 灰度属性 ID 模式、复杂标题规则、资质 / 品牌授权、部分高阶条件 / 联动未完整实现；仅展示 warning，不证明真实微信会接受全部提交值；`append_allowed` 与后端最终校验仍以微信返回为准 |
| 视频 | 本地契约桩验证 MP4 分片与临时 URL 约定；未验证线上大文件 / 180 秒限制 / 真实转码延迟 / 并发与失败重传。每店仅缓存稳定 uploadKey（不存临时 URL），20 次 × 1.5s 轮询仍未转码会明确失败要求稍后重试。仅 MP4，非本机 / Goods 视频不自动下载为微信视频；微信返回临时 URL 不长期有效，本系统不把它用于消费者播放 |
| GIF | 只上传首帧静态 PNG，不保留动画；Goods 原件不动；如需动图效果需另用视频或其他工具处理 |
| 多店一致性 | 选择 sourceShopId 后只同步该店；旧数据无 sourceShopId 仍向所有已配置 ACTIVE 微信店 fan-out；跨店部分成功无补偿。已真实 listing 的换绑在后端强制拒绝；未真实同步的草稿切换账号会重新选类目 / 模板，旧店是否残留远端草稿取决于是否曾真实 add |
| 数据库 / 容器 | 仍 V1–V7；v0.10 将新字段放入 wechatInfo JSON，不需要 V8。仅 PostgreSQL 16 实测，MySQL 未实机；Docker 镜像未重建（8088 仍旧 v0.4.0），容器 Goods 持久化卷未验证，需显式把 APP_GOODS_STORAGE_DIR 指向挂载目录 |
| 其他平台 / 回归 | 抖音、快手仍为 MOCK；PW-LAN、auth-agent 本轮未改未做新真机验收；仅跑后端全量 50 tests、最终前端构建、v0.10 隔离 Edge E2E 与最终默认一键启动入口 smoke（13s 成功、复用 0s） |

## 7. 证据与产物

| 类型 | 路径 / 说明 |
| --- | --- |
| 最终后端 package / 测试日志 | `logs/verification/backend-v010-final-test.log`（50 tests / 14 类，BUILD SUCCESS 45.469s，2026-12-23T18:46:13+08:00）；较早同计数 `backend-v010-package.log`（57.959s） |
| 最终后端 jar | `backend/target/product-warehouse-backend-0.10.0.jar`（69,133,380 字节，2026-12-23 18:46:13） |
| 最终前端构建 | `logs/verification/frontend-v010-build.log`；`frontend/dist/`（6.74s，含 API 清单 54 项与 v0.10.0 界面版本标签） |
| 最终默认一键启动 | `logs/verification/launcher-v010-smoke.log`、`logs/one-click/launcher.log`；后端 PID 22964、前端 PID 19308；`runtime-v010-smoke.json`（health UP、appVersion 0.10.0、登录 / 微信资料 / 商品接口 code 0） |
| 本轮新增 / 扩展测试 | `backend/src/test/java/com/productwarehouse/{GoodsMediaIntegrationTest,WeChatAccountCatalogIntegrationTest,WeChatProductSyncIntegrationTest}.java`、`backend/src/test/java/com/productwarehouse/media/service/OfficialProductParserTest.java` |
| 定向日志 | `goods-media-focused.log`、`wechat-catalog-focused.log`、`wechat-product-sync-video-focused.log`（中间验证，最终以 clean package 为准） |
| UI E2E 证据 | `logs/verification/e2e-v010/ui-e2e-result.json`（20/20 checks、browserErrors=[]）；契约桩调用 `stub-calls.jsonl`；脚本 `ui-e2e.mjs`、`wechat-stub.mjs`；隔离 Goods 夹具 `e2e-v010/Goods/e2e-goods/` |
| 最终截图 | `docs/screenshots/v0.10-goods-result.png`、`v0.10-wechat-catalog.png`、`v0.10-wechat-rule.png`、`v0.10-wechat-shipping-aftersale.png`、`v0.10-wechat-edit-locked.png` |
| 文档 | [README.md](../README.md)、[API_LIST.md](./API_LIST.md)（54 端点与 §12.8 / §12.9）、[ARCHITECTURE.md](./ARCHITECTURE.md) §17、[HOT_RANKING.md](./HOT_RANKING.md) |
| 清理 / 当前运行 | 隔离 18080 / 15173 / 19444 服务与临时 profile 已停止；测试仅操作隔离库与 `e2e-v010` 下媒体 / Goods，不污染真实根 Goods、默认库或真实微信。最终默认入口 v0.10.0 服务保留运行供查看：后端 PID 22964（8080）、前端 PID 19308（5173），可用 `.\一键启动.exe -Stop -NoPause` 停止 |

> 后续若变更类目规则、模板接口、Goods 下载或视频上传，必须重新执行全量测试、前端构建、隔离契约桩浏览器验收，并同步更新本记录与 §17，不得只改版本号或把桩验证说成真实微信验收。
