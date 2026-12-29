# 验证记录（Verification）· v0.8.0

> 验证时间：2026-12-22 晚（Asia/Shanghai；PW-LAN 最终构建与回归约 23:19–23:25）及 **2026-12-23 15:24–15:30（微信 stable_token HTTP 412 补丁的全量构建、重启与真实接口回归，见 §2.2）**。范围：v0.8.0「PW-LAN 局域网协作」实现验收，以及既有单机、商品 / 店铺下发、官方商城链接采集、微信凭据检测等回归。证据以真实命令输出、Surefire / 构建日志和 `docs/screenshots/` 中由 Edge headless 生成的截图为准；本文不把未执行的检查写为通过。

## 1. 结论摘要

| 项目 | 结果 | 证据 |
| --- | --- | --- |
| 后端 `clean package`（含全部测试） | **通过：37 tests，0 failures，0 errors，0 skipped，BUILD SUCCESS** | **最新** `logs/verification/backend-v08-wechat412-package.log`；jar `backend/target/product-warehouse-backend-0.8.0.jar`，69,036,463 字节，2026-12-23 15:27:24（含微信 412 修复）。12-22 的 `backend-v08-test.log` 为修复前历史构建 |
| 认证助手 `auth-agent` 测试 | **通过：2 tests，0 failures，0 errors，0 skipped，BUILD SUCCESS** | `logs/verification/auth-agent-test.log`；`auth-agent/target/pw-auth-agent.jar` |
| 前端 `pnpm --dir frontend run build` | **通过，exit 0，built in 6.72s**（仅 chunk >500 kB 的体积提示） | `logs/verification/frontend-v08-build.log`；刷新 `frontend/dist/` |
| 后端运行 | **UP；默认单机模式 `enabled=false`、`localLoginEnabled=true`** | 2026-12-23 用修复后的 jar 重启，PID 14916；`http://127.0.0.1:8080/actuator/health` 返回 `{"status":"UP"}`，`/api/network/status` 正常。历史验收时 PID 9456 已停止 |
| 前端运行 | Vite 5173 HTTP 200，代理至宿主 8080 v0.8.0 | `http://127.0.0.1:5173/`；验收时 PID 12932 |
| Edge headless 单机回归（1440×900） | **PASS，浏览器错误 0** | §4.1；`logs/verification/ui-v08-solo.log`；截图 `login.png`、`dashboard.png` |
| 接口一览最新构建核对 | **50 端点 / 11 模块 / 公开 12 / 需认证 38；「局域网协作」筛选 13 条** | §4.2；`logs/verification/ui-v08-final-shots.log`；截图 `api-list.png`、`api-list-network.png` |
| 本机回环双节点 E2E | **PASS：建网 → 邀请 → 入网 → 目录登录 → 发送 → DELIVERED → 收件确认 → 导入 2 SKU 草稿** | §4.3；截图 `lan-*.png`；临时脚本 `%TEMP%\pw-v08-lan-e2e.mjs`（不随仓库分发，运行输出未另归档） |
| 2026-12-23 微信 `stable_token` HTTP 412 修复回归 | **通过：夹具 5 / 5；全量 37 / 37；运行中后端对真实微信接口使用格式合法测试凭据返回业务 `errcode 40013`（API HTTP 200），不再 412** | §2.2；`logs/verification/backend-v08-wechat412-package.log`、`logs/verification/wechat412-after-fix.json` |
| 未覆盖 / 限制 | 无第二台物理机 / 真实网卡 / 防火墙验收；未重建 v0.8.0 容器镜像；MySQL 未实机；真实平台发布仍 mock | §6 |

## 2. 后端自动化测试（37 个 / 11 个类）

最终一次全量命令（先停掉占用旧 jar 的 java 进程；Windows 下运行中的 jar 会锁文件）：

```powershell
$mvn = 'D:\Program Files\JetBrains\IntelliJ IDEA 2023.3.6\plugins\maven-plugin\lib\maven3\bin\mvn.cmd'
cd 'D:\Management Syetem'
& $mvn -f backend/pom.xml clean package 2>&1 | Tee-Object -FilePath 'logs\verification\backend-v08-test.log'
# 产物：backend/target/product-warehouse-backend-0.8.0.jar
```

本会话的 shell PATH 未注入 Maven，因此使用 IntelliJ IDEA 自带的 Maven 3.9.16（Java 21.0.12.1 / Oracle）；Maven 版本与 JDK 21 满足 pom 要求。测试 profile 使用 PostgreSQL 16 `127.0.0.1:15432/management_system_test`，不会改动默认开发库。

最终 Surefire 汇总（`logs/verification/backend-v08-test.log`）：

```text
[INFO] Tests run: 37, Failures: 0, Errors: 0, Skipped: 0
[INFO] BUILD SUCCESS
[INFO] Total time:  41.303 s
[INFO] Finished at: 2026-12-22T23:23:01+08:00
```

| 测试类 | 用例数 | 覆盖（本轮最终结果均为 0 failures / 0 errors） |
| --- | ---: | --- |
| `SecurityIntegrationTest` | 5 | 登录、JWT、权限、汇报链 / 下发只读与数据范围基础安全 |
| `HierarchyDistributionIntegrationTest` | 3 | 逐级开户、越权禁止、跨团队不可见、商品下发只读 / 跳过 / 不可编辑 |
| `PublishFlowIntegrationTest` | 3 | 发布 / 下架、失败退避重试、重试耗尽人工 retry、配额等（仅 mock adapter） |
| `ProductMediaIntegrationTest` | 3 | 上传鉴权、multipart、文件魔数、类型 / 大小、媒体读取、AI DEMO 边界 |
| `ShopDistributionIntegrationTest` | 1 | 店铺下发绑定、接收人可见可用、跳过规则、只读 / 越权 |
| `WeChatCredentialIntegrationTest` | 5 | `stable_token` 检测、加密保存、脱敏、失败不落库、空 secret 保留；测试内嵌 HTTP 夹具不访问真实微信。**2026-12-23 补强**：夹具对 `Transfer-Encoding: chunked` 或缺少 `Content-Length` 的请求返回空体 412，防旧传输方式回归 |
| `CredentialCipherTest` | 2 | AES-256-GCM 不同随机 IV 往返、篡改 / 异密钥拒绝 |
| `OfficialHotProductLinkIntegrationTest` | 3 | v0.7.0：官方商城入口、解析输入校验、官方完整性 / SSRF 拒绝（MockMvc，不访问外网） |
| `OfficialProductParserTest` | 10 | v0.7.0：微信公开数据 / JSON-LD / OG 回退、域名 / ID 提取、SSRF IP 分类等（合成夹具） |
| `UuidV7Test` | 1 | v0.8.0 新增：UUIDv7 版本 / 变体位、时间有序、唯一性 |
| `NetworkTransferServiceTest` | 1 | v0.8.0 新增（收尾复查补强）：Mockito 服务级测试确认 `ARCHIVED` 商品在快照 / 打包 / 调用投递前被后端拒绝，错误 400，且不派发 `sendTransfer`、不写发件记录 |
| **合计** | **37** | **全部通过** |

说明：

- `NetworkTransferServiceTest` 是在收尾复查时发现「UI 过滤归档商品、但后端发送服务未显式校验 `ARCHIVED`」后补上的服务端防护与测试；重新执行了完整 `clean package`，最终产物即包含该修复。该用例是单元 / Mockito 测试，不是 SpringBootTest。
- v0.8.0 没有为后端 `NetworkTransferService` / `NetworkService` 另写 SpringBootTest 级网络集成测试；真实签名、mTLS、隔离、幂等、篡改包边界由 `auth-agent` 集成测试与下节的双节点 E2E 覆盖。`reject` 与后端重复导入的事务 / 幂等没有单独自动化测试。

### 2.1 认证助手测试

```powershell
cd 'D:\Management Syetem'
& $mvn -f auth-agent/pom.xml test 2>&1 | Tee-Object -FilePath 'logs\verification\auth-agent-test.log'
```

```text
[INFO] Running com.productwarehouse.agent.LanAgentIntegrationTest
[INFO] Tests run: 2, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 2.603 s -- in com.productwarehouse.agent.LanAgentIntegrationTest
[INFO] Tests run: 2, Failures: 0, Errors: 0, Skipped: 0
[INFO] BUILD SUCCESS
[INFO] Total time:  5.281 s
[INFO] Finished at: 2026-12-22T23:22:06+08:00
```

- 测试使用临时数据目录与回环随机端口、真实 mTLS 1.3 握手；`auth-agent/target/pw-auth-agent.jar` 为 Maven Shade 可执行 jar（12,523,127 字节，2026-12-22 22:26:55）。
- `enrollCrossNodeLoginSyncAndDirectoryProtection`：根节点初始化、邀请码入网、跨节点登录、目录同步、公开目录不含密码材料等。
- `transferIsSignedQuarantinedIdempotentAndAckable`：一次性邀请 / 重复 init 拒绝、错误密码 / 停用账号、清单签名、隔离、同 ID 同内容幂等、同 ID 不同内容冲突、篡改包拒收、确认消包。

### 2.2 微信 `stable_token` HTTP 412 修复回归（2026-12-23）

- **现象**：旧后端调用微信 stable_token 时，店铺凭据检测返回 `code=0` 但 `data.success=false`、`errCode="HTTP_412"`、`errMsg="微信接口返回 HTTP 412"`、`solution=null`。真实微信接口对该请求返回 `HTTP/1.1 412 Precondition Failed`、`Content-Length: 0`、空 body。
- **根因**：旧客户端 `WeChatStableTokenClient` 使用 `SimpleClientHttpRequestFactory`，以 `Transfer-Encoding: chunked` 流式写 JSON 请求体，没有固定的 `Content-Length`；微信网关因此直接拒绝并返回空体 412，请求并未进入 AppID / Secret 业务校验。用测试凭据对比：默认 `curl --data-binary @file`（固定长度）返回 HTTP 200 业务 JSON `{"errcode":40013,"errmsg":"invalid appid ..."}`；同一请求显式加 `Transfer-Encoding: chunked` 则复现 412。**不是 AppID / AppSecret 格式或编码错误，也不是代理域名错误**。
- **修复**：`backend/src/main/java/com/productwarehouse/shop/service/WeChatStableTokenClient.java` 改用 `JdkClientHttpRequestFactory` + JDK `HttpClient`（HTTP/1.1、连接与读取超时仍用 `app.wechat.timeout-seconds`，不跟随重定向）；先用 `ObjectMapper.writeValueAsBytes(payload)` 得到字节数组，再以 `.contentLength(requestBody.length).body(requestBody)` 发送，并附加 `User-Agent: ProductWarehouse-WeChatStableToken/1.0`。URL 仍固定为配置的微信 `stable_token` 接口，不记录 AppSecret / access_token。若仍由其他代理改写为 chunked 并被拒绝，错误会明确提示检查网关传输编码。
- **回归用例**：`backend/src/test/java/com/productwarehouse/WeChatCredentialIntegrationTest.java` 的内嵌 HTTP 夹具在收到 `POST /cgi-bin/stable_token` 时检查 `Content-Length` / `Transfer-Encoding`；缺 Content-Length 或使用 chunked 时返回空体 412（与真实网关一致）。改动客户端前定向测试失败；修复后定向 `WeChatCredentialIntegrationTest` 5 / 5 通过，再执行全量 `clean package`：

```text
Tests run: 37, Failures: 0, Errors: 0, Skipped: 0
BUILD SUCCESS
Total time:  41.755 s
Finished at: 2026-12-23T15:27:24+08:00
```

  - 最新构建日志：`logs/verification/backend-v08-wechat412-package.log`；产物 `backend/target/product-warehouse-backend-0.8.0.jar`，69,036,463 字节，2026-12-23 15:27:24。`Clean package` 已重新跑完 11 个测试类，不是只跑单个测试。
- **运行态真实验证**：停止旧 PID 9456 后以修复后的 jar 重启（PID 14916，2026-12-23 15:29:27 启动），`GET /actuator/health` 为 UP，`GET /api/network/status` 返回默认单机 `enabled=false, localLoginEnabled=true`。用管理员登录后调用 `POST /api/shops/wechat-credential/check`，请求体为格式合法但**非真实的测试凭据**（`appId=wx1234567890abcdef`，`appSecret` 为 32 位十六进制占位串，`forceRefresh=false`），结果为：

```text
HTTP 200
{"code":0,"message":"success","data":{"success":false,
 "message":"invalid appid rid: ...","errCode":"40013",
 "errMsg":"invalid appid rid: ...","endpoint":"https://api.weixin.qq.com/cgi-bin/stable_token",
 "apiMode":"STABLE_TOKEN"}}
```

  - 原始响应（脱敏：不含 AppID / Secret / token）保存在 `logs/verification/wechat412-after-fix.json`；`errCode` 由旧的 `HTTP_412` 变成真实微信业务错误 `40013 invalid appid`，证明请求已以可接受的传输格式到达微信业务层。
  - 这次真实验证**只证明传输层 412 已修复**；没有可用的真实商家 AppID / AppSecret，因此没有验证真实凭据下的 `access_token` 成功签发、到期时间或保存后的真实调用。真实凭据若返回 `40013 invalid appid` / `40125 invalid appsecret` / `40164 IP 不在白名单` 等，是微信业务错误，应按微信提示核对对应配置，不是本次 412 传输问题。
- 本次仅改后端传输客户端与测试夹具，前端代码无需修改（检测按钮展示后端返回的 `success/message/solution`）；Vite 5173 仍返回 HTTP 200 并代理到 8080。未重建前端、未触碰 Docker 8088 旧镜像。

## 3. 前端生产构建

```powershell
cd 'D:\Management Syetem'
pnpm --dir frontend run build 2>&1 | Tee-Object -FilePath 'logs\verification\frontend-v08-build.log'
```

- exit 0，`vue-tsc --noEmit` 与 `vite build` 通过，`✓ built in 6.72s`。
- 仅有 `Some chunks are larger than 500 kB after minification` 的 Vite 体积提示，不是错误；主包 gzip 约 375 kB。
- 本轮接口清单已与后端对齐为 **50 端点**；最新构建后由 §4.2 在 Vite 页面实际核对，未停留在旧 `api-list` 截图。

## 4. 浏览器端验证（Edge headless / CDP，1440×900）

环境：Windows Edge headless，CDP 独立临时 profile；前端 `http://127.0.0.1:5173` 代理至默认后端 8080 v0.8.0；脚本均在 `%TEMP%`，不作为产品代码入库。

### 4.1 默认单机模式回归（最终构建后重跑）

脚本：`%TEMP%\pw-v08-solo.mjs`；日志：`logs/verification/ui-v08-solo.log`；结果 **exit 0，browser errors `[]`**。

- 打开 `/login`：登录表单默认 `admin`（用户名类型 text，密码仅以掩码 / `***` 记录），页面版本 `v0.8.0`；有演示账号块，无网络账号目录块（`networkAccounts:false, demoBlock:true`）。
- 点击「进入系统」→ `/dashboard` 工作概览；管理员菜单为 `工作概览 / 人员管理 / 商品仓库 / 店铺管理 / 发布任务 / 接口一览`，没有「网络与设备」或「收到的商品」；`hasNetworkChip:false`，`hasVersion:true`。
- 在关闭网络的构建态直接访问 `/setup`、`/network`、`/inbox`：均安全重定向到 `/dashboard`。
- 退出后以种子组员 `member` 正常登录 → `/dashboard`，显示组员的工作概览（可见商品 2、店铺 1），菜单无「接口一览」与管理入口。
- 浏览器异常 / console error / log error 数为 0。已更新 `docs/screenshots/login.png`、`docs/screenshots/dashboard.png`（v0.8.0）。

### 4.2 接口一览 50 端点与网络分组（最终构建后重拍）

脚本：`%TEMP%\pw-v08-final-shots.mjs`；日志：`logs/verification/ui-v08-final-shots.log`；结果 **exit 0，browser errors `[]`**。

- `/api-list` 标题区实际渲染：`共 50 个端点，覆盖 11 个模块，其中 12 个为公开端点`；统计卡 `端点总数 50 / 需鉴权端点 38 / 公开端点 12`。
- 分组按钮包含「局域网协作 13」；点击后页面显示 `筛选出 13 / 50 个端点`，13 条 `/api/network/*` 路径全部存在于渲染文本：`status`、`directory`、`setup/init`、`setup/join`、`invite`、`nodes`、`sync`、`audit`、`transfers/send`、`transfers/outgoing`、`inbox`、`inbox/{transferId}/import`、`inbox/{transferId}/reject`。
- 截图：`docs/screenshots/api-list.png`（全部分组与 50 计数）和 `docs/screenshots/api-list-network.png`（仅网络分组的 13 条接口）。视觉上无越界 / 重叠，页面深色侧栏与新增分组正常。

### 4.3 PW-LAN 本机回环双节点 E2E（真实服务闭环）

临时脚本：`%TEMP%\pw-v08-lan-e2e.mjs`，使用与虚拟桌面 Chrome 等价的 Edge headless（A、B 两个浏览器上下文）。**运行结果 `LAN UI E2E PASS`，browser errors `[]`**。该 E2E 使用临时测试栈，未写入仓库脚本；截图由该轮直接截取。

临时栈（验收后全部停止）：

| 节点 | agent peer / control | backend | DB（PostgreSQL） | Vite（代理） |
| --- | --- | --- | --- | --- |
| A（总部仓库主机，根节点） | 19443 / 19444 | 18080 | `pw_lan_a` | 5174 → 18080 |
| B（二号仓门店电脑，成员节点） | 19453 / 19454 | 18081 | `pw_lan_b` | 5175 → 18081 |

验证流程与观察结果：

1. A 浏览器打开首次设置 `/setup`：显示三步式 PW-LAN 引导（本机认证助手运行中 / 创建新网络 / 使用邀请码加入）；填写网络「齐步供应链协作网」、设备「总部仓库主机」、管理员账号与密码，提交创建 → 后端 `/api/network/setup/init` 返回成功，管理员 `admin@<A节点码>` 建网并登录。截图 `lan-setup-init.png`、`lan-node-a-dashboard.png`、`lan-network.png`、`lan-invite.png`。
2. A 在「网络与设备」生成一次性邀请码；B 浏览器通过 `/setup` 邀请码加入，填写设备名「二号仓门店电脑」→ mTLS 入网成功并生成 B 节点。截图 `lan-setup-join.png`、`lan-login-b.png`、`lan-node-b-dashboard.png`。
3. A 同步后网络页显示 2 台已信任设备（根节点 A + 成员节点 B）、目录账号、操作审计；截图 `lan-network-two-nodes.png`。
4. B `/login` 显示网络账号卡（只填登录名，不填密码）；B 点击账号卡后 `admin@<A节点码>` 登录成功，归属于 A 节点验证后取得本机短时 JWT；修复了早期「目录 handle 已带 @节点码 时前端再次拼接」的重复后缀缺陷后重测通过。截图 `lan-login.png`、`lan-login-b.png`。
5. A 的商品仓库已有验收商品「局域网验收 · 秋冬加绒卫衣」（2 个 SKU，状态可发布）。A 在商品仓库点「发送到设备」→ 弹窗里已选商品 1 件、接收设备仅列出其他已信任设备「二号仓门店电脑」→ 填写留言并确认发送。截图 `lan-products-node-a.png`、`lan-send-dialog.png`、`lan-send-success.png`。
6. 发送成功弹窗明确提示「商品已送达对方收件箱，对方确认导入后才会生成草稿副本」；A 发件记录状态 **`DELIVERED`**（不是已导入）。截图 `lan-outgoing.png`。
7. B 的「收到的商品」在确认前显示隔离收件包（来源 A、留言、清单摘要、SKU / 大小提示，不进入商品仓库）；B 点确认 → ElMessageBox 二次确认 → 调用 `/api/network/inbox/{id}/import` 成功，页面横幅「已导入 1 个商品为本地草稿」、待确认列表清空。截图 `lan-inbox.png`、`lan-inbox-confirm.png`、`lan-inbox-imported.png`。
8. B 商品仓库出现新草稿「局域网验收 · 秋冬加绒卫衣」：状态 **草稿**，2 个 SKU，价格 ¥129.90–¥139.90，归属为当前 B 节点网络管理员；确认导入后可在 B 本地继续编辑 / 发布。A 原商品未被修改 / 删除。截图 `lan-node-b-products.png`。
9. 同轮验证 A 发件记录、B 空态 / 收件箱刷新、两个页面的 v0.8.0 网络 chip 与新增菜单正常；没有未预期浏览器错误。

说明与边界：

- 这是**单机 Windows 上两套独立 agent / 后端 / PostgreSQL 数据库 / 媒体目录 / Vite 端口**的真实网络协议与服务闭环，TLS 使用回环地址与本地 CA；**不等同于**两台独立物理机、真实局域网网卡、防火墙、跨网段或长时间断线恢复验收，详见 §6。
- 这轮验收商品本身未带本地媒体文件（母版是通过现有商品接口创建的 2 SKU 商品），因此**「带真实本地图片 / 视频的跨节点哈希媒体复制」未在本次 E2E 中端到端演示**；该路径由 `auth-agent` 的隔离 / 哈希 / 篡改测试与 `NetworkTransferService` 后端实现覆盖，属于单元 / 协议级保证，不能写成已通过真实双机媒体验收。
- E2E 运行输出未另存为日志文件（临时栈日志位于 `%TEMP%\pw-lan-e2e\` 及被停止进程的输出）；持久化证据为上述截图、两个测试库的验收记录（`pw_lan_a` / `pw_lan_b`）和脚本本身。无需保留数据库即可复核页面；临时栈不参与默认开发库。

## 5. 验收过程中发现并修复 / 补强的问题

| 问题 | 处理 / 验证 |
| --- | --- |
| 局域网登录页账号目录的 handle 已含 `@节点码`，前端或旧逻辑再拼接导致 `admin@节点码@节点码` 之类重复后缀 | 修正 handle 生成 / 展示，并把已含 `@` 的完整 handle 直接作为网络登录名；双节点 E2E 实际从目录卡进入 B 登录成功（§4.3 第 4 步） |
| 商品仓库发送弹窗过滤了 `ARCHIVED` 商品，但后端 `NetworkTransferService.send` 未显式拒绝（API 调用者可绕过 UI） | 在服务端循环中、生成快照 / 调用 agent 前加 `ProductStatus.ARCHIVED` 校验，返回 400「已归档商品不可发送」；新增 `NetworkTransferServiceTest` 并重跑全量 37 tests、重打包；默认后端已重启到最终 jar |
| 接口一览前端与文档停留在 v0.7 的 37 端点 / 10 模块 / 公开 8 | `frontend/src/data/apiList.ts` 增加「局域网协作」13 条与分组图标 / 说明；重构建；最终页面实际渲染 50 / 11 / 38 / 12，并用筛选网络分组核对 13 条路径（§4.2） |
| 版本、测试数、容器状态、路线图曾有过时文字（0.7.0 / 35 tests / 36 tests / 局域网仅设计稿） | README、ARCHITECTURE、API_LIST 更新至 v0.8.0；后端实际 37 tests、认证助手 2 tests、前端 build 与三组页面回归通过后写本文；旧 v0.4.0 8088 镜像状态在各文档中明确保留 |
| **2026-12-23：微信 stable_token 检测返回 HTTP 412（真实接口）** | 根因为旧客户端 chunked JSON 无 Content-Length 被微信网关以空体 412 拒绝。改用 `JdkClientHttpRequestFactory` + JDK HttpClient 固定长度发送；测试夹具加入网关传输规则模拟。定向 5 / 5、全量 37 / 37，重启后真实接口测试凭据返回业务 `40013 invalid appid`、API HTTP 200（§2.2） |

未声称修复或实现但实际未做的：不提供物理双机验收、不把 mock 平台发布变成真实发布、不提供自动发现 / NAT / Windows 服务安装 / 证书吊销 UI、不改动 MySQL 实测状态。

## 6. 未验证与已知限制

| 范围 | 状态 |
| --- | --- |
| 第二台物理机 / 真实局域网 | **未验证**。仅本机回环双独立节点；真实网卡监听、跨机路由、Windows 防火墙入站、802.1X / 访客网络、跨网段、时钟偏差、高延迟与断线重连均未实测。手动启动须让 `PW_AGENT_ADVERTISE_URL` 使用对端可达的 LAN 地址，且仅在受信 LAN 放行 peer 端口 |
| 安全运维 | CA / 节点私钥 / `PW_AGENT_TOKEN` 由部署者保护；无证书吊销、设备移除、邀请码撤销 UI、agent 服务化安装、自动备份 / 恢复演练 |
| MySQL 8 | 仅备 V6 等价脚本，**未实机**运行迁移或测试 |
| Docker / 8088 | 本机 8088 仍为历史 v0.4.0 镜像；未构建 v0.8.0 后端 / 前端镜像，Compose 不含 auth-agent。宿主 5173/8080 才是本轮 v0.8.0 验收环境 |
| 平台发布 / AI | 三平台真实发布仍为 mock adapter；微信 stable_token：2026-12-23 已用真实微信接口 + 格式合法测试凭据验证传输层（HTTP 200 / errcode 40013，非 412），但**未用真实商家 AppID/AppSecret 验证 token 成功签发与保存**；AI 图片仅可选真实 OpenAI 兼容、默认 DEMO；视频生成预留；未改变这些边界 |
| 官方商品链接采集 | v0.7 已实现；曾对微信小店公开商品链接做过真实解析验证（历史记录见旧版本文档），抖音 / 快手未真实外网联调。v0.8 未重新做外网依赖验证 |
| 媒体 / 幂等事务 | 本机双节点 E2E 未携带本地二进制媒体；`import` 的事务全有或全无、媒体哈希落盘由 `auth-agent` 集成测试（签名 / 隔离 / 篡改）与后端代码实现覆盖，未做 SpringBootTest 级故障注入；`reject` 无单独自动化测试 |
| 归档发送防护 | 由新增 `NetworkTransferServiceTest`（单元测试）覆盖；单机默认 8080 不启用网络，未另起一套双节点复测真实 HTTP 400（逻辑在服务层调用 agent 之前，测试已断言不会 `sendTransfer` / 写发件记录） |

## 7. 证据与产物清单

| 类型 | 位置 / 说明 |
| --- | --- |
| 后端测试 / 打包日志 | **最新** `logs/verification/backend-v08-wechat412-package.log`（2026-12-23，37 tests，含 412 修复）；Surefire 报告 `backend/target/surefire-reports/`。历史 `backend-v08-test.log`（12-22 修复前 v0.8.0 构建）仅作 PW-LAN 验收记录 |
| 微信 412 修复真实接口证据 | `logs/verification/wechat412-after-fix.json`（真实微信响应的脱敏原文；测试凭据，不含 Secret / token） |
| auth-agent 测试日志 | `logs/verification/auth-agent-test.log`；报告 `auth-agent/target/surefire-reports/` |
| 前端构建日志 | `logs/verification/frontend-v08-build.log`；产物 `frontend/dist/` |
| 单机 Edge 回归日志 | `logs/verification/ui-v08-solo.log` |
| 最终登录 / 仪表盘 / 接口一览截图日志 | `logs/verification/ui-v08-final-shots.log` |
| 默认后端运行日志 | 2026-12-23 修复后实例 PID 14916，输出重定向 `logs/backend-v08-fix.out.log` / `logs/backend-v08-fix.err.log`（Spring 在子进程缓冲，空文件不代表未启动；以 `/actuator/health` UP 与端口 8080 归属为准）；历史 `logs/backend-v08.out.log` 为 PW-LAN 验收实例 |
| 可执行后端 jar | `backend/target/product-warehouse-backend-0.8.0.jar`（**69,036,463 字节，2026-12-23 15:27:24**，含归档发送防护与微信 412 修复） |
| 可执行认证助手 jar | `auth-agent/target/pw-auth-agent.jar`（12,523,127 字节） |
| v0.8.0 截图 | `docs/screenshots/lan-setup-init.png`、`lan-invite.png`、`lan-network.png`、`lan-network-two-nodes.png`、`lan-setup-join.png`、`lan-login.png`、`lan-login-b.png`、`lan-node-a-dashboard.png`、`lan-node-b-dashboard.png`、`lan-products-node-a.png`、`lan-send-dialog.png`、`lan-send-success.png`、`lan-outgoing.png`、`lan-inbox.png`、`lan-inbox-confirm.png`、`lan-inbox-imported.png`、`lan-node-b-products.png`、`login.png`、`dashboard.png`、`api-list.png`、`api-list-network.png` |
| 临时脚本 | `%TEMP%\pw-v08-solo.mjs`、`%TEMP%\pw-v08-final-shots.mjs`、`%TEMP%\pw-v08-lan-e2e.mjs`、`%TEMP%\pw-lan-e2e\`（不随产品分发；可删除） |

> 文档同步：实际能力、端口、配置、流程与边界同时记录在 `README.md`（v0.8.0 启动与已知限制）、`docs/ARCHITECTURE.md` §15（PW-LAN 架构）、`docs/API_LIST.md` §13（13 网络端点与复用登录 / 员工接口）、`docs/LAN_INTERACTION_SYSTEM_DESIGN.md`（设计基线 + 实现对照）。若后续修改后端 / agent / 前端行为，必须重跑本节命令并更新本文件，不能只改版本号。
