# 产品仓库管理系统 旧版 PostgreSQL → MySQL 迁移工具（v0.25.3）

> **v0.25.3 当前说明（2027-01-01）**：工具随主仓同步至 0.25.3，并已对 V11 双“目标默认列”做真实 MySQL 回归。最终预构建包 `dist\product-warehouse-migration.jar` 为 **7,205,269 B**，校验值见同目录 `.sha256`；端到端脚本当前名称是 `test/run-v11-e2e.ps1`，覆盖 V10 `network_transfer_out.package_kind` 默认 `PRODUCT` 与 V11 `sys_user.token_version` 默认 `0`，以及空新表、目标篡改拒绝、`--replace-target` 恢复和失败回滚。工具仍内嵌 V1–V9；**目标为当前主仓 v0.25.3 时必须用 `--migrations` 指向含 V1–V11 的主仓 `backend\src\main\resources\db\migration\mysql` 完整目录**，不要只到 V10。下文标题/旧段落里的 v0.25.0、`run-v10-e2e.ps1` 与仅 V10 文字均为上一版历史，以本段为准。

本目录已合入主分支（原 `feature/v025-mysql-migration`，基于 `0323015`，V10 适配提交已 cherry-pick）。它是独立、可交付的 Windows 离线迁移工具 + 回归测试，不依赖 WSL/Docker 运行。

> **版本说明（重要）**：迁移工具内嵌的 MySQL Flyway 迁移保持为 `V1–V9`，与主仓 v0.25.0 的 V10（`V10__network_sharing.sql`）分开交付；主仓 v0.25.0 运行时已经包含 V10。工具本身不硬编码表结构：它用 `--migrations <目录>` 在临时库实际执行该目录下的 Flyway 迁移，再按执行后的真实 MySQL 结构迁移数据。**V10 目录已实测通过**（见第 6 节）：向 v0.25.0 的 V10 结构升级时，请务必把主仓 `backend/src/main/resources/db/migration/mysql`（含 V10 的完整目录）传给 `--migrations`；不传时使用内嵌 V1–V9，仅供 V1–V9 目标或隔离验证。

## 1. 交付物

| 路径 | 说明 |
| --- | --- |
| `migrate.cmd` / `migrate.ps1` | 运行入口（自动找 `dist` 或 `target` 下的 jar，使用 `JAVA_HOME` 的 Java 21） |
| `dist/product-warehouse-migration.jar`、`.sha256` | 预构建可执行 fat jar（离线可用） |
| `build.cmd` / `build.ps1` | 离线/在线重新构建、运行 JUnit、发布 dist 并写 SHA256 |
| `src/main/java/...` | 迁移实现（见第 5 节流程） |
| `src/test/java/...` | 8 个 JUnit 单元测试（canonical checksum、.env 解析） |
| `src/test/resources/legacy-pg/V1..V9.sql` | 旧版 PostgreSQL 结构参考 |
| `testdata/postgres-rich-seed.sql` | 覆盖全部 19 张业务表的丰富边界数据夹具（仅测试库使用） |
| `test/run-e2e.ps1` | 自动化端到端回归（克隆旧库→注入夹具→迁移→幂等→失败回滚） |
| `test/run-v11-e2e.ps1` | 当前 V11 端到端回归（需要 `--migrations` 指向含 V1–V11 的主仓 Flyway 目录；覆盖 V10/V11 目标默认列、新表保持为空、目标库篡改拒绝、`--replace-target` 与失败回滚）；原 `run-v10-e2e.ps1` 已更名升级 |
| `pom.xml` | Java 21、Flyway 11.7.2、PostgreSQL JDBC、MySQL JDBC、Jackson、JUnit 5、maven-shade |

测试夹具里的密码/凭证均为假字符串；真实密码只通过密码文件或环境变量传入，不写入仓库、日志或报告。

## 2. 前置条件

- Windows 10/11 x64；`JAVA_HOME` 指向 JDK 21（本机 `E:\JDK\Java 21`，未设置时 `migrate.ps1` 会尝试该路径）。运行工具**不需要** WSL、Docker、Maven 或网络。
- MySQL 8.4 目标实例已启动且可达；目标库名/账号/端口与 v0.25.0 运行时 `.env` 一致。工具需要有建库/删库、建表、改表、插入、查询权限的 MySQL 管理账号（推荐 root 或等价账号）；`--target-user` 是应用连接用账号（本机验证用 `pw_app` + root 管理账号也可用 root 同时作两者）。
- 旧安装（如 `E:\ProductWarehouse`）的 PostgreSQL **仍可只读访问**；旧 `.env` 至少有 `DB_URL=jdbc:postgresql://...`、`POSTGRES_USER`、`POSTGRES_PASSWORD`。若旧服务只在 WSL/Docker 中运行，迁移期间保持其运行（工具不启动/不停止任何数据库）。
- 迁移账号对 PostgreSQL `public` schema 所有业务表有 SELECT 权限（本机旧库的 `pw_admin` 超级用户即可），并能读取序列（`pg_get_serial_sequence`）。
- 磁盘：备份约为源数据文本大小（真实基线 4.7 KB / 丰富夹具 12 KB；生产按 data 目录剩余空间估算）。
- 可选：`mysql` 客户端仅用于人工抽查，工具运行不依赖它。

## 3. 停机窗口与操作步骤

**停机窗口**：备份快照 → 复制 → 校验 → 切换完成期间旧后端和所有写入方都应停止。工具读取源库使用单个 `REPEATABLE READ` 只读事务，保证备份/复制是同一快照；但若旧应用仍在写，快照之后的新写入不会进入新库。实际 71 行基线端到端约 **6.4 秒**，93 行夹具约 **5.5 秒**（不含停旧服务、启新服务与人工验收）；生产耗时尚取决于数据量与网络。建议安排短维护窗口：停旧后端 → 运行迁移 → 校验报告 → 切换并冒烟 → 保留旧库作为回滚点。

以下命令在 worktree 根目录 `E:\DSH WorkState\product-warehouse-migration` 的 PowerShell 中执行（`migrate.cmd` 内部用 `powershell.exe -NoProfile -ExecutionPolicy Bypass`，不受执行策略限制）。

### 3.1 准备密码文件（避免命令行回显）

```powershell
# 按提示输入，不写进命令历史/文档
$mysqlAdmin = Read-Host 'MySQL admin (root) password' -AsSecureString
$adminPw = [Runtime.InteropServices.Marshal]::PtrToStringBSTR([Runtime.InteropServices.Marshal]::SecureStringToBSTR($mysqlAdmin))
$tmp = Join-Path $env:TEMP 'pw-migration-secret.txt'
Set-Content -Path $tmp -Value $adminPw -NoNewline -Encoding ascii
# 若应用账号 pw_app 与管理账号密码不同，再准备一个应用密码文件；下面的示例用同一密码文件同时作为 target/admin 密码
```

也可用环境变量：`PW_MIGRATION_SOURCE_PASSWORD`、`PW_MIGRATION_TARGET_PASSWORD`、`PW_MIGRATION_TARGET_ADMIN_PASSWORD`（优先级低于密码文件）。

### 3.2 预检（不写任何库）

```powershell
.\migration-tool\migrate.cmd --help
```

确认旧库可达（只读）、旧库业务表数、目标 MySQL 端口上**目标库为空或不存在**（若是已迁移的库，重跑会走幂等校验；若含无关数据会被拒绝）。

### 3.3 停止旧后端后，执行迁移

示例为全新目标库 `product_warehouse`（请改成 v0.25.0 `.env` 中实际的 `DB_NAME`；若目标实例端口/库名不同请替换）：

```powershell
$oldEnv = 'E:\ProductWarehouse\.env'          # 只读读取，不修改
$stamp = Get-Date -Format 'yyyyMMdd-HHmmss'
$backup = "E:\DSH WorkState\product-warehouse-migration\logs\verification\prod-migrate-$stamp"
$report = "$backup\migration-report.json"

.\migration-tool\migrate.cmd `
  --source-env $oldEnv `
  --target-host 127.0.0.1 --target-port 3306 --target-db product_warehouse `
  --target-user root --target-password-file $tmp `
  --target-admin-user root --target-admin-password-file $tmp `
  --backup-dir $backup --report $report
"EXIT=$LASTEXITCODE"
```

- 旧 `.env` 中若没有明文 `POSTGRES_PASSWORD`、或密码含特殊字符解析异常，改用显式源参数：`--source-host 127.0.0.1 --source-port 25432 --source-db management_system --source-user pw_admin --source-password-file <pg密码文件>`。显式参数覆盖 `.env` 值。
- 目标已是 v0.25.0 安装时，也可用 `--target-env <新安装目录>\.env` 取 target 连接信息，再按需覆盖参数。
- 迁移到 V10 结构（v0.25.0 发布路径）：追加 `--migrations "<主仓>\backend\src\main\resources\db\migration\mysql"`。工具会用该目录执行 V1–V10；V10 新增的 2 张表与 1 个默认值列的处理方式见第 5、6 节。
- 目标库若已有数据且与源不同：工具默认**拒绝**（exit 1）并保留目标。只有明确要丢弃旧目标内容时才追加 `--replace-target`（它在临时库校验通过后才 `DROP DATABASE` 目标，见第 5、6 节）。
- 密码文件使用完删除：`Remove-Item $tmp -Force`。

### 3.4 判定成功

看退出码和报告（默认在备份目录 `migration-report.json`，也打印日志）：

```powershell
$r = Get-Content $report -Raw | ConvertFrom-Json
$r.status                                   # SUCCESS 或 ALREADY_MIGRATED
$r.verification.passed                      # True
$r.verification.rowCountsEqual              # True
$r.verification.checksumsEqual              # True
$r.verification.autoIncrementEqual          # True
$r.verification.foreignKeys.passed          # True
$r.verification.uniqueIndexes               # 36（本 schema）
$r.verification.totalRows                   # 71（基线）/ 93（夹具）；只统计源端存在的业务表
$r.verification.targetOnlyTablesEmpty       # True（V10：新增官方表必须为空）
$r.verification.targetOnlyTables             # V10：network_shared_member/network_shop_import 的 rows 均为 0
$r.targetOnlyEmptyTables                    # V10：["network_shared_member","network_shop_import"]
$r.targetOnlyColumns                        # V10：[{table:"network_transfer_out", column:"package_kind", mysqlType:"varchar(16)", defaultValue:"PRODUCT", ...}]
$r.backupDirectory; $r.backup.manifestSha256
```

`SUCCESS` 要求：临时库校验全部通过 → 原子切换 → 最终目标库再次校验全部通过；`ALREADY_MIGRATED` 表示目标已与当前源快照（含源表行、checksum、外键、Flyway、新增官方表为空）完全一致，无操作、exit 0。

### 3.5 切换与验收

1. 启动 v0.25.0 后端并指向上述 MySQL 目标；浏览器登录、商品列表、店铺/网络共享页各抽查；确认新库 `flyway_schema_history` 所有版本 `success=1`。
2. 迁移工具**不修改**旧安装、旧 `.env`、旧 PostgreSQL，也不改新 `.env`；切换是运维动作。
3. 旧安装与旧 PostgreSQL 数据卷保留到验收完成；可让旧安装停机但不要卸载/清空。

## 4. 备份、失败处理与回滚

### 4.1 备份位置与格式

每次运行在任何目标改动之前，工具先把源库快照的**全部业务表**导出到 `--backup-dir`（必须新目录/空目录；默认 `logs/migration-backups/<UTC时间戳>`，在运行目录下）：

- `manifest.json`：格式版本、源主机/端口/库/用户（不含密码）、每表文件名、行数、字节数、`fileSha256`、规范化 `contentSha256`、主键首尾值、自增列及期望下一个值、列映射（PG 类型→MySQL 类型）；文件末尾 `totals` 为合计行数/字节与 manifest 内容摘要。
- `data/<表名>.jsonl`：每行一条 JSON（列按目标 schema 列顺序，含 NULL/字符串/数字/JSON 语义/时间/二进制编码）。
- 备份是源快照的**逻辑导出**，不是自动回灌脚本；它的用途是审计、比对复核、以及源库仍完好时重新迁移。真实回滚点仍是未被修改的旧 PostgreSQL 数据卷。需要独立物理备份时，在停机窗口另行对旧 PG 数据目录/VM 做快照。

### 4.2 失败与自动回滚边界

| 阶段 | 失败时行为 |
| --- | --- |
| 读取源/结构校验/备份 | 目标库未动；临时 staging 自动删除；exit 1 |
| 复制到 staging（含唯一键冲突、类型/长度/精度溢出、连接失败） | staging InnoDB 事务回滚并删库；**已有目标库完全不变**；exit 1；备份仍保留可诊断 |
| staging 校验（行数/checksum/自增/外键/Flyway） | 同上：目标库未动，staging 自动删除 |
| `--replace-target` 删除旧目标库之后、`RENAME TABLE` 失败（极少见） | 旧 MySQL 目标已被删除，无法由工具恢复；源 PG 仍完好，可修复后重跑重建。使用该参数前请自行 `mysqldump` 旧目标库 |
| 切换后最终校验失败 | 新目标数据留在原地供排查（代码不自动删），staging 已清，旧 PG 与备份完好；按报错修复后重跑或回退旧安装 |

### 4.3 重跑/幂等

- 目标为空/不存在：全新迁移；重跑同样成功。
- 目标非空、未加 `--replace-target`：工具完整校验目标与源快照是否一致；一致 → `ALREADY_MIGRATED` exit 0，不写目标；不一致（源有新数据、目标被改、表集合不同）→ **拒绝 exit 1**，目标不被修改。源未变时重复执行是安全的。
- 需要覆盖已分叉的目标：`--replace-target`（破坏性，会删除旧 MySQL 目标库）；仅在确认要丢弃目标内容或已有外部备份时使用。
- 失败后重试：若失败在切换前，直接修复后重跑；若上次中途异常留下 `目标库名__mig_xxxxxxxx` 临时库，工具会报 “Temporary staging database already exists”，确认无迁移在跑后手动 `DROP DATABASE` 该临时库再重跑；进程锁用 `GET_LOCK`（15 秒等待）防并发。

### 4.4 切回旧版

- **尚未切到新应用、或切换后发现问题需要回退**：停 v0.25.0 后端，重新启动旧 v0.24.1 安装（其 PostgreSQL 未被迁移工具写入，仍为升级前的数据；本工具没有把 MySQL 数据回灌 PostgreSQL 的脚本）。
- 本工具不修改旧安装与旧 `.env`；若主仓 v0.25.0 安装包的启动/升级流程或后续操作可能改动旧安装或旧库，回滚步骤以主仓 lead 的运行时说明为准，回滚前不要清理旧安装或旧数据目录。
- 注意：切到 MySQL 之后在 v0.25.0 里新增/修改的数据不会自动回到 PostgreSQL；回退旧版会丢失这段增量，需评估后以旧库为只读备份导出或另行处理。

## 5. 工具做了什么（与约束差异处理）

1. **临时 staging 库**：`<目标库>__mig_<8位随机hex>`，`utf8mb4 / utf8mb4_0900_as_cs`；用内嵌 Flyway 执行 `--migrations` 指定的迁移目录（缺省为内嵌的 V1–V9；v0.25.0 应指向含 V10 的主仓目录），关闭 `clean`。若 Flyway 种子数据已插入，复制前在 staging 执行 `TRUNCATE` 清空全部源端对应的业务表（仅 staging，不触目标；V10 新增官方表若被 Flyway 写入种子数据则不清理，而是在校验前明确拒绝）。
2. **源快照**：JDBC 只读连接（`default_transaction_read_only=on`、`timezone=UTC`、`REPEATABLE READ`、`autoCommit=false`），不改源库。
3. **结构兼容校验（含 V10 增量）**：源 PostgreSQL `public` 业务表（排除 `flyway_schema_history`）必须全部存在于 MySQL 目标结构；每个源表需同名、同列名集合（源列需全部存在于目标）、同主键列及顺序，类型按映射检查（`bigint→bigint`、`integer→int/integer/bigint`、`smallint→smallint/int/tinyint`、`character varying→varchar`、`character→char/varchar`、`text→text系列`、`json/jsonb→json`、`numeric/decimal→decimal`、`timestamp (with/without tz)→datetime/timestamp`、`boolean→tinyint/bit`、`bytea→blob/varbinary系列`、`date→date`、`time→time`、`double precision→double`、`real→float/double`、`uuid→char/varchar`）。对目标多出的官方表（V10 的 `network_shared_member`、`network_shop_import`）：不复制、不计入行数/checksum，但必须是空表，staging 校验前、最终校验与幂等复验都会检查。对目标多出的列（V10 的 `network_transfer_out.package_kind VARCHAR(16) NOT NULL DEFAULT 'PRODUCT'`）：若可空、有 DEFAULT 或为生成列，则从备份/复制/校验列中排除，由 MySQL 在 `INSERT` 时为旧行填入默认值/NULL/生成值，并记录到报告；若是 NOT NULL 且无默认值/生成表达式则明确拒绝。源列可空而目标 NOT NULL、字符长度/数值精度更窄只告警，复制时由 MySQL 严格模式拒绝问题行（不静默截断/舍入）。目标结构缺少任一源业务表仍导致 `Schema mismatch` 明确失败。
4. **备份**：见 4.1；带每表规范化 checksum（源端/备份端同算法）。
5. **复制**：按表顺序（父表先）`INSERT` 源表与目标表共享的全部列（目标新增列不写入，由 MySQL 填默认值/NULL/生成值），保留原始自增 ID、外键值、主键；staging 单事务 + 批量 500；时间从 UTC 转为 `DATETIME(6)`，JSON 解析并规范化后写入 `JSON` 列，boolean→tinyint，bytea→blob（Base64 入参），DECIMAL 按精确十进制写入，NULL 保持 NULL。
6. **自增**：读取 PostgreSQL `MAX(id)+1` 与序列 `last_value/is_called` 的较大值，对 staging 设置 `AUTO_INCREMENT`；再核对 `information_schema.tables.auto_increment` 与期望一致。
7. **校验**（staging、最终目标各一次；幂等复验一次）：对源端存在的业务表检查每表行数；每表共享列的规范化内容 checksum（源 PG 与 MySQL 用同一算法：按主键排序；PG 文本排序 `COLLATE "C"`、MySQL 文本主键 `CAST AS BINARY`；数字精确表示；JSON 键排序/数值规范化但区分 string/number/bool/null；时间统一 UTC 微秒；NULL 与空串区分；目标新增默认值列不参与 checksum）；AUTO_INCREMENT 值；外键约束数量与孤儿行（MySQL 全库，含 V10 新增外键，`LEFT JOIN ... IS NULL`）；`flyway_schema_history` 版本全部成功且与 staging 一致；核对 MySQL 目标表集合等于 staging；并对每个目标独有的官方表统计行数，要求为 0（`targetOnlyTablesEmpty`、`verification.targetOnlyTables`）。
8. **切换**：仅在 staging 全部校验通过后，`RENAME TABLE` 一次性移动全部表（含 `flyway_schema_history` 及 V10 新增官方表）到目标库，随后复验最终库（含新增官方表为空）。旧 PG 全程只读。

## 6. 实测结果与证据（本机，2026-12-31）

环境：旧安装 `E:\ProductWarehouse` 的 PostgreSQL **16.16**（127.0.0.1:25432，库 `management_system`，基线仅 71 行种子数据）；临时目标 MySQL **8.4.11**（127.0.0.1:33306，数据目录与随机密码在 worktree 外的 `E:\DSH WorkState\tools\mysql-mig-test-33306`，未触碰主仓/lead 的 33307/8081/5174）。证据在 worktree `logs/verification/`（gitignored）：

- `real-migration/`：真实旧库 → 目标 `pw_upgrade_verify`：exit 0 `SUCCESS`，19 业务表 + `flyway_schema_history` = 20 表，**71 行**，Flyway **V1–V9**，外键 **27**、孤儿 **0**，唯一索引 **36**，自增全部一致；备份 19 表/71 行/4689 字节，manifest sha256 `ffd4dd91…e01a93`，耗时 12:31:23.609→12:31:30.010 UTC（约 6.4s）。第二次重跑 `ALREADY_MIGRATED` exit 0，71 行与校验值均一致；人工篡改目标后第三次未加 `--replace-target` 运行被拒绝 exit 1、目标数据保留、staging 清除。
- `rich-migration/`：将旧库完整克隆到独立测试 PG 库 `pw_migration_e2e_test`（不写旧库；测试后已删除），注入 `testdata/postgres-rich-seed.sql`（19 表全部有数据，ID 100/101 段、中文/emoji/引号/反斜杠/换行、嵌套 JSONB、`numeric(12,2)` 极值、微秒时间与混合时区偏移、NULL、额外店铺/子组织等）：
  - 第 1 次迁移 `pw_upgrade_rich`：exit 0 `SUCCESS`，19 表 **93 行**，全项校验通过，备份 12076 字节；备份目录 `backup-run1/`（`manifest.json` + `data/*.jsonl`）。抽查确认商品名/JSON/金额/时间 UTC/自增/附件元数据（凭证密文列、网络共享相关表）等均按预期保存。
  - 第 2 次未改源未加 `--replace-target`：exit 0 `ALREADY_MIGRATED`，93 行、校验通过、`autoIncrementChecked=false`（无改动）。
  - 第 3 次先人为篡改目标（改标题、插入 id=999），加 `--replace-target` 重跑：exit 0 `SUCCESS`，旧目标被丢弃后由 staging 原子重建，篡改内容消失、自增一致（`backup-run3-replace-target/`、`replace-target-check.txt`）。
  - 第 4 次故障演练：在测试 PG 插入 `sys_user` id=101、用户名 `MIG_TESTER`（与已有 `mig_tester` 仅大小写不同；PG 唯一索引允许，MySQL `utf8mb4_0900_ai_ci` 唯一索引 `uk_sys_user_username` 冲突）：exit 1 `FAILED`，报错 `Copy failed for table sys_user near primary key 101 (3 rows processed): Duplicate entry 'MIG_TESTER' for key 'sys_user.uk_sys_user_username'`；目标 `pw_upgrade_failtest` 与 staging 均不存在，已有 `pw_upgrade_rich` 完好（92→目标未变），测试 PG 库随后删除、旧库仍为原始 0 商品/0 店铺/1 用户（`backup-run4-rollback-failure/`、`rollback-state-check.txt`）。
- **V10 迁移（`--migrations` 指向主仓含 V10 的目录，2026-12-31 20:44 CST）**：`test/run-v10-e2e.ps1` 使用隔离的测试 PG 库（从旧库克隆后注入 93 行夹具，测试结束删除）和一次性 MySQL 目标库，针对最终 jar 运行主仓 V1–V10，**全部 PASS**；证据在 `logs/verification/v10-e2e/20261231-124421/`、`logs/verification/v10-e2e-run.log`（最终 jar SHA-256 `15b4b304c9cdf20e3034f1b8dbdadb58cd397112f2616625460f61ca74d11f08`，7,204,089 字节；JUnit 8 tests / 0 failure）。合入主仓后的独立回归另见 `logs/verification/v025-migration-v10-e2e-main.log`。
  - 全新迁移 `01-fresh`：exit 0 `SUCCESS`；源端 19 张业务表 / **93 行**；Flyway 执行 **V1–V10**（10 个迁移），目标库共 **22 张表**（19 源表 + V10 新增 `network_shared_member`、`network_shop_import` + `flyway_schema_history`）；行数相等、checksum 相等、自增全部一致（checked=true）、外键 **28** 约束 / **0** 孤儿、唯一索引 **36**；`targetOnlyTablesEmpty=true`，2 张新增官方表行数均为 0；`targetOnlyColumns` 仅 `network_transfer_out.package_kind varchar(16) NOT NULL DEFAULT 'PRODUCT'`，2 行 `network_transfer_out` 的 `package_kind` 均为 `PRODUCT`；备份 19 表 / 93 行 / 12076 字节，manifest SHA256 `7b281495417f15571562b9f4d94a7718f18580acd9b84a52d1b544954fba7ab0`；控制台记录 `[SCHEMA] source/target compatibility check passed for 19 source business tables; warnings=0`。
  - 幂等重跑 `02-idempotent`：exit 0 `ALREADY_MIGRATED`；仍为 93 行、19 表，checksum/外键/Flyway V1–V10/新增表为空全部通过，`autoIncrementChecked=false`（无改动）。
  - 篡改目标被拒绝 `03-refuse-nonempty-extra-table`：把目标 `product.id=100` 标题改为 `E2E-TAMPER-TITLE` 并向 `network_shared_member` 插入 1 行后，不带 `--replace-target` 重跑：exit 1 `FAILED`，错误含 `Content checksum mismatch for product...` 与 `Target-only official table network_shared_member is not empty in pw_migration_e2e_v10_target: rows=1 (it must stay empty)`；报告 `verification.targetOnlyTablesEmpty=false`、`targetOnlyTables` 显示该表 `rows=1`；目标仍保留篡改后的标题与那 1 行（未被修改），staging 已清理。
  - `04-replace-target`：对上述被篡改目标显式加 `--replace-target`：exit 0 `SUCCESS`，`target.replacedByFlag=true`，重新得到 19 表 / 93 行、全部校验通过、2 张新增表均 0 行、商品标题恢复原值、`network_transfer_out.package_kind='PRODUCT'` 仍为 2 行。
  - 失败回滚 `05-rollback`：向测试 PG 的 `sys_user` 插入 `id=101, username='MIG_TESTER'` 触发 MySQL 大小写不敏感唯一键冲突：exit 1 `FAILED`，错误 `Copy failed for table sys_user near primary key 101 (3 rows processed): Duplicate entry 'MIG_TESTER' for key 'sys_user.uk_sys_user_username'`；回滚目标库与 staging 均不存在（information_schema 计数 0），已有 V10 目标仍完好（product=1、network_shared_member=0），没有残留 staging 库；测试 PG 库与临时目标库随后清理。
  - 对最终 jar 的 V1–V9 回归 `test/run-e2e.ps1` 也再次 **PASS**（`logs/verification/v1-v9-regression-after-v10.log`、`e2e/20261231-124452/`）：全新 19 表/93 行、幂等 `ALREADY_MIGRATED`、失败回滚，确认 V10 兼容改动未破坏原路径。
- 最终 jar：`dist/product-warehouse-migration.jar` SHA256 `15b4b304c9cdf20e3034f1b8dbdadb58cd397112f2616625460f61ca74d11f08`（7204089 字节）；`build.cmd -Maven <mvn> -Offline`（含 JUnit）`BUILD SUCCESS`：**8 tests，0 failures，0 errors**；证据 `logs/verification/v10-build.log`，另单独运行 Maven `test` 通过（`logs/verification/v10-mvn-test.log`）。
- 自动化回归 `test/run-e2e.ps1` / `test/run-v10-e2e.ps1` 自身需要 WSL PostgreSQL 客户端（仅测试脚本用 `psql`/`pg_dump` 克隆旧库副本）和一台测试 MySQL（用 `-MysqlPasswordFile` 指定测试实例 root 密码；参数见脚本头注释），仅用于开发回归，不是交付给运维的运行依赖。迁移工具本身运行时不依赖 WSL/Docker。

## 7. 限制与未解决风险

1. **排序规则导致唯一键冲突**：MySQL schema 中文本列使用 `utf8mb4_0900_ai_ci`（大小写/重音不敏感），PostgreSQL 唯一约束默认区分大小写。源库若存在仅大小写/重音不同的用户名、店铺名、handle 等唯一键值，迁移会在复制阶段失败并安全回滚（已实测）。处理：迁移前在新旧库核出重复并在源端人工改名/合并（本工具不自动改写业务数据）；或由后端评审调整 schema 排序规则（超出本工具范围）。
2. **结构兼容边界**：源 PG `public` 中任何未出现在目标 MySQL schema 的业务表（历史遗留/手工表）都会导致 `Schema mismatch` 拒绝；需归档到其他 schema 或纳入经评审的新迁移。目标多出的表按“后续官方迁移新增表”处理，仅在其为空时接受（不额外验证它是否真由官方 Flyway 创建；含业务数据则拒绝）。目标多出的列仅在可空、有默认值或为生成列时接受并由 MySQL 为旧行填值，NOT NULL 且无默认值/生成表达式会拒绝；列名不同、主键定义不同同样拒绝。工具只比较列集合与主键，不逐项比对可空性/默认值/索引定义（新增列的可填值能力除外），只对长度/精度变窄告警；不逐行核对新增默认值列的实际取值（依赖 MySQL 对省略列的默认值/生成语义）。
3. **类型覆盖**：真实 v0.25 schema 未含 boolean/bytea/date 列；这些映射已实现但本分支只在代码/JUnit 层覆盖，未在真实表上跑通端到端。极宽数值超出 MySQL `DECIMAL` 精度、超长文本/二进制会由严格模式报错回滚而不是截断。
4. **时间与业务语义**：所有 `timestamptz` 转为 UTC `datetime(6)` 存储（原时区偏移信息丢失，显示时区由应用决定）；`timestamptz` 以外的无时区 timestamp 也统一按 UTC 写出，需与后端约定一致（实测抽查正确）。JSON 以语义规范化比较（键顺序、数值写法差异不算变更），不保证原始文本字节级一致。generated/trigger/序列对象不迁移，只重置自增初值；不迁移 PG 扩展、视图、函数、权限角色等。
5. **备份不是自动恢复脚本**：只读导出 JSONL/manifest；回滚依赖保留旧 PostgreSQL 与旧安装。切换后新写入 MySQL 的数据不会回到 PG，需要业务侧另行处理。
6. **版本边界与 V10**：主仓运行时的 v0.25.0 已包含 V10；迁移工具内嵌 V1–V9，迁移 v0.25.0 的 V10 库必须通过 `--migrations` 指向含 V10 的主仓目录。本次已用主仓 V1–V10 目录在“旧库克隆 + 93 行夹具”上实测通过（新增表保持空、新增默认值列由 MySQL 填 `PRODUCT`、28 个外键、幂等/替换/失败回滚）；尚未在真实生产数据体量或真实生产旧库全量副本上演练，正式升级前建议做一次生产备份副本预演。未来若官方迁移新增 NOT NULL 无默认值列、修改旧列类型/主键，或向新增表写入种子数据，工具会明确拒绝，需要人工制定数据回填/结构适配方案，不在当前自动迁移范围内。
7. **停机与并发**：工具不负责停写；快照隔离保证一致性但应用若持续写入则迁移期间新数据不会同步。不要并发运行同一目标的迁移（有 `GET_LOCK`，15 秒等待）。
8. **性能**：逐表 `INSERT` 批量 500，适合当前小体量（不足百行）；大数据量（百万行）未做性能验证，可能需更长时间窗口。运行 jar 不显式限制堆内存，默认 JDK 21 即可；`build.ps1` 中的低内存参数只影响本机构建。

## 8. 可选：MySQL → MySQL 同版本整库搬迁（非本任务主路径，未自动化验证）

若目标机不想运行旧安装、只想把已经跑起来的 v0.25.0 MySQL 数据搬到另一台 MySQL 8.4（同 schema 版本），可在源 MySQL 停写后用官方客户端整库逻辑备份再导入空库，保持 ID/外键/JSON/时间/二进制不变：

```powershell
mysqldump --host 127.0.0.1 --port 3306 --user root --password `
  --single-transaction --routines --triggers --events --hex-blob --set-gtid-purged=OFF `
  --databases product_warehouse --result-file=product_warehouse-full.sql
# 目标 MySQL 上创建空库后导入（不要先让新版本 Flyway 改 schema）
mysql --host <新主机> --port 3306 --user root --password --default-character-set=utf8mb4 product_warehouse < product_warehouse-full.sql
```

导入后用 `SELECT version, success FROM flyway_schema_history;`、各表行数、`CHECK TABLE` 与页面登录验收。注意目标必须是同版本 schema/字符集设置；若新版本有额外迁移，保持 dump 内的 `flyway_schema_history` 一致后再由新后端跑增量。该路径依赖本机 MySQL 客户端工具，未包含在本分支的 JUnit/E2E 证据中；旧 PG 升级迁移请用第 3 节工具。

## 9. 本地构建与回归（开发者）

```powershell
# 离线构建（有本地 Maven 仓库缓存时）；首次或缺依赖去掉 -Offline
.\migration-tool\build.cmd -Maven 'D:\dev-tools\apache-maven-3.9.16\bin\mvn.cmd' -Offline
# 仅跑单元测试
cd migration-tool; & 'D:\dev-tools\apache-maven-3.9.16\bin\mvn.cmd' -o -B test
# 端到端回归（会通过 WSL 在旧 PG 集群创建/删除隔离测试库 pw_migration_e2e_test，并清理自己的测试 MySQL 库；不改旧库 management_system）
.\migration-tool\test\run-e2e.ps1 -SourceEnv 'E:\ProductWarehouse\.env' -MysqlPasswordFile '<测试MySQL root密码文件>' -MysqlPort 33306
# V10 端到端回归（创建/清理独立测试 PG 库 pw_migration_e2e_v10_test 与一次性 MySQL 目标库；需要主仓含 V10 的 Flyway 目录）
.\migration-tool\test\run-v10-e2e.ps1 -SourceEnv 'E:\ProductWarehouse\.env' -MysqlPasswordFile '<测试MySQL root密码文件>' -MysqlPort 33306 `
  -MigrationsDir '<主仓>\backend\src\main\resources\db\migration\mysql'
```

E2E 默认使用本机 `E:\DSH WorkState\tools\mysql-native\mysql-8.4.11-winx64\bin\mysql.exe`、WSL 发行版 `UbuntuDev` 的 `psql`；换机器时用参数覆盖。日志与报告在 `logs/verification/`（gitignored，不随提交分发）。
