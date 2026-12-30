# 产品仓库管理系统 — 对话交接摘要（截至 2026-12-27，v0.21.0；2026-12-30 迁入当前工作区）

> 给新对话：先读本文件；再读 [VERIFICATION.md](VERIFICATION.md)（v0.21.0 当前）→ [USER_GUIDE.md](USER_GUIDE.md)（用户使用说明）→ [WECHAT_KUAISHOU_WINDOW_PLUGIN.md](WECHAT_KUAISHOU_WINDOW_PLUGIN.md)（插件说明，仍为 v0.19.0 实测）→ [README.md](../README.md) 顶部 → [ARCHITECTURE.md](ARCHITECTURE.md) 顶部 + §29 → [API_LIST.md](API_LIST.md) 顶部 + §18。历史归档只在追溯时看：`VERIFICATION_v0.20.0.md`、`_v0.19.0.md`、`_v0.18.0.md` 等；不要通读旧归档。
>
> **2026-12-30 目录迁移**：项目工作副本已整体迁至 `C:\Users\gwy20\Documents\deepseek-harness\default-workspace\Management Syetem`。Git 仓库、本地数据、构建产物、Docker 命名卷与前端 278 个依赖联接点已随迁并核验。迁移后 `management-system` 的 `ms-*` 容器已从新目录重建，当前默认入口为 <http://127.0.0.1:8088/>；下文原有一键启动/5173 记录是源码开发版说明，Docker 开发栈的实际情况见本记录。本文活动路径已更新，`VERIFICATION_v*.md` 等历史归档保留旧路径原文。

## 0. 新对话启动提示词（可直接复制粘贴）

```text
你是“产品仓库管理系统”的接手开发，继续上一轮开发。

项目真实目录：C:\Users\gwy20\Documents\deepseek-harness\default-workspace\Management Syetem（注意拼写 Syetem）。
它在当前默认工作目录 C:\Users\gwy20\Documents\deepseek-harness\default-workspace 下；同级的 product-warehouse 只是旧骨架，不要改。

请先按顺序读：
1. C:\Users\gwy20\Documents\deepseek-harness\default-workspace\Management Syetem\docs\HANDOFF.md（本交接摘要）
2. C:\Users\gwy20\Documents\deepseek-harness\default-workspace\Management Syetem\docs\VERIFICATION.md（当前 v0.21.0 验证）
3. C:\Users\gwy20\Documents\deepseek-harness\default-workspace\Management Syetem\docs\USER_GUIDE.md（使用说明）
4. C:\Users\gwy20\Documents\deepseek-harness\default-workspace\Management Syetem\docs\WECHAT_KUAISHOU_WINDOW_PLUGIN.md（插件说明）
需要时再看 README.md、ARCHITECTURE.md §29、API_LIST.md §18。
不要读旧的 VERIFICATION_v*.md 归档，除非需要追溯。

当前版本 v0.21.0：单机默认只保留管理员账号 admin / 密码 123456；登录页已移除演示账号快捷登录与预填；
人员管理新增修改（姓名/可选重置密码）与删除（有下级/商品/店铺/发布任务依赖时保护）。
旧默认库 5 个演示账号已一次性归并到 admin（5 商品、4 店铺保留）；新库只种 admin。
后端 92 tests/26 类、E2E 9/9、smoke 8/8、安装包与使用说明/mdview 在同目录。
服务通常 http://127.0.0.1:5173/（后端 8080）；若不通，执行 C:\Users\gwy20\Documents\deepseek-harness\default-workspace\Management Syetem\一键启动.exe -NoBrowser -NoPause。
构建/测试前先看 HANDOFF.md 的内存注意事项。先确认服务与文档状态，然后等我的下一步需求；不要重做已完成内容。
```

## 1. 项目位置与事实来源

| 项 | 值 |
| --- | --- |
| 真实项目根 | `C:\Users\gwy20\Documents\deepseek-harness\default-workspace\Management Syetem`（拼写确为 **Syetem**，路径含空格，命令中要引号） |
| 工作区默认 cwd | `C:\Users\gwy20\Documents\deepseek-harness\default-workspace`（真实项目已整体迁入其 `Management Syetem` 子目录；不要改同级的 `product-warehouse` 骨架） |
| 当前版本 | **v0.21.0**（2026-12-27） |
| 当前服务 | 迁移后本地 Docker Compose `full` 栈：前端 <http://127.0.0.1:8088/>；后端/PostgreSQL/Redis 只映射容器网络或本机 15432/16379。源码一键启动方式使用前端 5173 / 后端 8080；会话切换后进程或容器可能变化，先核对入口与 `/actuator/info` 的 `app.version=0.21.0` |
| 启动/停止 | `cd 'C:\Users\gwy20\Documents\deepseek-harness\default-workspace\Management Syetem'; .\一键启动.exe -NoBrowser -NoPause`（无窗口会阻塞到就绪，约 13–16 秒）；停止 `.\一键启动.exe -Stop -NoPause`（只停后端/前端，DB/Redis 保留） |
| 健康/版本 | `GET http://127.0.0.1:8080/actuator/health`、`GET /actuator/info` → `app.version` |
| 登录 | **当前默认库唯一账号 `admin` / 密码 `123456`**（角色 ADMIN、显示名系统管理员、受保护）。旧默认密码 `Admin@123456` 已失效。角色定义仍为 ADMIN/SUPERVISOR/TEAM_LEAD/MEMBER，供 admin 新建下级使用；没有注册入口 |
| 数据库 | PostgreSQL 16 `127.0.0.1:15432/management_system`（`pw_admin`，密码在 `.env`，勿写出来）；Redis 16379（`.env` 端口/密码）。Docker WSL；容器 `ms-postgres`、`ms-redis` |
| 迁移 | Flyway PostgreSQL/MySQL V1–V9；v0.21.0 无新迁移（旧账号归并由 DemoDataInitializer 启动逻辑完成） |
| 接口数 | **64**（60 业务 + 4 系统；13 公开 / 51 需鉴权）；`frontend/src/data/apiList.ts` 64 条；`API_LIST.md` 总表 1–64 |
| 当前默认库（升级后） | `sys_user=1` 仅 admin、product=5、shop=4、publish_task=0、product_listing=1、wechat_sync_job=3、product_distribution=0、shop_distribution=0；5 商品/4 店铺 owner 全为 admin(id=1)。此前 6 个演示账号升级时已归并；不要重复清理或误删现有商品/店铺。备份在 `logs/backup/management_system-before-v0.21.0.dump`（68,543 B，SHA c043f39a…e6cf43） |
| 测试库 | `management_system_test`：`application-test.yml` 设 `seed-demo-team: true` 保留旧的六账号夹具，供 92 个测试/26 类使用；测试库仍有大量历史 test 数据与 jobs。只有测试 profile 才用 legacy 六账号；默认 profile `seed-demo-team=false` |

## 2. 产品整体与近期版本

- 产品是给电商运营团队用的**产品仓库系统**：统一沉淀商品资料（标题/上架名称、SKU、图片/视频等），分层账号（管理员→主管→组长→组员，无自助注册）、RBAC + 汇报链数据范围、商品/店铺下发、发布/下架异步任务、官方商城采集、微信小店官方商品同步、AI 素材、可选 PW-LAN 局域网协作。默认单机、种子默认仅 admin。
- 后端 `com.productwarehouse` 模块化单体 Spring Boot 3.5 / Java 21 / Maven；前端 Vue 3.5 + Vite + TypeScript + Element Plus + Pinia；`auth-agent` 独立认证助手；`tools/` 桌面插件脚本；`Goods/` 采集媒体目录。
- 用户偏好：实际完成并测试，不只给方案；中文回复；**下载媒体要原始 CDN 原文件，不要转码/修改版**；审批 never ask；U 盘物理密钥+程序自加密、GitHub 集成继续预留。
- 近期版本（越上越新）：
  - **v0.21.0（当前）**：登录页去快捷登录/预填；默认唯一 admin/123456；旧 5 演示账号一次性归并 admin（保留商品/店铺）；用户可修改姓名/重置密码/删除（含依赖保护）；新增完整 Markdown 使用说明；同目录交付 mdview 2.0.45。92 tests/26 类、E2E9/9、smoke8/8；见当前 `VERIFICATION.md`。
  - **v0.20.0**：下发商品「复制本地」可编辑；商品列表摘要投影 + SKU 聚合（实体加载 1068→18，中位 70.0→40.5ms）；接口62；归档 `VERIFICATION_v0.20.0.md`。
  - **v0.19.0**：窗口媒体抓取（主图9/详情11/视频1，Goods 21文件，21/21 SHA一致）；插件文档仍为 v0.19.0 当前实测；归档 `VERIFICATION_v0.19.0.md`。
  - v0.18.0：窗口 UIA 文本；v0.17.1：快手纯文字分享；v0.17.0：微信分享导入；≤v0.16各归档。

## 3. v0.21.0 当前功能与实现——最重要

### 3.1 登录页与单管理员（已验证）

- `frontend/src/views/LoginView.vue`：删除 `DemoAccount`、`DEMO_PASSWORD`、`demoAccounts`、`quickLogin`、本地 `.demo-block` 一键登录卡片；表单 username/password 初始均为空（不预填）；文案提示初始管理员 admin。PW-LAN 原 `.demo-block.network-accounts` 改为 `v-if="networkMode"`，只在网络开启/初始化时显示原「网络账号 · 点击填入」列表（只填登录名、不填密码、不自动登录；本轮未删该网络功能）。旧 demo CSS 可能残留但无元素/无功能影响。
- 默认唯一账号 `admin / 123456`；显示名「系统管理员」，角色 ADMIN，受保护。管理员不能从人员管理页面修改/删除自己；没有管理员自助改密界面。弱密码仅适合可信本机/内网，不外露端口。
- 新库种子：`DemoDataInitializer.seedSingleAdmin()` 只创建总部、15权限、4角色、admin；**无演示商品/店铺**。空库实测 users1/roles4/orgs1/products0/shops0（`v021-fresh-seedcheck.json`，临时库已删）。
- 旧默认库归并：`AppProperties.seedDemoTeam=false` 默认；`application-test.yml` true（只测试 legacy 六账号 fixture）。`DemoDataInitializer.consolidateLegacyDemoAccounts()` **只当非管理员用户名恰好是旧五项 `{supervisor,leader,leader2,member,member2}`** 时触发：`product/shop/publish_task` 的 owner_id+org_id→admin；删除涉及这些用户的 product/shop_distribution；下级 parent_id 暂挂 admin；删 5 个用户（sys_user_role 级联、network_account FK CASCADE）；admin ACTIVE 且 passwordHash 重置为 `123456`。非该精确集合只 log 不清理（之后 admin 新建的账号不会被重启误删）。
- 默认库实际升级（11:42 左右）：日志 `Consolidated 5 legacy demo accounts into admin...`；pre 6 users/5 products/4 shops/dist2+1, post users1/products5/shops4/owners全1/distributions0、listing1/jobs3保留。旧密码 401、新密码 200。**备份 `logs/backup/management_system-before-v0.21.0.dump` 保留供回滚**。如需再次改变归并策略，先备份默认库。
- 重启不误删：新建临时 `persist114443`（主管 id13）→多次重启仍在并可 InitPass 登录；日志不再 Consolidated，提示 not legacy fixture；随后已 DELETE，usersAfterCleanup=["admin"]（`v021-restart-persistence.json`）。勿再创建测试用户留在默认库。

### 3.2 用户修改/删除（v0.21.0 新增）

- **PUT `/api/users/{id}`**（`user:manage`，单机）：`UpdateUserRequest{displayName @NotBlank @Size60, password 可空}`；password 非空须 `^(?=.*[A-Za-z])(?=.*\d).{8,64}$`，空/nil 不改；仅改 displayName 和可选密码 BCrypt；**不改 username/roles/parentId/orgId**。不能改自己（409 `不能修改当前登录账号`）、不能改 ADMIN（403 `管理员账号受保护，不能修改或删除`）、不在可见范围 404。网络模式两个端点返回 400（账号由网络目录管理）。重置后旧密码立即失败，已签发 JWT 到期前仍可能有效（无黑名单）。
- **DELETE `/api/users/{id}`**（`user:manage`，单机）：保护同 update；依次检查下级账号（`SysUserRepository.countByParentId`）→商品（`ProductRepository.countByOwnerId`）→店铺（`ShopRepository.countByOwnerId`）→发布任务（`PublishTaskRepository.countByOwnerId`），任一 >0 返回 409 + 数量/原因，**不删/不转资产**；通过后删除该用户作为 from/to 的 `product_distribution`/`shop_distribution`（新派生 `deleteByFromUserIdOrToUserId`），再删 sys_user（角色关联级联）。不能删自己/ADMIN。想只禁登录用原 `PATCH /api/users/{id}/status` 停用（级联下级；启用须上级全活跃）。
- 原新增用户 `POST /api/users`（`user:create`）与层级不变：ADMIN→SUPERVISOR；SUPERVISOR→TEAM_LEAD；TEAM_LEAD→MEMBER；MEMBER 无 user:manage。只有 admin 时要先「新增主管」，需组长/组员再由主管/组长登录后创建。新账号初始密码 8–64 位字母数字。
- 后端文件：新增 `identity/api/UpdateUserRequest.java`；改 `identity/api/UserController.java`（PUT/DELETE，网络模式 400）、`identity/service/UserService.java`（update/delete/loadManageableUser + 新仓储依赖）、各 repo 派生方法（countByParentId/countByOwnerId/deleteByFromUserIdOrToUserId）。前端：`api/types.ts UpdateUserPayload`、`api/user.ts update/remove`、`views/UsersView.vue`（networkMode、canEditRow、编辑成员弹窗、新密码+确认、删除按钮/二次确认、操作列宽204/row-actions）；`apiList.ts` 增 PUT/DELETE `/api/users/{id}`、登录示例密码123456、组织树说明。端点62→**64（60业务+4系统；13公开/51鉴权）**；无迁移 V1–V9。

### 3.3 使用说明与 mdview（同目录交付）

- **使用说明**：`docs/USER_GUIDE.md`（23,143 B，约280行）→ 复制到项目根 `使用说明.md` 与 `dist/installer/产品仓库管理系统使用说明.md`，三份 SHA 相同。目录内容：登录与唯一 admin/123456；店铺/商品/用户添加修改删除；商品复制本地/发布任务；微信小店 API（官方 AppID/AppSecret 获取「微信小店后台→服务市场→经营工具→自研」，在店铺管理填写→检测 stable_token→保存→API已接入；force_refresh限频；系统不签发密钥）；mdview 使用；故障/备份/规则速查。文档写实际操作与限制（用户删除依赖、管理员保护等）。
- **mdview 安装包**：`dist\installer\mdview-setup-2.0.45.exe`，2026-12-27 从 `https://www.mdview.cn/download/mdview-setup-2.0.45.exe` 官方链接下载（社区版），2,031,400 B，VersionInfo ProductName=mdview/FileVersion=ProductVersion 2.0.45，SHA-256 `bc785a295c01640c4286a9c11cc11a54629e7d982bbac880459493b1d1533433`，`Get-AuthenticodeSignature`=NotSigned。**官网下载页公示的 d79738b7…0b0c7 与实际下载不一致**（页面校验标题仍写 v2.0.36）；两次下载 hash 相同，Last-Modified 2026-12-25T04:58:14Z；已在 `mdview-installer-source.json` 记录 officialPageClaimedSha256/officialPageChecksumMatched=false/source/note，并有 `.sha256`。Windows Defender 自定义扫描 `found no threats.`。**本轮未运行/安装该安装包**，本机原有 mdview 1.0.195 未升级。mdview2026 GitHub release 最新查到 v2.0.13（较旧），未用它替换；若未来要改用需核对 digest 并说明。
- `dist\installer` 现有：`ProductWarehouse-Setup-0.21.0.exe` (+sha256)、`ProductWarehouse-Setup-manifest.json`、`mdview-setup-2.0.45.exe` (+sha256)、`mdview-installer-source.json`、`产品仓库管理系统使用说明.md`；旧 0.20/0.19/... 主安装包仍保留。mdview/说明书是旁置文件，**未打进 NSIS**；`scripts/build-installer.ps1` 未修改，重跑只改主 exe/manifest，不会自动更新旁置说明书/mdview。

### 3.4 版本文件与构建产物

- 版本统一 **0.21.0**：`backend/pom.xml`、`backend/src/main/resources/application.yml` 的 `app.version`（注意 `info.app.name/version/description` 均 4 空格缩进；曾因版本补丁丢缩进启动失败，勿重犯）、`backend/Dockerfile` jar 名、`frontend/package.json`、`frontend/src/layout/MainLayout.vue`、`frontend/src/views/LoginView.vue`、`frontend/src/views/SetupView.vue`；`installer/README-INSTALL.txt` 已把初始凭据改成 admin/123456 并提示无快捷登录。
- Jar：`backend/target/product-warehouse-backend-0.21.0.jar` **69,293,837 B**，2026-12-27 11:41:33，SHA-256 `4f49195092fb39638ca24a304f2d48632e6734cc03e093faf2a1ac4487bc6727`（`backend-v021-package.log`）。旧 0.20 jar 留在 target 作历史。
- 最终前端：`logs/verification/frontend-v021-build.log` exit0，**1759 modules / 8.65s**；`LoginView-M_U2fOF8.js`8.56kB、`UsersView-DiB4N1op.js`17.79kB、`ProductsView-CWOTyVpd.js`193.67kB、入口 `index-tzCHprP8.js`1,132.02kB(gzip376.25)、`UsersView-1Iwdt9BV.css`5.84kB、`LoginView-CP59XDlj.css`9.39kB；仅既有 chunk>500kB warning。
- 安装包：`dist/installer/ProductWarehouse-Setup-0.21.0.exe` **118,794,680 B**，SHA-256 `8277f8df13b73f854230d8c338c314af4a56a353d7956c138c25ff279db2d3c7`；manifest version0.21.0 / bytes118794680 / stagedPayloadBytes226,412,884 / builtAtUtc2026-12-27T03:54:45.8861419Z；EXE ProductVersion0.21.0；`installer-v021-build.log`。**仅构建/哈希/manifest核对，未安装交互验收/安装副本内功能未实跑**。

## 4. 关键证据/日志（路径相对 `C:\Users\gwy20\Documents\deepseek-harness\default-workspace\Management Syetem`）

- **全量后端**：`logs/verification/backend-v021-test.log` — `mvn -B test` **92 tests / 26 类，0 failures / 0 errors / 0 skipped，BUILD SUCCESS，Total time 01:02 min**。聚焦 `v021-user-focused-test.log`（UserManagement 2 + HierarchyDistribution 3 通过）。新增 `backend/src/test/java/com/productwarehouse/UserManagementIntegrationTest.java`。
- **性能/复制本地（v0.20 仍生效）**：`backend-v020-test.log`、`perf-v020-baseline-test.log`、`perf-v020-after-projection-test.log`；列表优化基线→结果 实体1068→18、集合52→2、中位70.0→40.5ms（单机隔离夹具，不代表生产 P50/吞吐）；本版未改商品列表/复制代码。
- **默认库升级/备份**：`logs/backup/management_system-before-v0.21.0.dump` 68,543B sha c043f39a…e6cf43（pg_dump -Fc，pg_restore -l 可读）；`logs/one-click/backend.out.log` 首次升级有 `Consolidated 5 legacy demo accounts into admin...`。`runtime-v021-smoke.mjs/json`：**8/8**（health UP/version0.21/front200/旧密码401/新密码200/用户仅admin/商品店铺归管理员/dashboard）。`v021-fresh-seedcheck.json`（空库只种 admin）、`v021-restart-persistence.json`（新用户跨重启保留）。`v021-seedcheck-backend.out.log` 为空库测试日志（临时库已 drop）。
- **浏览器 E2E**：`logs/verification/e2e-v021/ui-v021-admin-users.mjs` → `ui-v021-admin-users-result.json`、`ui-v021-admin-users.log`；**9/9，browserErrors=0**：登录页无 `.demo-block/.demo-card`、无旧账号、输入为空→admin/123456 登录→人员管理仅 admin 行/无按钮→UI 新增主管→编辑弹窗改名+新密码→旧密码401/新密码200→删除确认→恢复仅 admin；cleanup alreadyGone；默认库无临时用户。截图 `docs/screenshots/v0.21.0-login-no-quick-login.png`、`-users-admin-only.png`、`-user-edit-dialog.png`、`-users-after-cleanup.png`。
- **构建/安装包**：`frontend-v021-build.log` / `installer-v021-build.log` / `backend-v021-package.log`；`mdview-installer-source.json`、`mdview-setup-2.0.45.exe.sha256`；`本机 mdview 1.0.195` 仍在 `D:\Program Files (x86)\mdview`（原样未升级）。
- **文档**：当前 `VERIFICATION.md`（v0.21）与归档 `VERIFICATION_v0.20.0.md`；`USER_GUIDE.md`、根 `使用说明.md`、`dist/installer/产品仓库管理系统使用说明.md`；README 顶部 v0.21 + 新章节 + 历史；ARCHITECTURE 顶部 + §29；API_LIST 顶部 + §18 + 总表64；INSTALLER 顶部/§5.3；PERFORMANCE 审计顶部 v0.20 note（性能内容未改）；`WECHAT_KUAISHOU_WINDOW_PLUGIN.md` 顶部需为 v0.21 未改插件 note（此轮已加/见文件）。文档链接检查日志 `logs/verification/doc-links-v021.log`（收尾跑后数字见 VERIFICATION §4.4/§6）。

## 5. 启动/构建/测试/发布命令与内存注意事项（非常重要）

环境：Windows；`JAVA_HOME=E:\JDK\Java 21`；Maven `D:\dev-tools\apache-maven-3.9.16\bin\mvn.cmd`；`pnpm.cmd`/`node` PATH；PowerShell 5.1 `powershell.exe` 与 `pwsh`；Docker `D:\dev-tools\bin\docker.cmd`（WSL UbuntuDev）。物理内存16GB，虚拟提交经常紧；**并发跑 Maven/安装包/Edge E2E 会 OOM**。

- **Maven 测试/打包先停默认服务**：
  ```powershell
  Set-Location 'C:\Users\gwy20\Documents\deepseek-harness\default-workspace\Management Syetem'
  .\一键启动.exe -Stop -NoPause
  Set-Location 'C:\Users\gwy20\Documents\deepseek-harness\default-workspace\Management Syetem\backend'
  $env:JAVA_HOME='E:\JDK\Java 21'
  $env:MAVEN_OPTS='-Xms64m -Xmx640m'
  & 'D:\dev-tools\apache-maven-3.9.16\bin\mvn.cmd' -B test
  & 'D:\dev-tools\apache-maven-3.9.16\bin\mvn.cmd' -B -DskipTests package
  ```
  测试用 `management_system_test`（test profile 里 `seed-demo-team: true`，保留六账号夹具）；**`application-test.yml` 不在可执行 jar 中**，不要用 jar + 仅 `--spring.profiles.active=test` 误以为在测试库。手动空库/测试库实例需用环境变量 `SPRING_DATASOURCE_URL/USERNAME/PASSWORD` 或显式 `--spring.datasource.*`（见 VERIFICATION §4.2），并 `--app.wechat.sync-worker-enabled=false --app.wechat.sync-mode=SYNC --app.publish.worker-enabled=false --app.goods.download-enabled=false`。测试库现有历史数据多，不要清掉默认库。
- **前端**：`Set-Location 'C:\Users\gwy20\Documents\deepseek-harness\default-workspace\Management Syetem\frontend'; $env:NODE_OPTIONS='--max-old-space-size=1536'; pnpm.cmd run build`（1759 modules，约8–10s；最终日志 `frontend-v021-build.log`）。Vite dev 读取 `frontend/src` 为默认运行（构建用于安装包/最终产物）。
- **安装包（单独运行、停服务、低内存）**：
  ```powershell
  Set-Location 'C:\Users\gwy20\Documents\deepseek-harness\default-workspace\Management Syetem'
  .\一键启动.exe -Stop -NoPause
  $env:JAVA_TOOL_OPTIONS='-Xmx256m -XX:ReservedCodeCacheSize=64m'
  powershell.exe -NoLogo -NoProfile -ExecutionPolicy Bypass -File .\scripts\build-installer.ps1 *> .\logs\verification\installer-v021-build.log
  ```
  成功更新 manifest/.sha256/EXE（约几十秒），临时 stage 删除；旁置的说明书/mdview 不归构建脚本管，重建后仍需确认同目录文件在。启动：`.\一键启动.exe -NoBrowser -NoPause`，约14–16秒；`-Stop`只停 Java/Node，DB/Redis 留。
- **默认库注意**：现在 users=1 admin、products=5、shops=4 全归 admin，distributions=0、listing1/jobs3历史；**不要再次运行或重设归并逻辑误删 admin 新用户/业务数据**。`seedDemoTeam=false` 生产默认；旧五账号集合逻辑不会再在只有 admin 时触发。若需重置 admin 密码/恢复默认库，先用 `logs/backup/management_system-before-v0.21.0.dump` 或新备份（`docker exec postgres pg_dump -Fc` → 容器内 `/tmp` 用 base64 传主机，`docker compose cp` 不支持服务→Windows主机；证据方法见 VERIFICATION §3.1）。
- **Pid/服务**：最终 PID 后端2416/前端1908（19:55:07→19:55:22）。调试中 `一键启动` 不要用 Windows PowerShell 的 `| Out-Host` 管道（可能等子进程继承的 stdout 句柄而挂起；直接 `& '.\一键启动.exe' ...` 在工具里正常；挂起脚本被 job_kill 时其子 java/node 会一起停，需重新启动）。CUA/桌面操作只在需要看 UI 时使用；默认本机服务用普通 API/浏览器即可。
- **验证命令/证据惯例**：node scripts 在 `logs/verification/`（runtime-v021-smoke.mjs、e2e-v021/ui-v021-admin-users.mjs、v021-restart-persistence-check.mjs）。测试文档检查 `node logs\verification\check-doc-links-v0131.mjs`；本轮变更多，收尾已跑并存 `doc-links-v021.log`（见 VERIFICATION §4.4/§6 实际数字）。版本/文档约定：pom/application.yml/Dockerfile/package.json/三处 Vue 同改；README 顶部+更新章节+历史沿革+构建/验证摘要+安装包块+截图；ARCHITECTURE顶部+新§；API_LIST顶部+§+总表行；VERIFICATION先归档旧当前→新当前；INSTALLER顶部/§；HANDOFF；安装包只哈希核对时必须写未实机验收。

## 6. 当前未验证/未完成边界（诚实口径）

- **默认 admin 弱密码 123456** 仅适合可信本机/内网，未实现管理员自助改密/强制改密；页面不能修改/删除 admin 或自己；不要把端口暴露公网。单管理员是初始/清理基线，管理员仍可逐级新增/编辑/删除用户。旧库自动归并仅精确匹配旧五演示账号集合（若有人工自定义账号，不会自动清除，需备份后在 UI 逐个处理）。
- **用户修改/删除**：仅单机模式；用户名/角色/直属上级/归属不可改；密码重置后已发 JWT 到期前仍可能有效（无黑名单/即时吊销）；删除只允许无下级/商品/店铺/发布任务，不提供一键转移；`network_account` 等隐式级联依赖未在真实网络模式验证；网络模式两个新方法400，原网络账号目录“只填用户名”列表保留（不自动登录/不填密码）。
- **微信小店 API**：用户指南按官方文档描述取得 AppID/AppSecret 的路径（微信小店后台→服务市场→经营工具→自研）；本轮未用真实凭据联网验证/未申请权限，实际后台名/流程以微信为准。AppSecret/access_token 加密不回显既有功能未改。系统不签发密钥、不绕审核/IP白名单。
- **mdview**：官网 2.0.45 下载包实际 SHA 与官网公示不一致（页面仍旧v2.0.36标题），NotSigned，仅从官网链接获取并经 Defender 扫描未发现威胁；未运行/未安装，不保证供应链绝对可信；严格场景改用官网 Microsoft Store 签名版/GitHub 官方核对。**主安装程序 0.21 只做构建/哈希/manifest/EXE版本核对，未重复安装/覆盖/卸载验收，安装版内升级/新用户CRUD/说明/mdview打开均未实机**。旁置说明/mdview不打包 NSIS；build-installer 不会拷贝/更新它们。
- **未重跑**：v0.20 复制本地浏览器 E2E、v0.19 真实微信窗口媒体 E2E、v0.17 纯文字 UI 回归等；这些旧代码未改，后端92例全通过提供回归。未对 mdview 逐项渲染指南做图/表审美验证（纯Markdown）。未做安装版里 Docker 冷启动/权限测试。
- 旧插件/媒体边界仍如 `WECHAT_KUAISHOU_WINDOW_PLUGIN.md`；默认库现有微信凭据是否真实可用未在本轮验收；不要新写默认库商品以触发外部微信同步。

## 7. 下一轮接手建议

1. 读本文件→VERIFICATION→USER_GUIDE→插件说明；确认 `GET /actuator/info` version=0.21.0、front200、默认库 users=1 admin/products5/shops4。若没起服务：`.\一键启动.exe -NoBrowser -NoPause`（先看 Docker/WSL 是否正常）。
2. 要看界面/功能：浏览器 <http://127.0.0.1:5173/> → admin / 123456 → 人员管理/店铺管理/商品仓库；不要把测试账号留在默认库。新增测试/清理最好自行创建后删除。
3. 改任何代码：按 §5 版本文档流程；跑全量后端测试（92/26 基线）与前端 build；写操作/E2E 的临时账号或数据库须清理；默认库升级如再涉及数据改动先备份。若改 mdview/说明书，记得三处副本同步并重跑文档链接检查。
4. 剩余可做优化/需求（未要求勿擅动）：管理员改密/强制首次改密/用户转移资产；网络模式用户编辑删除；Element Plus 按需/弹窗懒加载；真实安装版实机验收；mdview 哈希来源再核、固定校验；更新旧历史文档中标注为当前的不实句子（以本文件/VERIFICATION 为准）。
