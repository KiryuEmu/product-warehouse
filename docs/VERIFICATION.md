# v0.21.0 验证记录 — 单管理员/去快捷登录、用户增改删、使用说明与 mdview 同目录交付

> 当前生效版本：**v0.21.0**（2026-12-27）。上一版验证报告归档为 [VERIFICATION_v0.20.0.md](VERIFICATION_v0.20.0.md)。本报告只记录实际执行的检查；未验证边界见 §5。

## 1. 结论摘要

| 项目 | 最终结果 |
| --- | --- |
| 本轮目标 | 删除登录页快捷登录；所有用户只保留管理员 `admin`、密码 `123456`；编写 Markdown 使用说明（登录、店铺/商品/用户增改删、微信小店 API 等）；把 mdview 安装包放到主安装程序同目录。 |
| 登录页 | 单机登录页已移除演示账号卡片、`demoAccounts`/`quickLogin`/`DEMO_PASSWORD` 硬编码与账号/密码预填；用户名为空、密码为空；`admin / 123456` 手动登录成功。PW-LAN 网络模式的「账号目录点击只填登录名」保留（仅网络开启/初始化时显示，不自动登录、不填密码）。 |
| 账号基线 | 新库默认只种 `admin`（BCrypt，密码 `123456`）＋角色/权限/「总部」组织，无演示商品/店铺。当前默认库升级时一次性归并 5 个旧演示账号：仅剩 admin；原 5 个商品、4 家店铺保留并归 admin；下发关系清零；旧密码 `Admin@123456` 登录返回 401、`123456` 返回 200。 |
| 一次性与防误删 | 归并只针对旧库中**恰好为** supervisor/leader/leader2/member/member2 的五个非管理员演示账号；之后管理员新建的账号不会被重启误删。实测新建临时主管→多次重启→仍存在且可登录→删除后仅剩 admin。 |
| 用户增改删 | 新增 `PUT /api/users/{id}`（改显示姓名 + 可选密码重置；`user:manage`）与 `DELETE /api/users/{id}`（有下级/商品/店铺/发布任务时 409 保护，不静默转移资产）。前端人员管理新增「编辑成员」弹窗（姓名/新密码/确认密码）和「删除」二次确认；管理员/自己不能修改或删除，用户名/角色/直属上级不可改。 |
| 使用说明 | 新增 [docs/USER_GUIDE.md](USER_GUIDE.md)（23,143 B，约 280 行），含登录、店铺/商品/用户添加修改删除、发布/同步、微信小店 API（AppID/AppSecret 获取→检测→保存→API 已接入）、故障排查、mdview 说明。已复制到项目根 `使用说明.md` 与 `dist/installer/产品仓库管理系统使用说明.md`，三份 SHA-256 内容一致。 |
| mdview 安装包 | `dist/installer/mdview-setup-2.0.45.exe`（官方 mdview.cn 社区版，PE ProductVersion=2.0.45，2,031,400 B，SHA-256 `bc785a295c01640c4286a9c11cc11a54629e7d982bbac880459493b1d1533433`，无 Authenticode 签名）。**官网下载页公示的校验值与实际下载字节不一致（页头仍写旧 v2.0.36 校验值）；已在 `mdview-installer-source.json` 如实记录，不宣称匹配。**  Defender 自定义扫描未发现威胁；本轮未运行/安装它，本机原 mdview 1.0.195 保持未升级。 |
| 后端测试 | 最终 v0.21.0 `mvn -B test`：**92 tests / 26 类，0 failures / 0 errors / 0 skipped，BUILD SUCCESS**（Test summary time 01:02 min）。新增 `UserManagementIntegrationTest` 2 例。 |
| 前端构建 | 最终 `pnpm.cmd run build` exit 0：**1759 modules，8.65 s**；`LoginView-M_U2fOF8.js` 8.56 kB、`UsersView-DiB4N1op.js` 17.79 kB、`ProductsView-CWOTyVpd.js` 193.67 kB、入口 `index-tzCHprP8.js` 1,132.02 kB（gzip 376.25 kB）；仅有既有 >500 kB chunk 提示。 |
| 最终 jar | `backend/target/product-warehouse-backend-0.21.0.jar` **69,293,837 B**，2026-12-27 11:41:33，SHA-256 `4f49195092fb39638ca24a304f2d48632e6734cc03e093faf2a1ac4487bc6727`。 |
| 浏览器 E2E | `logs/verification/e2e-v021/ui-v021-admin-users.mjs`：**9 / 9 checks，browserErrors=0**：登录页无快捷登录/无预填→admin/123456 登录→人员管理唯一 admin→UI 新增主管→UI 改姓名+重置密码（旧密码 401、新密码 200）→UI 删除并确认恢复仅 admin。 |
| 最终默认运行 | 19:55:07 启动、19:55:22 就绪（14 秒），后端 PID **2416**、前端 PID **1908**；health UP、`app.version=0.21.0`、frontend 200；`runtime-v021-smoke.json` **8 / 8**（旧密码 401，新密码登录成功，users 仅 admin，5 商品/4 店铺仍归管理员，dashboard 可读）。默认库 users=1、products=5、shops=4、product_distributions=0、shop_distributions=0。 |
| 安装包 | v0.21.0 重建成功：`dist/installer/ProductWarehouse-Setup-0.21.0.exe` **118,794,680 B**，SHA-256 `8277f8df13b73f854230d8c338c314af4a56a353d7956c138c25ff279db2d3c7`；manifest version 0.21.0 / bytes 118794680 / stagedPayloadBytes 226,412,884 / builtAtUtc 2026-12-27T03:54:45.8861419Z；EXE ProductVersion 0.21.0。**未重复安装/覆盖/卸载实机验收**。 |

> **完整交付压缩包（2026-12-27 追加）**：`dist/ProductWarehouse-v0.21.0-Bundle.zip`，120,838,851 B，SHA-256 `5497a699e3a8695de77638475a38373a020221f36c312c6557585debcc8ce37d`（`.zip.sha256` 匹配）。压缩包含顶层目录 `ProductWarehouse-v0.21.0-Bundle\`，共 7 文件：`ProductWarehouse-Setup-0.21.0.exe`、`产品仓库管理系统使用说明.md`、`mdview-setup-2.0.45.exe`、`mdview-installer-source.json`、`ProductWarehouse-Setup-manifest.json`、`SHA256SUMS.txt`、`打包说明.txt`。已用 Expand-Archive 解压到临时目录、逐文件 SHA-256 与原交付文件比对全部一致（5 对照文件 MATCH），临时解压目录清理；仅压缩/校验，未执行包内安装包。

## 2. 目标与实现语义

- 用户要求：“登录界面的快捷登录删除，所有用户只保留管理员账户：admin 密码123456。为该系统创作一个md格式的使用说明，包含登录；添加、修改、删除店铺、商品、用户；获取微信小店api等功能，并将mdview安装包放在和安装程序的同一目录中”。
- **单机默认唯一账号**：`admin / 123456`。用户管理仍然可用（管理员可逐级添加下级，并修改/删除符合条件者）；不是禁止以后新建账号。
- **用户管理能力补齐**：原版本只有新增与启用/停用，本轮补充修改姓名/可选重置密码、删除账号，让使用说明中“修改、删除用户”有真实功能对应；未改变逐级开户规则（ADMIN→SUPERVISOR→TEAM_LEAD→MEMBER）与角色数据范围。
- **微信小店 API**：系统不签发 AppID/AppSecret；按官方“商家自研”路径由用户在微信小店后台获取后，填入店铺微信小店凭据并检测/保存。说明中明确官方来源、字段格式、检测/保存区别、force_refresh 限频与敏感信息边界。

## 3. 实现清单

### 3.1 默认单管理员、一次性旧演示账号归并

- `backend/.../config/AppProperties.java` 新增 `seedDemoTeam=false`；`application.yml` 新增 `app.seed-demo-team: ${APP_SEED_DEMO_TEAM:false}`；`application-test.yml` 设置 `seed-demo-team: true`（仅测试 profile 保留旧六账号夹具，原 90 个测试继续可用）。
- `identity/seed/DemoDataInitializer.java`：
  - 新增 `ADMIN_PASSWORD = "123456"`；新空库 branch `seedSingleAdmin()`：仅 org「总部」、15 权限、4 角色、1 个 `admin`（BCrypt 123456）；不创建演示店铺/商品/下发。
  - 保留 `seedLegacyTeamDemo()`（`DEMO_PASSWORD = "Admin@123456"`）给 `seed-demo-team=true` 的 legacy/test 场景。
  - 既有库 branch `consolidateLegacyDemoAccounts()`：仅当非管理员用户名集合**恰好**是 `{supervisor, leader, leader2, member, member2}` 时执行：用 JdbcTemplate 把 `product/shop/publish_task` 的 owner_id 与 org_id 转到 admin 的 id/org；将其直接下级 `parent_id` 暂挂 admin；删除涉及这些账号的 `product_distribution/shop_distribution`；删除 5 个旧账号（`network_account.local_user_id` 由 DB 外键级联）；把 admin 状态置 ACTIVE 并把密码 hash 重置为 `passwordEncoder.encode("123456")`。非该精确集合（例如已有管理员新建用户）时只记日志、不清理、不重置密码，避免重启误删。
- **默认库升级实跑**：升级前 users=6、products=5、shops=4、tasks=0、listings=1、jobs=3、product_distributions=2、shop_distributions=1；首次启动 v0.21.0 日志 `Consolidated 5 legacy demo accounts into admin...`；升级后 users=1（admin/系统管理员/ACTIVE），products=5、shops=4、tasks=0、listings=1、jobs=3 保留，product_distributions=0、shop_distributions=0，商品/店铺 owner 全为 admin(id=1)，org 全为 1。  
  **回滚备份**：`logs/backup/management_system-before-v0.21.0.dump`（pg_dump -Fc，68,543 B，SHA-256 `c043f39aab06f85ecebbaf535e8e86e7d3603042869d545a83b567d899e6cf43`；容器内 dump 与主机文件 SHA 一致，pg_restore -l 清单有效）。备份含旧库数据，留在本机日志目录，不写进文档响应。
- 空库种子验证：临时建库 `pw_v021_seedcheck_114420` → 启动 v0.21.0 jar（环境变量 SPRING_DATASOURCE_* 指向临时库，端口 18083，等待 ApplicationRunner 完成）→ login admin/123456 code0、`GET /api/users` 仅 admin、roles ADMIN；DB users=1、roles=4、orgs=1、products=0、shops=0、distributions=0；`v021-fresh-seedcheck.json`；随后停临时 java、dropdb 临时库。  
  说明：前两次预检脚本分别因参数/环境变量与在种子提交前立即登录而失败（无代码问题），最终正确等待后通过；临时库均已清理。
- 重启不误删：管理员新建临时主管（username `persist114443`, id13）后多次重启最终 v0.21.0；`v021-restart-persistence-check.mjs` 验证 adminLogin 200、users=[admin,persist114443]、该主管仍可 `InitPass@123` 登录、后端日志 `not the legacy six-account demo fixture` 且 `Consolidated ...` 不再出现；随后 DELETE 清理成功，usersAfterCleanup=["admin"]，`v021-restart-persistence.json` 全部 checks=true。一次 PowerShell 管道等待造成验证脚本挂起已终止处理，数据库与最终运行状态正常。

### 3.2 登录页（前端）

- `frontend/src/views/LoginView.vue`：删除 `DemoAccount` 接口、`DEMO_PASSWORD`、`demoAccounts` 数组、`quickLogin` 函数、`demo-block` 本地演示账号卡片的模板；`form.username`/`form.password` 初始值改为空字符串（不再预填 admin/旧密码）；文案改为「请输入账号和密码进入管理后台；初始管理员账号为 admin」。
- PW-LAN 网络模式：原 `.demo-block.network-accounts` 条件由 `v-else` 改为 `v-if="networkMode"`，只在网络初始化时显示原有「网络账号 · 点击填入」列表（只填登录名，不填密码、不自动提交）；默认单机 `networkMode=false` 页面无任何账号卡片。`ArrowRight` 图标仍用于网络账号按钮。未使用的旧 demo CSS 无功能影响（仅样式残留）。
- 浏览器 E2E 断言：登录页 `.demo-block`=0、`.demo-card`=0；文本不含「演示账号/一键登录/统一密码」或 `supervisor/leader2/member2`；用户名输入框值 `""`、密码输入框值 `""`；输入 admin/123456 后路径 `/dashboard` 且含工作概览与 v0.21.0。

### 3.3 用户修改/删除（后端 + 前端）

- 新增 `identity/api/UpdateUserRequest.java`：`displayName` @NotBlank @Size(max=60)；`password` 可选（null/空字符串表示不改；非空匹配 `^(?=.*[A-Za-z])(?=.*\d).{8,64}$`）。
- `identity/api/UserController.java` 新增：`PUT /api/users/{id}`（`user:manage`）→ `UserService.update`；`DELETE /api/users/{id}`（`user:manage`）→ `UserService.delete`。网络模式统一 400「局域网模式的账号…由网络目录管理，请在认证助手/网络管理端处理」。
- `identity/service/UserService.java`：
  - `update`：仅可管理下辖非管理员且非自己→更新 displayName，password 非空时用 BCrypt 重编码；不改 username/roles/parentId/orgId；返回 UserSummaryResponse。
  - `delete`：同样保护；依次检查下级账号（`countByParentId`）、名下商品（`productRepository.countByOwnerId`）、名下店铺、名下发布任务，任一>0 抛 409 带数量/原因，不删除资产；通过后删除 `product_distribution`/`shop_distribution` 中该成员作为 from 或 to 的记录，再删 sys_user（角色关联级联）；不删其历史 token（无状态 JWT，但数据库无此用户后下次请求鉴权失败）。
  - 新增仓储派生方法：SysUserRepository.countByParentId、ProductRepository.countByOwnerId、ShopRepository.countByOwnerId、PublishTaskRepository.countByOwnerId、ProductDistributionRepository.deleteByFromUserIdOrToUserId、ShopDistributionRepository.deleteByFromUserIdOrToUserId。
- 前端：`api/types.ts` 新增 `UpdateUserPayload`；`api/user.ts` 新增 `update(id,payload)`、`remove(id)`（put/delete）；`views/UsersView.vue` 增加 `networkMode`、`editVisible/editing/editingUser/editForm/deletingId`、`canEditRow`（`user:manage` 且单机、非自己、非 ADMIN）、编辑成员弹窗（只读登录用户名/上级、成员姓名、可选新密码/确认、密码 8-64 字母数字校验、取消/保存修改）、删除按钮 + 二次确认（提示不可恢复及依赖阻止）；表格操作列宽 112→204、`.row-actions` 样式；底部说明更新为管理员受保护、删除前先处理依赖。
- 原有 `PATCH /api/users/{id}/status` 启停规则不变（停用级联下级；启用要上级活跃；不能停自己/管理员）。
- 端点计数：62 → **64 = 60 业务 + 4 系统；13 公开 / 51 需鉴权**；前端 `apiList.ts` 增加 PUT/DELETE `/api/users/{id}` 两条并更新登录示例密码为 `123456`、组织树说明；仍 V1–V9 无迁移。

### 3.4 使用说明与 mdview

- 新增 `docs/USER_GUIDE.md`（UTF-8 Markdown，约 280 行），章节：快速开始与登录；店铺管理（添加/修改/删除/下发）；商品仓库（添加/修改/删除/复制本地/发布与同步/其他入口）；人员管理（添加/修改/删除/启停）；微信小店 API（AppID/AppSecret 由来→店铺凭据检测→保存→生效行为）；安装包/说明书/mdview；常见问题与数据备份；关键规则速查。文中引用微信官方文档（商家自研接入指南、stable_token 接口）。
- 同内容复制到 `使用说明.md` 与 `dist/installer/产品仓库管理系统使用说明.md`，三份 SHA-256 一致（以 `Get-FileHash` 检查 `manual copies distinct hashes=1`）。
- mdview 安装包：从 mdview.cn 官方下载 `https://www.mdview.cn/download/mdview-setup-2.0.45.exe`（社区版）。**文件属性**：2,031,400 B，VersionInfo ProductName=mdview、FileVersion/ProductVersion=2.0.45；SHA-256 `bc785a295c01640c4286a9c11cc11a54629e7d982bbac880459493b1d1533433`；Get-AuthenticodeSignature `NotSigned`。两次下载（Invoke-WebRequest 与 curl cache-buster）哈希一致；HTTP Last-Modified `2026-12-25T04:58:14Z`。官网下载页公开值 `d79738b7a657eaafef07cc294964ee67c57a43e3df3561c557403d50c480b0c7` 与此文件**不一致**，且页面校验标题仍写 `v2.0.36`；不伪造“校验通过”。已写 `dist/installer/mdview-installer-source.json`（来源/大小/实际sha/官网声称sha/不匹配说明/未运行声明）与 `mdview-setup-2.0.45.exe.sha256`。Windows Defender `MpCmdRun -Scan -ScanType 3 -File ... -DisableRemediation` 输出 `found no threats.`。**未运行/未安装该安装包**；本机原本安装的 mdview 1.0.195（`D:\Program Files (x86)\mdview`）保持原样。GitHub `mdview2026/mdview` 最新 release 查到为较早的 v2.0.13，故最终交付仍为官网当前 2.0.45 并在说明/来源文件标明校验差异，供用户自行决定是否安装。
- 主安装程序同目录现包含 `ProductWarehouse-Setup-0.21.0.exe`（+sha256）、`mdview-setup-2.0.45.exe`（+sha256）、`产品仓库管理系统使用说明.md`、`mdview-installer-source.json`、`ProductWarehouse-Setup-manifest.json`；未改 build-installer 脚本，mdview/说明书为同目录单独放置文件。

### 3.5 版本

- `backend/pom.xml`、`application.yml info.app.version`、`backend/Dockerfile` jar 名、`frontend/package.json`、`MainLayout.vue`、`LoginView.vue`、`SetupView.vue` 统一 **0.21.0**；`installer/README-INSTALL.txt` 初始凭据/说明更新为 `admin / 123456`、无快捷登录；README/ARCHITECTURE/API_LIST/INSTALLER/HANDOFF/PERFORMANCE 审计顶部与当前说明、验证报告同步。旧 `VERIFICATION_v0.20.0.md` 归档。

## 4. 测试与验收证据

### 4.1 后端

- 新增 `backend/src/test/java/com/productwarehouse/UserManagementIntegrationTest.java`：
  - 测试1：admin 创建临时主管→仅改姓名旧密码仍可登录→带密码 reset 新密码可登录/旧密码 401→弱密码 400→自改/自删 409、其他角色改管理员 403→MEMBER 无 `user:manage` 改/删 403→清理删除。
  - 测试2：主管创建组长后管理员删除主管 409（下级账号）→删除组长后主管可删→有 1 个商品的另一主管被删除 409（名下商品）→ADMIN 删除该商品后账号可删。
- 聚焦日志 `logs/verification/v021-user-focused-test.log`：`UserManagementIntegrationTest` 2 + `HierarchyDistributionIntegrationTest` 3 通过。
- 全量最终 `logs/verification/backend-v021-test.log`：`mvn -B test` **92 tests / 26 类，Failures 0，Errors 0，Skipped 0，BUILD SUCCESS**（Total time 01:02 min）。接着 `mvn -B -DskipTests package` 成功（`backend-v021-package.log`），jar 见 §1。

### 4.2 默认库升级前后（SQL + 日志）

| 项 | 升级前 | 升级后 |
| --- | ---: | ---: |
| sys_user | 6（admin+5 旧演示账号） | **1（admin，ACTIVE）** |
| product | 5 | 5（owner 全部 id=1） |
| shop | 4 | 4（owner 全部 id=1） |
| publish_task | 0 | 0 |
| product_listing | 1 | 1 |
| wechat_sync_job | 3 | 3 |
| product_distribution | 2 | 0 |
| shop_distribution | 1 | 0 |

- 备份文件 `logs/backup/management_system-before-v0.21.0.dump`（68,543 B，SHA-256 c043f39a…e6cf43）已验证；升级后后端日志含 `Consolidated 5 legacy demo accounts into admin: products/shops/tasks reassigned, distributions removed, admin password reset to the documented initial password.`。
- `runtime-v021-smoke.mjs` → `runtime-v021-smoke.json`：**8 / 8**：healthUp、version0210、frontendOk、oldPasswordRejected(401)、adminLogin123456(200/code0/token)、adminIsOnlyUser（data 长度1、username admin、roles ADMIN）、productAndShopOwnedByAdmin（5 商品/4 店铺 owner 仅系统管理员）、dashboardReadable（productCount=5, shopCount=4 与列表一致）。
- 空库种子与重启保留证据：`v021-fresh-seedcheck.json`、`v021-restart-persistence.json`（详见 §3.1）。所有临时库/临时账号已清理，最终默认库 users=1 仅 admin。

### 4.3 浏览器 E2E（v0.21.0，9/9）

- 脚本 `logs/verification/e2e-v021/ui-v021-admin-users.mjs`（Edge headless 独立 profile，端口 9368；默认实例 `http://127.0.0.1:5173`，v0.21.0）→ `ui-v021-admin-users-result.json`、`logs/verification/ui-v021-admin-users.log`：**9 / 9 checks，browserErrors=0，exit 0**。
- 检查内容：① 登录页无 `.demo-block`/`.demo-card`，无演示账号或旧账号名，用户/密码输入值均空；② 输 admin/123456 后到 `/dashboard`，有「工作概览」与 v0.21.0 字样；③ `/users` 唯一 admin 一行，显示「当前账号」，无操作按钮，无旧员工；④ 点击「新增主管」创建临时主管成功（API roles=[SUPERVISOR], parentId=1）；⑤ 该行「编辑」打开编辑成员弹窗，回显姓名、用户名只读；⑥ 姓名改为「E2E已改主管」+新密码 `NewPass@456` 保存，旧密码 API 登录 401、新密码 200、角色/用户名/上级不变；⑦ 点击「删除」出现二次确认，包含不可登录/不可恢复/依赖保护提示；⑧ 确认删除后该行消失，API 仅剩 admin（id12 临时主管已清理）；⑨ 浏览器控制台无错误。最终 `cleanup=[{username,alreadyGone:true}]`（已由 UI 删除），默认库无测试账号。
- 截图：`docs/screenshots/v0.21.0-login-no-quick-login.png`（登录页无演示账号卡/空白输入）、`v0.21.0-users-admin-only.png`（仅 admin，当前账号/无操作按钮）、`v0.21.0-user-edit-dialog.png`（编辑成员弹窗；截图时过渡尚未完全结束，文字/字段已可见）、`v0.21.0-users-after-cleanup.png`。

### 4.4 构建、安装包与 mdview 校验

- 最终前端 `logs/verification/frontend-v021-build.log`：exit0，1759 modules，8.65 s，dist hash 文件见 §1；此前 `frontend-v021-early-build.log` 为开发中检查（9.42s）。仅有既有 chunk warning，无新依赖。
- 后端 jar：69,293,837 B，2026-12-27 11:41:33，SHA-256 `4f49195092fb39638ca24a304f2d48632e6734cc03e093faf2a1ac4487bc6727`（`backend-v021-package.log`）。
- 安装包：`scripts/build-installer.ps1` 在停服务（`一键启动.exe -Stop -NoPause`）、`JAVA_TOOL_OPTIONS=-Xmx256m -XX:ReservedCodeCacheSize=64m` 下单独运行 exit 0；日志 `logs/verification/installer-v021-build.log`。`ProductWarehouse-Setup-0.21.0.exe` 118,794,680 B，SHA-256 `8277f8df13b73f854230d8c338c314af4a56a353d7956c138c25ff279db2d3c7`；manifest bytes/stagedPayloadBytes/builtAtUtc/version 见 §1；`.sha256` 与 manifest 一致，EXE ProductVersion=0.21.0。v0.20.0 及更早安装包仍在同目录作历史。
- mdview 见 §3.4：文件存在、SHA 与 sidecar 一致、版本 2.0.45、NotSigned、官网公示哈希不一致、Defender 扫描无威胁、未运行。**main installer embed 的 docs 未自动复制；mdview/使用说明为同目录旁置交付文件。**
- 文档链接检查（收尾执行）：`logs/verification/doc-links-v021.log`：**29 files / 410 localLinks / broken []**；`apiList.ts` method 条目 **64**、`API_LIST.md` 总表 1–64 行一致；用户说明三份副本 SHA-256 均为 `5855b138cb300389cc9b1ed2879173bf59bcd1e6c094e6f8085e5952b2029a46`。

### 4.5 最终默认运行与回归

- 最终一键启动 19:55:07→19:55:22（14 秒），后端 PID 2416、前端 PID 1908；8080/5173/15432/16379 LISTEN；`/actuator/info` =0.21.0、health UP、frontend 200。`runtime-v021-smoke.json` 最终复跑 allPassed=true（8/8）。启动日志见 `logs/one-click/launcher.log`、`backend.out.log`、`frontend.out.log`。
- 旧 v0.20 的复制本地/列表优化代码仍在（未改）；既有90 例后端测试全部通过（共92）。本轮未重新运行 v0.20 的复制本地浏览器 E2E、真实窗口媒体 E2E；仅做后台全量测试与最终 admin 登录/读取 smoke。前端登录/用户页面 E2E 为本轮新增 9/9。

## 5. 未验证范围与已知边界

1. **单管理员是初始基线，不是禁止新增账号**：`admin` 起唯一初始/清理后账号；管理员可在人员管理按层级创建其他账号并修改/删除它们。管理员账号本身受保护，页面不能修改自己的姓名或重置自己密码；初始弱密码 `123456` 只适合可信本机/内网，未实现管理员自助改密/强密码强制变更。请勿把 5173/8080 暴露到不可信网络。
2. **归并条件**：只自动处理旧库非管理员用户名**恰好**为旧五个演示账号集合；如果旧安装曾被人工改过/新增了其他账号，该库不会自动套用此折叠（避免误删运营数据），仍需在人员管理逐个处理或先备份再人工清理。自动归并会把旧演示账号拥有的商品/店铺/任务归属转给 admin、删除相关下发关系并重置 admin 密码；已有其他自定义角色拥有资产的用户不会被本逻辑删除。  
3. **修改/删除用户范围**：仅单机模式；网络模式 endpoint 返回 400，不处理认证助手/网络目录的远端账号。用户名、角色、直属上级、归属组织不可在编辑弹窗改；密码重置后已签发 JWT 在到期前仍可能有效（无 token 黑名单/即时吊销）。删除仅允许无下级/商品/店铺/发布任务的成员；没有“一键转移”界面。存在自定义依赖（如网络账号外键 CASCADE）时按数据库约束处理；未真实网络模式验证。  
4. **登录页快捷入口**：默认单机彻底移除演示一键登录/预填；PW-LAN 网络开启后的网络账号目录仍只在网络模式显示且点击只填用户名、不登录、不填密码（未删除该网络功能）。若要求网络模式也完全无任何账号列表，需要另行调整（不在本轮验证范围）。
5. **微信小店 API 真实凭据**：指南按微信官方文档书写；本轮未用真实商户凭据实际申请/签发 token，未验证真实 AppID/AppSecret 联网；页面的检测/保存/加密逻辑是既有 v0.10–v0.13 能力，由既有测试/此前记录覆盖。API 后台路径/字段可能随微信升级；以微信官方为准。系统不替用户申请权限，不绕过微信审核/IP 白名单。
6. **mdview 安装包完整性**：下载自 mdview.cn 官网，但官网公示 SHA-256 与当前下发文件不匹配（官网页面疑似旧校验值）；未签名，无法仅凭哈希认定供应链可信。已如实记录并提供 Defender 自定义扫描未发现威胁结果；未运行、未安装 2.0.45（本机旧 1.0.195 未升级）。若要求严格校验，请使用官网 Microsoft Store 签名版或自行从官方仓库核对版本。
7. **安装版未实机验收**：v0.21.0 只做构建/哈希/manifest/EXE ProductVersion 核对；未重跑静默安装、覆盖保留数据、卸载、安装副本内 UI/账号升级/说明与 mdview 打开。`dist/installer` 的使用说明/mdview 为旁置文件，不打包进 NSIS；build-installer 未来若重跑只改主 exe/manifest，不会自动更新旁置 md。  
8. **未重新执行**：v0.20 复制本地/列表优化浏览器 E2E、v0.19 真实微信窗口媒体 E2E、其他历史 UI 回归。未做文档浏览器渲染器（mdview）逐项渲染验证（本说明为纯 Markdown + 表格 + 外链）。未删除旧版本安装包/旧验证归档（有意保留历史）。

## 6. 证据、归档与清理

- 归档：`docs/VERIFICATION_v0.20.0.md`（旧当前报告）；旧 `v0.19.0`/`v0.18.0` 等仍在。
- 本轮证据：`logs/verification/backend-v021-test.log`、`backend-v021-package.log`、`v021-user-focused-test.log`、`frontend-v021-build.log`、`frontend-v021-early-build.log`、`installer-v021-build.log`、`runtime-v021-smoke.mjs/json`、`e2e-v021/ui-v021-admin-users.mjs`、`e2e-v021/ui-v021-admin-users-result.json`、`ui-v021-admin-users.log`、`v021-fresh-seedcheck.json`、`v021-restart-persistence.json`、`v021-restart-persistence-check.mjs`、`v021-seedcheck-backend.out.log`、`logs/backup/management_system-before-v0.21.0.dump`、`docs/USER_GUIDE.md`、`mdview-installer-source.json`、`mdview-setup-2.0.45.exe` 与其 `.sha256`。
- 截图：`docs/screenshots/v0.21.0-login-no-quick-login.png`、`v0.21.0-users-admin-only.png`、`v0.21.0-user-edit-dialog.png`、`v0.21.0-users-after-cleanup.png`。
- 临时对象：scratch DB `pw_v021_seedcheck_*` 已 drop；空库临时后端已停止；Edge 临时 profile 已清；E2E 临时主管已删；默认库仅 admin=1、无测试用户残留。备份保留供回滚。
- 文档链接检查：`node logs/verification/check-doc-links-v0131.mjs` 收尾输出 `{"files":29,"localLinks":410,"broken":[]}`，exit 0，存 `logs/verification/doc-links-v021.log`。
