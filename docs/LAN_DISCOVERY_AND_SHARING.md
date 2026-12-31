# 局域网自动发现与信息共享（v0.25 LAN 增量）

本文档只描述 `feature/v025-lan` 分支新增的行为，不改变既有 PW-LAN 设计（见 `LAN_INTERACTION_SYSTEM_DESIGN.md`）：节点之间仍然只通过双向 TLS（mTLS）与节点证书互信，本机后端只通过回环 IPC（带本机 token）访问认证助手，浏览器只调用本机后端已鉴权的 `/api/network/**` 接口。发现、关联与共享都不会绕过认证，也不会把认证助手或数据库端点暴露到局域网。

## 1. 局域网自动发现（UDP，opt-in）

- 默认关闭：`PW_AGENT_DISCOVERY_ENABLED=false`（或 `--discovery-enabled=false`）。
- 端口可配：`PW_AGENT_DISCOVERY_PORT=18445`（或 `--discovery-port=18445`，不得与 peer/control 端口冲突）。认证助手默认的 peer 端口为 `18443`、control 端口为 `18444`。
- 多网卡/特殊网络：可选 `PW_AGENT_DISCOVERY_TARGETS="host1,host2:port"`（或 `--discovery-targets=...`），显式指定广播/单播目标；留空时向每个活动 IPv4 接口的广播地址发送，并在绑定失败时退化处理。
- 发现是管理员在「网络与设备 → 局域网自动发现」中打开开关后才工作，也可在认证助手配置中静态开启。关闭后立即停止监听与广播，已缓存的发现记录按 TTL 过期；已关联设备记录保留。
- 协议（认证助手 `DiscoveryService`，仅 UDP 数据报，不经过 TCP/TLS 监听端口）：
  - 请求 `{"v": <protocolVersion>, "type": "pw-lan-discover", "nonce": <hex>}`，有大小上限与来源网段限制；
  - 已入网节点单播回应签名公告 `pw-lan-announce`，含 `nodeId / nodeCode / nodeName / role / networkId / networkName / networkFingerprint / rootUrl / advertiseUrl / certificateFingerprint / address / port / nodeCertPem / protocolVersion / ts / nonce / signature`；公告带节点证书公钥签名，接收方校验证书指纹、签名与时间窗，并丢弃未请求的 nonce 与超限数据报；
  - 公告不包含账号列表、成员信息、商品/店铺数据、密码、私钥或 token；`nodeCertPem` 只是公开证书，不是私钥。
  - 记录 TTL 默认 20 秒，每 5 秒广播一次；已关联节点在界面状态为 `ASSOCIATED`，其余为 `DISCOVERED`。
- 关联：管理员在发现列表中点击「关联设备」，按 `nodeId` 将对方公开地址与证书指纹写入本机 `associations` 记录（`store.associateDiscovered`）。**关联只是本机信任记录/地址簿，不代替入网认证，不自动同步目录，不授予任何网络或数据权限。** 现有邀请码入网（含通过发现列表选择根节点地址的 `discovery/join`）与手动地址继续兼容。
- 后端 API（均在本机 `/api/network` 下）：
  - `GET /discovery`：任何已登录用户（未初始化时用于首次设置）；已入网后要求登录。
  - `POST /discovery/config {"enabled": true|false}`：已入网时要求管理员；未初始化时允许首次设置流程。
  - `POST /discovery/scan`：已入网时要求管理员。
  - `POST /discovery/associate {"nodeId": "..."}`：要求已入网 + 管理员。
  - `POST /discovery/join {nodeId, inviteCode, nodeName}`：未初始化节点使用发现到的设备地址 + 一次性邀请码入网（沿用 invite/证书签发流程，不手动填 IP）。
  - `GET /associations`：已登录用户查看本机已关联记录。
  - 以上管理动作写入 `network_audit`（`discovery_enabled`、`discovery_disabled`、`peer_associated`、`network_joined_via_discovery`）。

### 网络现实与限制

- UDP 广播通常只在同一网段/同一广播域内可达；跨 VLAN、跨子网、路由器隔离、VPN、企业 Wi-Fi 客户端隔离都会导致发现不到设备。此时仍可通过邀请码 + 手动地址完成入网/关联。
- 回环地址（127.0.0.1）可用于同机测试，但多台真实设备需要各自的可达 `advertise-url`（`PW_AGENT_ADVERTISE_URL`，默认 `https://127.0.0.1:18443` 只适合本机）。
- Windows 防火墙可能拦截认证助手的 UDP 入站（默认 18445）以及 TCP peer 端口（默认 18443）；需要在专用/域网络配置文件放行对应端口的认证助手进程，或由部署脚本配置规则。发现失败不会阻断已有邀请/共享功能。
- 多网卡机器会向各活动接口广播；公告记录以首次通过校验的 `nodeId` 为准，同一节点从不同地址重复公告时不会覆盖既有记录（TTL 内保留最早一条）。设备时钟偏差过大（超过时间窗）会导致公告被丢弃。

## 2. 显式共享：商品 / 店铺 / 成员名片

发送端与接收端都必须已入网且已认证；目标必须是 `nodes` 中的其他已信任节点。投递走原有 mTLS `POST /peer/v1/transfers`（节点私钥签名的 manifest + 隔离收件箱），新增 `packageKind`（`PRODUCT | SHOP | MEMBER`）与对应字段。后台发件记录在 `network_transfer_out`（含 `package_kind`、状态、错误）；收到的隔离包由认证助手保存在本机数据目录。

### 2.1 店铺资料（`SHOP`）

- 发送 API：`POST /api/network/transfers/send-shops`，权限 `shop:write`；请求 `{shopIds:[...], targetNodeId, note?}`（一次最多 100 个，取自当前账号数据范围内的店铺，由后端按现有数据权限过滤/校验）。
- 传输字段（manifest `shops[]`）：`shopUid/shopKey`、`name`、`platform`、`platformShopId`、`status`、`remark`、`ownerDisplayName`、`orgName`。**不包含**微信/抖音/快手平台令牌、Cookie、appSecret、accessToken、刷新令牌或任何接入凭据；这些字段从不进入 manifest，由字段白名单在服务端构造时保证。
- 接收端：「收到的共享信息」显示店铺预览（名称、平台、平台店铺 ID、状态、归属、组织、备注），需有 `shop:write` 才能确认导入。导入在本机新建店铺元数据（不自动绑定/登录平台账号、不复制任何凭据），按 `(transfer_id, shop_key)` 幂等（`network_shop_import` 表唯一键），重复条目进入 `skipped`；源数据已删除/不可见的店铺在发送时会被拒绝或跳过，不会伪造。导入确认后隔离收件包被移除，`network_transfer_out` 保持投递记录并写审计。
- 说明：本增量只导入店铺前台资料，不导入平台授权态；接收方店铺后续仍需自行完成平台接入。

### 2.2 成员名片（`MEMBER`，只读参考）

- 发送 API：`POST /api/network/transfers/send-members`，权限 `user:read`；请求 `{memberIds:[...], targetNodeId, note?}`（一次最多 100 个，后端按当前账号可管理的成员范围校验）。
- 传输字段（manifest `members[]`）：`memberKey`、`handle`、`displayName`、`role`（角色名称字符串，如 ADMIN/MANAGER/SALES 等）、`homeNodeCode`、`homeNodeName`、`orgName`、`parentHandle`、`status`。**不包含**密码散列、盐、密码重置令牌/问题、私钥、JWT/session、登录 token、平台凭据或任何可登录秘密。
- 接收端：仅保存只读名片参考（`network_shared_member` 表，按 `(transfer_id, member_key)` 幂等），**不创建本地账号、不写 users 表、不分配角色、不授予权限、不改变登录方式**；如接收方需要该成员在本机登录，仍需走既有的跨节点账号归属/登录核验流程。重复名片进入 `skipped`。
- 导入需要 `user:read`；收件箱预览仅展示上述字段。

### 2.3 通用收件箱语义与幂等

- `GET /api/network/inbox` 返回 `packageKind`、`products[]`、`shops[]`、`members[]`（按类型仅对应数组非空）；未知类型显示为 `UNKNOWN`，界面不可导入、只能拒绝。
- `POST /api/network/inbox/{transferId}/import`：要求 `product:write` 或 `shop:write` 或 `user:read` 之一，且按包类型再次检查对应权限；每项成功导入或作为已导入重复项跳过后才确认（ack）移除隔离包；结果 `{transferId, packageKind, importedRefs[], importedTitles[], skipped[], acknowledged}`。`importedRefs` 为商品 UID 或导入记录引用，旧前端字段 `importedProductIds` 已由通用结果替代。
- `POST /api/network/inbox/{transferId}/reject`：拒绝并清除隔离包（不落业务表），需要上述任一权限。
- 发件记录 `GET /api/network/transfers/outgoing` 返回 `packageKind` 与标题列表；`packageKind` 为 `PRODUCT/SHOP/MEMBER`，非商品类型沿用 `productCount/productTitles` 字段承载条目数与标题列表以兼容现有表结构。
- 幂等与审计：同一 `transferId`/`manifestHash` 重复投递不会重复生成收件包；同一包重复导入由唯一键 `(transfer_id, shop_key)` / `(transfer_id, member_key)` 去重并跳过；商品包继续使用原有 `network_import` 唯一键；所有发送、接收、导入、拒绝、发现与关联动作均写 `network_audit`。数据库迁移在 `backend/src/main/resources/db/migration/mysql/V10__network_sharing.sql`（MySQL 8.4 语法；`postgresql/V10__network_sharing.sql` 仅为过渡期保持分支脚本对称，生产以 MySQL 为准）：给现有 `network_transfer_out` 表新增 `package_kind` 列（默认 `PRODUCT`），并新建 `network_shop_import`、`network_shared_member` 两张表（后者没有指向 `sys_user`/`sys_role` 的外键，也不含任何凭据列）。

### 2.4 前端

- 「网络与设备」新增「局域网自动发现」面板：管理员开关发现、立即扫描、查看发现设备（名称/节点码/网络/地址/最近发现/状态）并点击「关联设备」；下方显示本机已关联设备记录。只有 `ASSOCIATED` 之外的已发现设备显示关联按钮。
- 「共享信息与最近发件」区域新增「发送店铺资料」「共享成员名片」按钮（按现有权限 `shop:write` / `user:read` 禁用或隐藏不可用动作），打开 `SendShareDialog`：选择条目、选择本机已信任的其他节点、可选留言，提交后显示送达/失败/处理中状态与错误；发送成功仅表示进入对方隔离收件箱。
- 「收到的共享信息」（原「收到的商品」路由 `/inbox`）新增分类标签（全部/商品/店铺资料/成员名片）、按类型的预览与不同的确认导入文案；导入按钮按包类型权限禁用并给出所需权限提示；未知类型仅可拒绝。导入结果区展示通用结果 `importedRefs/importedTitles/skipped` 并提示成员名片不会创建账号或授予权限。

## 3. 配置速查

| 位置 | 配置 | 默认 | 说明 |
| --- | --- | --- | --- |
| 认证助手 | `PW_AGENT_DISCOVERY_ENABLED` / `--discovery-enabled` | `false` | 是否随进程启动 UDP 发现 |
| 认证助手 | `PW_AGENT_DISCOVERY_PORT` / `--discovery-port` | `18445` | UDP 发现端口（不得与 peer/control 相同） |
| 认证助手 | `PW_AGENT_DISCOVERY_TARGETS` / `--discovery-targets` | 空 | 逗号分隔 `host[:port]`，缺省自动枚举广播地址 |
| 认证助手 | `PW_AGENT_ADVERTISE_URL` / `--advertise-url` | `https://127.0.0.1:18443` | 公告与他节点访问你的地址；跨机部署需设为局域网可达地址 |
| 认证助手 | `PW_AGENT_PEER_PORT` / `--peer-port` | `18443` | mTLS peer 端口 |
| 认证助手 | `PW_AGENT_DATA_DIR` / `--data-dir` | `./auth-agent-data` | 节点证书、状态、收件箱与关联记录目录（相对路径，不写死机器路径） |
| 认证助手 | `PW_AGENT_TOKEN` / `--token` | 必填 | 本机后端↔助手回环 IPC token，至少 24 字符 |
| 后端 | `network.*`（见 `application.yml`） | 既有默认 | `agent-url`、`agent-token`、`timeout-seconds` 等不变 |

## 4. 验证记录

- 后端聚焦测试：`mvn -q -Dtest=NetworkTransferServiceTest -DfailIfNoTests=false test` → 10 tests, 0 failures/errors（覆盖商品/店铺/成员 manifest 校验、字段白名单、导入幂等、权限/数据范围、跨节点关联与拒绝、未知包类型等；使用测试 profile 的 H2，不依赖生产 MySQL）。
- 认证助手：`mvn -q -Dtest=LanAgentIntegrationTest -DfailIfNoTests=false test` → 2 tests, 0 failures/errors（既有入网/目录保护与签名投递/隔离/幂等/确认测试）。
- 前端：`vue-tsc --noEmit` 与 `vite build` 通过（复用主工作树 `node_modules` 通过 junction，未复制进 git）。
- 未验证：真实多机局域网 UDP 广播（受当前单机环境与 Windows 防火墙限制）、真实 MySQL 8.4 迁移执行（由集成负责人在 MySQL 上执行 V10）、跨机器 mTLS 投递的端到端浏览器手工回归。

## 5. 已知限制 / 合并注意

- 成员共享仅限只读名片，不做账号预置（provisioning）或密码/角色同步；跨节点登录仍依赖归属设备在线核验。若产品要求接收方直接为名片成员开户，应另行按既有账号归属流程设计与审阅，不能在本功能上放开。
- 店铺资料不含平台授权凭据，接收方需自行重新绑定平台；平台店铺 ID 的不同平台唯一性由现有店铺规则约束，导入时按 `shop_key` 去重（同一发送端同一 `shopUid`），不保证跨平台业务合并。
- 迁移文件为 `V10__network_sharing.sql`（mysql 与 postgresql 各一份）；当前基线为 V9。合并到 main 时若基线已出现 V10/V11，请按实际最新版本重命名并保持单一方言（生产为 MySQL 8.4）。
- 分支未 push、未创建发布；主工作树 `E:\DSH WorkState\Management Syetem` 未被本分支修改。
