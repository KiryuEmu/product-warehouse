#requires -Version 5.1
<#
.SYNOPSIS
  Repeatable V11 end-to-end regression test for the PostgreSQL -> MySQL migration tool.

.DESCRIPTION
  Uses an isolated PostgreSQL test database cloned read-only from the legacy database, loads
  testdata/postgres-rich-seed.sql, and drives the real migration tool against throwaway MySQL databases
  while running the official V1-V11 migrations from -MigrationsDir (normally the main repository's
  backend/src/main/resources/db/migration/mysql directory):
    1. fresh target      -> SUCCESS, 19 source tables / 93 rows, Flyway V1-V11, 2 target-only tables empty,
 2 target-only columns (network_transfer_out.package_kind, sys_user.token_version) filled with their defaults
    2. same target       -> ALREADY_MIGRATED (idempotent no-op, exit 0)
    3. tampered target   -> FAILED and refused when a target-only official table becomes non-empty;
                            existing target data is left untouched
    4. --replace-target  -> SUCCESS, replaces the tampered target and restores the clean snapshot
    5. failed copy       -> FAILED, rolls back before swap and leaves the existing target untouched
  The isolated PostgreSQL database, throwaway MySQL targets and leftover staging databases created by this
  script are dropped afterwards. The legacy database/installation and other MySQL databases are never modified.
  PostgreSQL access goes through WSL only for this test harness (psql/pg_dump); the migration tool itself needs
  no WSL. Requires: old installation .env, a MySQL admin client (mysql.exe), the migration jar and a migrations
  directory that contains V1-V11.

.EXAMPLE
  powershell -NoProfile -ExecutionPolicy Bypass -File .\test\run-v11-e2e.ps1 `
      -SourceEnv 'E:\ProductWarehouse\.env' -MysqlPasswordFile 'C:\secrets\mysql-admin-password.txt' `
      -MigrationsDir 'C:\src\Management Syetem\backend\src\main\resources\db\migration\mysql'
#>
[CmdletBinding()]
param(
    [string]$SourceEnv = 'E:\ProductWarehouse\.env',
    [string]$Jar = '',
    [Parameter(Mandatory = $true)][string]$MysqlPasswordFile,
    [Parameter(Mandatory = $true)][string]$MigrationsDir,
    [string]$MysqlHost = '127.0.0.1',
    [int]$MysqlPort = 33306,
    [string]$MysqlUser = 'pw_app',
    [string]$MysqlAdminUser = 'root',
    [string]$MysqlClient = 'E:\DSH WorkState\tools\mysql-native\mysql-8.4.11-winx64\bin\mysql.exe',
    [string]$WslDistro = 'UbuntuDev',
    [string]$TestDb = 'pw_migration_e2e_v11_test',
    [string]$TargetDb = 'pw_migration_e2e_v11_target',
    [string]$RollbackTargetDb = 'pw_migration_e2e_v11_rollback_target',
    [string]$SourceDb = 'management_system'
)

$ErrorActionPreference = 'Stop'
if (-not $Jar) { $Jar = Join-Path $PSScriptRoot '..\dist\product-warehouse-migration.jar' }
function Fail([string]$Message) { throw "E2E(V11) FAILED: $Message" }
function Assert-True($Condition, [string]$Message) { if (-not $Condition) { Fail $Message } }

foreach ($n in $TestDb, $TargetDb, $RollbackTargetDb) {
    if ($n -notmatch '^pw_migration_e2e_[a-z0-9_]+$') { Fail "refusing unsafe test database name '$n'" }
}
if ($TestDb -eq $SourceDb) { Fail 'test database must not be the source database' }
Assert-True (Test-Path -LiteralPath $SourceEnv) "source .env not found: $SourceEnv"
Assert-True (Test-Path -LiteralPath $Jar) "jar not found: $Jar (run ..\build.cmd first)"
Assert-True (Test-Path -LiteralPath $MysqlPasswordFile) "MySQL password file not found: $MysqlPasswordFile"
Assert-True (Test-Path -LiteralPath (Join-Path $MigrationsDir 'V10__network_sharing.sql')) 'MigrationsDir does not contain V10__network_sharing.sql'
Assert-True (Test-Path -LiteralPath (Join-Path $MigrationsDir 'V11__jwt_token_version.sql')) 'MigrationsDir does not contain V11__jwt_token_version.sql'
$Jar = (Resolve-Path -LiteralPath $Jar).Path
$MigrationsDir = (Resolve-Path -LiteralPath $MigrationsDir).Path
$fixture = Join-Path $PSScriptRoot '..\testdata\postgres-rich-seed.sql'
Assert-True (Test-Path -LiteralPath $fixture) "fixture not found: $fixture"
$wc = Get-Command wsl.exe -ErrorAction SilentlyContinue
Assert-True ($wc -ne $null) 'wsl.exe not found; this test harness drives psql/pg_dump through WSL'

$java = 'java'
if ($env:JAVA_HOME -and (Test-Path -LiteralPath (Join-Path $env:JAVA_HOME 'bin\java.exe'))) {
    $java = Join-Path $env:JAVA_HOME 'bin\java.exe'
} elseif (Test-Path -LiteralPath 'E:\JDK\Java 21\bin\java.exe') {
    $java = 'E:\JDK\Java 21\bin\java.exe'
}
$mysql = $MysqlClient
if (-not (Test-Path -LiteralPath $mysql)) {
    $mc = Get-Command mysql.exe -ErrorAction SilentlyContinue | Select-Object -First 1
    if ($mc) { $mysql = $mc.Source } else { $mysql = $null }
}

# Read the legacy .env in-process only; never echo these values.
$envMap = @{}
Get-Content -LiteralPath $SourceEnv | ForEach-Object {
    if ($_ -match '^\s*(?:export\s+)?([A-Za-z_][A-Za-z0-9_]*)=(.*)$') {
        $envMap[$Matches[1]] = $Matches[2].Trim().Trim('"').Trim("'")
    }
}
$pgUser = $envMap['POSTGRES_USER']; $pgPassword = $envMap['POSTGRES_PASSWORD']
$pgPort = if ($envMap['POSTGRES_PORT']) { $envMap['POSTGRES_PORT'] } else { '5432' }
$pgHost = '127.0.0.1'
if ($envMap['POSTGRES_HOST'] -and $envMap['POSTGRES_HOST'] -notin @('localhost', 'db', 'postgres')) { $pgHost = $envMap['POSTGRES_HOST'] }
Assert-True ($pgUser -and $pgPassword) 'POSTGRES_USER/POSTGRES_PASSWORD missing from source .env'
Assert-True ("$pgHost" -match '^[A-Za-z0-9_.-]+$' -and "$pgPort" -match '^\d+$' -and $pgUser -match '^[A-Za-z0-9_.-]+$') 'unexpected PostgreSQL connection fields'

$stamp = (Get-Date).ToUniversalTime().ToString('yyyyMMdd-HHmmss')
$runDir = Join-Path (Resolve-Path -LiteralPath (Split-Path $PSScriptRoot -Parent)).Path ('..\logs\verification\v11-e2e\' + $stamp)
New-Item -ItemType Directory -Force -Path $runDir | Out-Null
$runDir = (Resolve-Path -LiteralPath $runDir).Path
$tempSecretDir = Join-Path ([IO.Path]::GetTempPath()) ('pw-migration-v11-e2e-' + [Guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Force -Path $tempSecretDir | Out-Null
$tempPgPw = Join-Path $tempSecretDir 'pg-password.txt'
[IO.File]::WriteAllText($tempPgPw, $pgPassword + "`n", (New-Object Text.UTF8Encoding($false)))
$env:PGPASSWORD = $pgPassword
$env:WSLENV = 'PGPASSWORD'
$mysqlPw = (Get-Content -LiteralPath $MysqlPasswordFile -Raw).Trim()

function Invoke-Psql([string]$Database, [string[]]$PsqlArgs) {
    # Native stderr (e.g. PostgreSQL NOTICE) must not become a terminating error under EAP=Stop.
    $ErrorActionPreference = 'Continue'
    $out = & wsl.exe -d $WslDistro -u root -- psql -h $pgHost -p $pgPort -U $pgUser -d $Database -v ON_ERROR_STOP=1 -X -q @PsqlArgs 2>&1
    $code = $LASTEXITCODE
    return @{ Exit = $code; Output = (($out | ForEach-Object { "$_" }) -join "`n") }
}
function Invoke-MySql([string]$Sql) {
    $ErrorActionPreference = 'Continue'
    if (-not $mysql) { return @{ Exit = 127; Output = 'mysql client unavailable' } }
    $out = & $mysql --default-character-set=utf8mb4 -h $MysqlHost -P $MysqlPort -u $MysqlAdminUser "-p$mysqlPw" -N -B -e $Sql 2>$null
    $code = $LASTEXITCODE
    return @{ Exit = $code; Output = (($out | ForEach-Object { "$_" }) -join "`n") }
}
function Invoke-Tool([string]$TargetName, [string]$Label, [string[]]$Extra = @()) {
    $ErrorActionPreference = 'Continue'
    $dir = Join-Path $runDir $Label
    New-Item -ItemType Directory -Force -Path $dir | Out-Null
    $a = @('-Duser.language=en', '-Duser.country=US', '-Dfile.encoding=UTF-8', '-jar', $Jar,
        '--source-host', $pgHost, '--source-port', "$pgPort", '--source-db', $TestDb, '--source-user', $pgUser,
        '--source-password-file', $tempPgPw,
        '--target-host', $MysqlHost, '--target-port', "$MysqlPort", '--target-db', $TargetName, '--target-user', $MysqlUser,
        '--target-password-file', $MysqlPasswordFile, '--target-admin-user', $MysqlAdminUser,
        '--target-admin-password-file', $MysqlPasswordFile,
        '--backup-dir', (Join-Path $dir 'backup'), '--report', (Join-Path $dir 'report.json'),
        '--migrations', $MigrationsDir) + $Extra
    $out = & $java @a 2>&1
    $code = $LASTEXITCODE
    $text = (($out | ForEach-Object { "$_" }) -join "`n")
    Set-Content -LiteralPath (Join-Path $dir 'run.log') -Value $text -Encoding UTF8
    $reportPath = Join-Path $dir 'report.json'
    $report = $null
    if (Test-Path -LiteralPath $reportPath) { $report = Get-Content -LiteralPath $reportPath -Raw -Encoding UTF8 | ConvertFrom-Json }
    Write-Host ("[{0}] exit={1} status={2}" -f $Label, $code, $(if ($report) { $report.status } else { '<no report>' }))
    return @{ Exit = $code; Text = $text; Report = $report }
}
function Assert-Flyway11($Report, [string]$Label) {
    Assert-True ($Report.verification.flyway.passed -eq $true) "$Label flyway verification did not pass"
    $versions = @($Report.verification.flyway.versions | ForEach-Object { "$_" })
    $expected = @('1', '2', '3', '4', '5', '6', '7', '8', '9', '10', '11')
    Assert-True (($versions -join ',') -eq ($expected -join ',')) "$Label Flyway versions unexpected: $($versions -join ',')"
}
function Assert-TargetOnlyEmpty($Report, [string]$Label) {
    Assert-True ($Report.verification.targetOnlyTablesEmpty -eq $true) "$Label target-only tables empty flag is false"
    $names = @($Report.targetOnlyEmptyTables | ForEach-Object { "$_" })
    Assert-True ($names.Count -eq 2 -and ($names -contains 'network_shared_member') -and ($names -contains 'network_shop_import')) "$Label targetOnlyEmptyTables unexpected: $($names -join ',')"
    $extra = @($Report.verification.targetOnlyTables)
    Assert-True ($extra.Count -eq 2) "$Label verification.targetOnlyTables count is not 2"
    foreach ($e in $extra) {
        Assert-True ($e.rows -eq 0 -and $e.empty -eq $true) "$Label target-only table $($e.name) is not empty"
    }
}
function Assert-TargetOnlyColumn($Report, [string]$Label) {
    $cols = @($Report.targetOnlyColumns)
    Assert-True ($cols.Count -eq 2) "$Label targetOnlyColumns count is not 2"
    $pkg = @($cols | Where-Object { $_.table -eq 'network_transfer_out' -and $_.column -eq 'package_kind' })
    $token = @($cols | Where-Object { $_.table -eq 'sys_user' -and $_.column -eq 'token_version' })
    Assert-True ($pkg.Count -eq 1 -and $pkg[0].hasDefault -eq $true -and $pkg[0].nullable -eq $false -and $pkg[0].defaultValue -eq 'PRODUCT') "$Label package_kind target-only column metadata unexpected"
    Assert-True ($token.Count -eq 1 -and $token[0].hasDefault -eq $true -and $token[0].nullable -eq $false -and $token[0].defaultValue -eq '0') "$Label token_version target-only column metadata unexpected"
}

$failed = $null
try {
    Write-Host "E2E(V11) run directory: $runDir"
    # 1. Clean only the isolated test databases, clone legacy schema+data, load the rich fixture.
    $r = Invoke-Psql 'postgres' @('-c', "DROP DATABASE IF EXISTS $TestDb;")
    Assert-True ($r.Exit -eq 0) "drop test database failed: $($r.Output)"
    $r = Invoke-Psql 'postgres' @('-c', "CREATE DATABASE $TestDb OWNER $pgUser;")
    Assert-True ($r.Exit -eq 0) "create test database failed: $($r.Output)"
    $clone = "set -o pipefail; pg_dump -h $pgHost -p $pgPort -U $pgUser -d $SourceDb --no-owner --no-privileges | psql -h $pgHost -p $pgPort -U $pgUser -d $TestDb -q -X -v ON_ERROR_STOP=1"
    $ErrorActionPreference = 'Continue'
    $cloneOut = & wsl.exe -d $WslDistro -u root -- bash -lc $clone 2>&1
    $ErrorActionPreference = 'Stop'
    Assert-True ($LASTEXITCODE -eq 0) "clone into test database failed: $((($cloneOut | ForEach-Object { "$_" }) -join "`n"))"
    $fixtureWsl = (& wsl.exe -d $WslDistro -u root -- wslpath -a ($fixture -replace '\\', '/')).Trim()
    $r = Invoke-Psql $TestDb @('-f', $fixtureWsl)
    Assert-True ($r.Exit -eq 0) "fixture load failed: $($r.Output)"
    $r = Invoke-Psql $TestDb @('-At', '-c', "SELECT (SELECT count(*) FROM product), (SELECT count(*) FROM product_sku), (SELECT count(*) FROM sys_org), (SELECT count(*) FROM shop), (SELECT count(*) FROM product_listing);")
    Assert-True ($r.Exit -eq 0 -and $r.Output.Trim() -eq '1|3|2|2|2') "unexpected fixture counts: $($r.Output)"

    # 2. Fresh V11 migration: 19 source tables / 93 rows; 2 official new tables stay empty; target-only columns filled by default.
    $m1 = Invoke-Tool $TargetDb '01-fresh'
    Assert-True ($m1.Exit -eq 0 -and $m1.Report -and $m1.Report.status -eq 'SUCCESS') "fresh V11 migration failed: $($m1.Text)"
    Assert-True ($m1.Report.verification.passed -eq $true) 'fresh V11 migration verification did not pass'
    Assert-True (@($m1.Report.verification.tables).Count -eq 19) 'fresh V11 migration source table count is not 19'
    Assert-True ($m1.Report.verification.totalRows -eq 93) "fresh V11 migration row count is not 93: $($m1.Report.verification.totalRows)"
    Assert-True ($m1.Report.verification.rowCountsEqual -and $m1.Report.verification.checksumsEqual -and $m1.Report.verification.autoIncrementEqual -and $m1.Report.verification.foreignKeys.passed) 'one or more strict verification flags are false'
    Assert-Flyway11 $m1.Report 'fresh'
    Assert-TargetOnlyEmpty $m1.Report 'fresh'
    Assert-TargetOnlyColumn $m1.Report 'fresh'
    Assert-True ($m1.Report.verification.foreignKeys.constraintsExpected -eq 28 -and $m1.Report.verification.foreignKeys.orphanRows -eq 0) "fresh V11 foreign key check unexpected: expected=$($m1.Report.verification.foreignKeys.constraintsExpected) orphans=$($m1.Report.verification.foreignKeys.orphanRows)"
    $origTitle = (Invoke-MySql "SELECT title FROM $TargetDb.product WHERE id = 100;").Output.Trim()
    Assert-True ($origTitle.Length -gt 0) 'could not read original product title from migrated target'
    if ($mysql) {
        $q = Invoke-MySql "SELECT (SELECT COUNT(*) FROM $TargetDb.network_shared_member), (SELECT COUNT(*) FROM $TargetDb.network_shop_import), (SELECT COUNT(*) FROM $TargetDb.network_transfer_out), (SELECT COUNT(*) FROM $TargetDb.network_transfer_out WHERE package_kind = 'PRODUCT'), (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = '$TargetDb' AND TABLE_NAME = 'network_transfer_out' AND COLUMN_NAME = 'package_kind' AND COLUMN_DEFAULT = 'PRODUCT');"
        Assert-True ($q.Exit -eq 0 -and $q.Output.Trim() -eq '0	0	2	2	1') "fresh V11 MySQL target assertions failed: $($q.Output)"
    } else {
        Write-Warning 'mysql.exe not found; skipped MySQL-side target assertions'
    }

    # 3. Idempotent rerun: exit 0, ALREADY_MIGRATED, still verified including empty target-only tables.
    $m2 = Invoke-Tool $TargetDb '02-idempotent'
    Assert-True ($m2.Exit -eq 0 -and $m2.Report -and $m2.Report.status -eq 'ALREADY_MIGRATED') "idempotent V11 rerun failed: $($m2.Text)"
    Assert-True ($m2.Report.verification.passed -eq $true -and $m2.Report.verification.totalRows -eq 93) 'idempotent V11 rerun verification mismatch'
    Assert-Flyway11 $m2.Report 'idempotent'
    Assert-TargetOnlyEmpty $m2.Report 'idempotent'
    Assert-TargetOnlyColumn $m2.Report 'idempotent'

    # 4. Tamper target: non-empty target-only official table and a changed source-backed row must be refused.
    $tamper = "UPDATE $TargetDb.product SET title = 'E2E-TAMPER-TITLE' WHERE id = 100; INSERT INTO $TargetDb.network_shared_member (transfer_id, member_key, handle, display_name, imported_by, imported_at) VALUES ('e2e-tamper', 'e2e-tamper', 'e2e', 'E2E Tamper', 'e2e', NOW(6));"
    $q = Invoke-MySql $tamper
    Assert-True ($q.Exit -eq 0) "could not tamper target for refusal scenario: $($q.Output)"
    $m3 = Invoke-Tool $TargetDb '03-refuse-nonempty-extra-table'
    Assert-True ($m3.Exit -eq 1 -and $m3.Report -and $m3.Report.status -eq 'FAILED') "tampered target unexpectedly accepted: $($m3.Text)"
    Assert-True ($m3.Text -match 'Target-only official table network_shared_member is not empty') "refusal did not report the non-empty target-only table: $($m3.Text)"
    Assert-True ($m3.Report.verification.targetOnlyTablesEmpty -eq $false) 'refusal report did not record non-empty target-only table'
    $q = Invoke-MySql "SELECT (SELECT title FROM $TargetDb.product WHERE id = 100), (SELECT COUNT(*) FROM $TargetDb.network_shared_member);"
    Assert-True ($q.Exit -eq 0 -and $q.Output.Trim() -eq "E2E-TAMPER-TITLE	1") "refused run modified the existing target: $($q.Output)"

    # 5. --replace-target: rebuilds the target from the clean source snapshot, including empty new official tables.
    $m4 = Invoke-Tool $TargetDb '04-replace-target' @('--replace-target')
    Assert-True ($m4.Exit -eq 0 -and $m4.Report -and $m4.Report.status -eq 'SUCCESS') "V11 --replace-target failed: $($m4.Text)"
    Assert-True ($m4.Report.verification.passed -eq $true -and $m4.Report.verification.totalRows -eq 93 -and @($m4.Report.verification.tables).Count -eq 19) 'V11 --replace-target verification mismatch'
    Assert-True ($m4.Report.target.replacedByFlag -eq $true) 'V11 --replace-target did not record replacedByFlag'
    Assert-Flyway11 $m4.Report 'replace-target'
    Assert-TargetOnlyEmpty $m4.Report 'replace-target'
    Assert-TargetOnlyColumn $m4.Report 'replace-target'
    if ($mysql) {
        $q = Invoke-MySql "SELECT (SELECT title FROM $TargetDb.product WHERE id = 100), (SELECT COUNT(*) FROM $TargetDb.network_shared_member), (SELECT COUNT(*) FROM $TargetDb.network_shop_import), (SELECT COUNT(*) FROM $TargetDb.network_transfer_out WHERE package_kind = 'PRODUCT');"
        Assert-True ($q.Exit -eq 0 -and $q.Output.Trim() -eq "$origTitle	0	0	2") "V11 --replace-target MySQL state unexpected: $($q.Output)"
    }

    # 6. Failure before swap with V11: PG accepts usernames differing only in case; MySQL unique index is case-insensitive.
    $r = Invoke-Psql $TestDb @('-c', "INSERT INTO sys_user (id, username, password_hash, display_name, org_id, status, created_at, updated_at, parent_id) VALUES (101, 'MIG_TESTER', 'fixture', 'case collision test', 100, 'ACTIVE', '2025-01-01 00:00:00+00', '2025-01-01 00:00:00+00', 1);")
    Assert-True ($r.Exit -eq 0) "could not inject rollback scenario row: $($r.Output)"
    $m5 = Invoke-Tool $RollbackTargetDb '05-rollback'
    Assert-True ($m5.Exit -eq 1 -and $m5.Report -and $m5.Report.status -eq 'FAILED') "V11 rollback scenario unexpectedly succeeded: $($m5.Text)"
    Assert-True ($m5.Text -match "Duplicate entry 'MIG_TESTER' for key 'sys_user\.uk_sys_user_username'") 'V11 rollback failure did not hit the expected MySQL unique index'
    if ($mysql) {
        $q = Invoke-MySql "SELECT (SELECT COUNT(*) FROM information_schema.schemata WHERE schema_name = '$RollbackTargetDb'), (SELECT COUNT(*) FROM information_schema.schemata WHERE schema_name LIKE '${RollbackTargetDb}__mig_%'), (SELECT COUNT(*) FROM information_schema.schemata WHERE schema_name LIKE '${TargetDb}__mig_%'), (SELECT COUNT(*) FROM $TargetDb.product), (SELECT COUNT(*) FROM $TargetDb.network_shared_member);"
        Assert-True ($q.Exit -eq 0 -and $q.Output.Trim() -eq '0	0	0	1	0') "V11 rollback left unexpected state: $($q.Output)"
    }

    Write-Host 'E2E(V11) RESULT: PASS (fresh SUCCESS 19 source tables/93 rows/Flyway 1-11/2 empty new tables/package_kind and token_version defaults; idempotent ALREADY_MIGRATED; tampered non-empty new table refused; --replace-target restored; failed copy rolled back and preserved existing target)'
} catch {
    $failed = $_
    Write-Host "E2E(V11) RESULT: FAIL - $($_.Exception.Message)"
} finally {
    # Always clean up only the isolated test databases created above.
    try { Invoke-Psql 'postgres' @('-c', "DROP DATABASE IF EXISTS $TestDb;") | Out-Null } catch { Write-Warning "cleanup: $($_.Exception.Message)" }
    try {
        if ($mysql) {
            Invoke-MySql "DROP DATABASE IF EXISTS $TargetDb; DROP DATABASE IF EXISTS $RollbackTargetDb;" | Out-Null
            $left = Invoke-MySql "SELECT SCHEMA_NAME FROM information_schema.SCHEMATA WHERE SCHEMA_NAME LIKE '${TargetDb}__mig_%' OR SCHEMA_NAME LIKE '${RollbackTargetDb}__mig_%';"
            foreach ($name in @($left.Output -split "`r?`n")) {
                $n = "$name".Trim()
                if ($n -match '^pw_migration_e2e_v11_[a-z_]+__mig_[0-9a-f]{8}$') { Invoke-MySql "DROP DATABASE IF EXISTS $n;" | Out-Null }
            }
        }
    } catch { Write-Warning "cleanup: $($_.Exception.Message)" }
    Remove-Item -LiteralPath $tempSecretDir -Recurse -Force -ErrorAction SilentlyContinue
}

if ($failed) { exit 1 }
exit 0
