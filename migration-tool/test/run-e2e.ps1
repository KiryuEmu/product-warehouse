#requires -Version 5.1
<#
.SYNOPSIS
  Repeatable end-to-end regression test for the PostgreSQL -> MySQL migration tool.

.DESCRIPTION
  Creates an ISOLATED PostgreSQL test database `pw_migration_e2e_test` in the existing PostgreSQL cluster by
  cloning the legacy `management_system` database (read-only pg_dump), loads testdata/postgres-rich-seed.sql,
  then runs the real migration tool three times against throwaway MySQL databases on the test MySQL server:
    1. fresh target  -> SUCCESS, 19 tables / 93 rows, all verification flags true
    2. same target   -> ALREADY_MIGRATED (idempotent no-op, exit 0)
    3. fresh target with a PG-valid / MySQL-collation-colliding username -> FAILED, no target created,
       staging database removed (rollback before the atomic swap)
  The isolated PostgreSQL database and throwaway MySQL targets are dropped afterwards. The legacy database and
  any existing MySQL databases are never modified. This script drives PostgreSQL through WSL (WSLENV passes
  PGPASSWORD); the migration tool itself needs no WSL. Requires WSL distribution with psql/pg_dump (default
  UbuntuDev), a MySQL admin client (mysql.exe) for cleanup/checks, and the bundled migration jar.

.EXAMPLE
  powershell -NoProfile -ExecutionPolicy Bypass -File .\test\run-e2e.ps1 `
      -SourceEnv 'E:\ProductWarehouse\.env' -MysqlPasswordFile 'C:\secrets\mysql-admin-password.txt'
#>
[CmdletBinding()]
param(
    [string]$SourceEnv = 'E:\ProductWarehouse\.env',
    [string]$Jar = '',
    [Parameter(Mandatory = $true)][string]$MysqlPasswordFile,
    [string]$MysqlHost = '127.0.0.1',
    [int]$MysqlPort = 33306,
    [string]$MysqlUser = 'pw_app',
    [string]$MysqlAdminUser = 'root',
    [string]$MysqlClient = 'E:\DSH WorkState\tools\mysql-native\mysql-8.4.11-winx64\bin\mysql.exe',
    [string]$WslDistro = 'UbuntuDev',
    [string]$TestDb = 'pw_migration_e2e_test',
    [string]$TargetDb = 'pw_migration_e2e_target',
    [string]$RollbackTargetDb = 'pw_migration_e2e_rollback_target',
    [string]$SourceDb = 'management_system'
)

$ErrorActionPreference = 'Stop'
if (-not $Jar) { $Jar = Join-Path $PSScriptRoot '..\dist\product-warehouse-migration.jar' }
function Fail([string]$Message) { throw "E2E FAILED: $Message" }
function Assert-True($Condition, [string]$Message) { if (-not $Condition) { Fail $Message } }

foreach ($n in $TestDb, $TargetDb, $RollbackTargetDb) {
    if ($n -notmatch '^pw_migration_e2e_[a-z0-9_]+$') { Fail "refusing unsafe test database name '$n'" }
}
if ($TestDb -eq $SourceDb) { Fail 'test database must not be the source database' }
Assert-True (Test-Path -LiteralPath $SourceEnv) "source .env not found: $SourceEnv"
Assert-True (Test-Path -LiteralPath $Jar) "jar not found: $Jar (run ..\build.cmd first)"
Assert-True (Test-Path -LiteralPath $MysqlPasswordFile) "MySQL password file not found: $MysqlPasswordFile"
$Jar = (Resolve-Path -LiteralPath $Jar).Path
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
$runDir = Join-Path (Split-Path $PSScriptRoot -Parent) '..\logs\verification\e2e'
$runDir = Join-Path (Resolve-Path -LiteralPath (Split-Path $PSScriptRoot -Parent)).Path ('..\logs\verification\e2e\' + $stamp)
New-Item -ItemType Directory -Force -Path $runDir | Out-Null
$runDir = (Resolve-Path -LiteralPath $runDir).Path
$tempSecretDir = Join-Path ([IO.Path]::GetTempPath()) ('pw-migration-e2e-' + [Guid]::NewGuid().ToString('N'))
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
        '--backup-dir', (Join-Path $dir 'backup'), '--report', (Join-Path $dir 'report.json')) + $Extra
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

$failed = $null
try {
    Write-Host "E2E run directory: $runDir"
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

    # 2. Fresh migration: 19 business tables, 93 rows, strict verification passed.
    $m1 = Invoke-Tool $TargetDb '01-fresh'
    Assert-True ($m1.Exit -eq 0 -and $m1.Report -and $m1.Report.status -eq 'SUCCESS') "fresh migration failed: $($m1.Text)"
    Assert-True ($m1.Report.verification.passed -eq $true) 'fresh migration verification did not pass'
    Assert-True (@($m1.Report.verification.tables).Count -eq 19) 'fresh migration table count is not 19'
    Assert-True ($m1.Report.verification.totalRows -eq 93) "fresh migration row count is not 93: $($m1.Report.verification.totalRows)"
    Assert-True ($m1.Report.verification.rowCountsEqual -and $m1.Report.verification.checksumsEqual -and $m1.Report.verification.autoIncrementEqual -and $m1.Report.verification.foreignKeys.passed -and $m1.Report.verification.flyway.passed) 'one or more strict verification flags are false'

    # 3. Idempotent rerun: exit 0, ALREADY_MIGRATED, still verified.
    $m2 = Invoke-Tool $TargetDb '02-idempotent'
    Assert-True ($m2.Exit -eq 0 -and $m2.Report -and $m2.Report.status -eq 'ALREADY_MIGRATED') "idempotent rerun failed: $($m2.Text)"
    Assert-True ($m2.Report.verification.passed -eq $true -and $m2.Report.verification.totalRows -eq 93) 'idempotent rerun verification mismatch'

    # 4. Failure before swap: PG accepts usernames differing only in case, MySQL unique index is case-insensitive.
    $r = Invoke-Psql $TestDb @('-c', "INSERT INTO sys_user (id, username, password_hash, display_name, org_id, status, created_at, updated_at, parent_id) VALUES (101, 'MIG_TESTER', 'fixture', 'case collision test', 100, 'ACTIVE', '2025-01-01 00:00:00+00', '2025-01-01 00:00:00+00', 1);")
    Assert-True ($r.Exit -eq 0) "could not inject rollback scenario row: $($r.Output)"
    $m3 = Invoke-Tool $RollbackTargetDb '03-rollback'
    Assert-True ($m3.Exit -eq 1 -and $m3.Report -and $m3.Report.status -eq 'FAILED') "rollback scenario unexpectedly succeeded: $($m3.Text)"
    Assert-True ($m3.Text -match "Duplicate entry 'MIG_TESTER' for key 'sys_user\.uk_sys_user_username'") 'rollback failure did not hit the expected MySQL unique index'
    if ($mysql) {
        $q = Invoke-MySql "SELECT COUNT(*) FROM information_schema.schemata WHERE schema_name IN ('$RollbackTargetDb'); SELECT COUNT(*) FROM information_schema.schemata WHERE schema_name LIKE '${RollbackTargetDb}__mig_%'; SELECT COUNT(*) FROM information_schema.schemata WHERE schema_name = '$TargetDb';"
        $lines = @($q.Output -split "`r?`n" | Where-Object { $_ -match '^\d+$' })
        Assert-True ($q.Exit -eq 0 -and $lines.Count -eq 3) "MySQL cleanup-state query failed: $($q.Output)"
        Assert-True ($lines[0] -eq '0' -and $lines[1] -eq '0' -and $lines[2] -eq '1') "rollback left unexpected databases: $($q.Output)"
        # Existing migrated target must be untouched by the failed run.
        $c = Invoke-MySql "SELECT COUNT(*) FROM (SELECT 1 FROM $TargetDb.product UNION ALL SELECT 1 FROM $TargetDb.product_sku UNION ALL SELECT 1 FROM $TargetDb.sys_user UNION ALL SELECT 1 FROM $TargetDb.shop) t;"
        # product(1) + product_sku(3) + sys_user(2) + shop(2) = 8 rows in the untouched migrated target.
        Assert-True ($c.Exit -eq 0 -and $c.Output.Trim() -eq '8') "existing target changed after failed run: $($c.Output)"
    } else {
        Write-Warning 'mysql.exe not found; skipped MySQL-side rollback state assertions'
    }

    Write-Host 'E2E RESULT: PASS (fresh SUCCESS 19 tables/93 rows; idempotent ALREADY_MIGRATED; failed copy leaves no target/staging and preserves existing target)'
} catch {
    $failed = $_
    Write-Host "E2E RESULT: FAIL - $($_.Exception.Message)"
} finally {
    # Always clean up only the isolated test databases created above.
    try { Invoke-Psql 'postgres' @('-c', "DROP DATABASE IF EXISTS $TestDb;") | Out-Null } catch { Write-Warning "cleanup: $($_.Exception.Message)" }
    try { if ($mysql) { Invoke-MySql "DROP DATABASE IF EXISTS $TargetDb; DROP DATABASE IF EXISTS $RollbackTargetDb;" | Out-Null } } catch { Write-Warning "cleanup: $($_.Exception.Message)" }
    Remove-Item -LiteralPath $tempSecretDir -Recurse -Force -ErrorAction SilentlyContinue
}

if ($failed) { exit 1 }
exit 0
