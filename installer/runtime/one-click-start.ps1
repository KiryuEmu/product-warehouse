#requires -Version 5.1
# Product Warehouse installed runtime v0.25.2.
# Fully native Windows: bundled Java, Node and the official portable MySQL 8.4.
# No administrator rights, Windows optional features, WSL, Docker or Redis.
param(
    [switch]$NoBrowser,
    [switch]$Stop,
    [switch]$NoPause,
    [switch]$Status,
    [switch]$Uninstall,
    [switch]$PurgeData
)
$ErrorActionPreference = 'Stop'
$projectDir = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..'))
$appDir = Join-Path $projectDir 'app'
$frontendDist = Join-Path $projectDir 'frontend\dist'
$serverDir = Join-Path $projectDir 'server'
$runtimeDir = Join-Path $projectDir 'runtime'
$javaExe = Join-Path $runtimeDir 'jre\bin\java.exe'
$nodeExe = Join-Path $runtimeDir 'node\node.exe'
$mysqlBase = Join-Path $runtimeDir 'mysql'
$mysqldExe = Join-Path $mysqlBase 'bin\mysqld.exe'
$mysqlExe = Join-Path $mysqlBase 'bin\mysql.exe'
$mysqladminExe = Join-Path $mysqlBase 'bin\mysqladmin.exe'
$envFile = Join-Path $projectDir '.env'
$dataDir = Join-Path $projectDir 'data'
$runDir = Join-Path $dataDir 'run'
$logDir = Join-Path $projectDir 'logs'
$mysqlData = Join-Path $dataDir 'mysql'
$mysqlTmp = Join-Path $dataDir 'tmp'
$script:launcherLog = Join-Path $logDir 'launcher.log'
$script:dbPort = 33306
$script:backendPort = 8080
$script:frontendPort = 5173
$runtimeConfigScript = Join-Path $PSScriptRoot 'runtime-config.ps1'
if (-not (Test-Path -LiteralPath $runtimeConfigScript -PathType Leaf)) { throw 'Runtime configuration helper is missing. Please reinstall.' }
. $runtimeConfigScript

function Write-RuntimeLog {
    param([string]$Message, [string]$Level = 'INFO')
    $line = ('{0} [{1}] {2}' -f (Get-Date -Format 'yyyy-MM-dd HH:mm:ss'), $Level, $Message)
    try {
        if (-not (Test-Path -LiteralPath $logDir)) { New-Item -ItemType Directory -Path $logDir -Force | Out-Null }
        Add-Content -LiteralPath $script:launcherLog -Value $line -Encoding UTF8
    } catch { }
    Write-Host $line
}

function Update-SessionPath {
    # Docker is no longer needed. Keep machine/user PATH merely so Windows tools
    # inherited by older shells behave normally for the launched child processes.
    $machinePath = [Environment]::GetEnvironmentVariable('Path', 'Machine')
    $userPath = [Environment]::GetEnvironmentVariable('Path', 'User')
    $env:Path = "$machinePath;$userPath"
}

function Initialize-EnvFile {
    if (-not (Test-Path -LiteralPath $envFile)) {
        Write-RuntimeLog 'First start: generating a private MySQL configuration and random keys.'
        $dbPassword = New-RuntimeSecret -ByteCount 24
        $dbAdminPassword = New-RuntimeSecret -ByteCount 24
        $jwtSecret = New-RuntimeSecret -ByteCount 48
        $credentialKey = New-RuntimeSecret -ByteCount 32
        $lines = @(
            '# Product Warehouse installed edition - generated once, preserved by upgrades.',
            '# Keep this file private. Occupied ports are reassigned automatically and recorded here.',
            'DB_NAME=product_warehouse',
            'DB_USERNAME=pw_admin',
            ("DB_PASSWORD=$dbPassword"),
            ("DB_ADMIN_PASSWORD=$dbAdminPassword"),
            'DB_PORT=33306',
            'DB_URL=jdbc:mysql://127.0.0.1:33306/product_warehouse?useUnicode=true&characterEncoding=utf8&serverTimezone=UTC&allowPublicKeyRetrieval=true&useSSL=false',
            ("APP_JWT_SECRET=$jwtSecret"),
            ("APP_WECHAT_CREDENTIAL_KEY=$credentialKey"),
            'APP_CORS_ALLOWED_ORIGINS=http://127.0.0.1:5173,http://localhost:5173',
            'SERVER_PORT=8080',
            'FRONTEND_PORT=5173',
            'FRONTEND_HOST=127.0.0.1',
            'SPRING_PROFILES_ACTIVE=dev',
            'APP_SEED_DEMO=true',
            'APP_PLATFORM_MOCK=true',
            'APP_PUBLISH_WORKER_ENABLED=true',
            'APP_PUBLISH_POLL_MS=2000',
            'APP_PUBLISH_INITIAL_DELAY_MS=2000',
            'APP_PUBLISH_MAX_ATTEMPTS=3',
            'APP_PUBLISH_RETRY_BACKOFF_SECONDS=5',
            'APP_PUBLISH_DAILY_LIMIT=100',
            'APP_HOT_TIMEOUT_SECONDS=8',
            'APP_HOT_MAX_REDIRECTS=3',
            'APP_HOT_MAX_RESPONSE_BYTES=2097152',
            'APP_HOT_ALLOW_PRIVATE_HOSTS=false',
            'APP_GOODS_DOWNLOAD_ENABLED=true',
            'APP_WECHAT_CAPTURE_ENABLED=true',
            'APP_WECHAT_TIMEOUT_SECONDS=10',
            'APP_WECHAT_API_BASE_URL=https://api.weixin.qq.com',
            'APP_WECHAT_STABLE_TOKEN_URL=https://api.weixin.qq.com/cgi-bin/stable_token',
            'APP_NETWORK_ENABLED=false'
        )
        [IO.File]::WriteAllLines($envFile, $lines, (New-Object System.Text.UTF8Encoding($false)))
        return
    }
    $map = Get-RuntimeEnvMap -Path $envFile
    $legacy = (-not $map.ContainsKey('DB_ADMIN_PASSWORD')) -or (-not $map.ContainsKey('DB_NAME')) -or ([string]$map['DB_URL'] -notmatch '^jdbc:mysql://')
    if ($legacy) {
        $backupDir = Join-Path $dataDir 'backup'
        if (-not (Test-Path -LiteralPath $backupDir)) { New-Item -ItemType Directory -Path $backupDir -Force | Out-Null }
        $backup = Join-Path $backupDir ('env-pre-mysql-' + (Get-Date -Format 'yyyyMMdd-HHmmss') + '.bak')
        Copy-Item -LiteralPath $envFile -Destination $backup -Force
        Write-RuntimeLog ("Found a pre-MySQL environment; original configuration saved to {0}. A new native MySQL account is generated. Old database files are never deleted automatically." -f $backup) 'WARN'
        $fresh = @{
            DB_NAME = 'product_warehouse'
            DB_USERNAME = 'pw_admin'
            DB_PASSWORD = New-RuntimeSecret -ByteCount 24
            DB_ADMIN_PASSWORD = New-RuntimeSecret -ByteCount 24
            DB_PORT = '33306'
            DB_URL = 'jdbc:mysql://127.0.0.1:33306/product_warehouse?useUnicode=true&characterEncoding=utf8&serverTimezone=UTC&allowPublicKeyRetrieval=true&useSSL=false'
        }
        foreach ($pair in @(@('APP_JWT_SECRET', 48), @('APP_WECHAT_CREDENTIAL_KEY', 32))) {
            if (-not $map.ContainsKey($pair[0]) -or [string]::IsNullOrWhiteSpace([string]$map[$pair[0]])) { $fresh[$pair[0]] = New-RuntimeSecret -ByteCount $pair[1] }
        }
        foreach ($key in @('SERVER_PORT', 'FRONTEND_PORT', 'FRONTEND_HOST', 'APP_CORS_ALLOWED_ORIGINS')) {
            if (-not $map.ContainsKey($key) -or [string]::IsNullOrWhiteSpace([string]$map[$key])) {
                if ($key -eq 'SERVER_PORT') { $fresh[$key] = '8080' }
                elseif ($key -eq 'FRONTEND_PORT') { $fresh[$key] = '5173' }
                elseif ($key -eq 'FRONTEND_HOST') { $fresh[$key] = '127.0.0.1' }
                else { $fresh[$key] = 'http://127.0.0.1:5173,http://localhost:5173' }
            }
        }
        Set-RuntimeEnvValues -Path $envFile -Values $fresh
    }
}

function Import-RuntimeEnv {
    foreach ($line in [IO.File]::ReadAllLines($envFile, [Text.Encoding]::UTF8)) {
        $trimmed = $line.Trim()
        if (-not $trimmed -or $trimmed.StartsWith('#')) { continue }
        $eq = $trimmed.IndexOf('=')
        if ($eq -lt 1) { continue }
        $key = $trimmed.Substring(0, $eq).Trim()
        $value = $trimmed.Substring($eq + 1).Trim()
        if ($value.Length -ge 2 -and (($value.StartsWith('"') -and $value.EndsWith('"')) -or ($value.StartsWith("'") -and $value.EndsWith("'")))) {
            $value = $value.Substring(1, $value.Length - 2)
        }
        [Environment]::SetEnvironmentVariable($key, $value, 'Process')
    }
    $script:dbPort = ConvertTo-RuntimePortValue -Value $env:DB_PORT -Default 33306
    $script:backendPort = ConvertTo-RuntimePortValue -Value $env:SERVER_PORT -Default 8080
    $script:frontendPort = ConvertTo-RuntimePortValue -Value $env:FRONTEND_PORT -Default 5173
    $env:APP_MEDIA_STORAGE_DIR = Join-Path $dataDir 'uploads'
    $env:APP_GOODS_STORAGE_DIR = Join-Path $dataDir 'Goods'
    $env:APP_FRONTEND_DIST = $frontendDist
}

function Test-PortOpen {
    param([int]$Port)
    $client = New-Object System.Net.Sockets.TcpClient
    try {
        $pending = $client.BeginConnect('127.0.0.1', $Port, $null, $null)
        if (-not $pending.AsyncWaitHandle.WaitOne(250)) { return $false }
        $client.EndConnect($pending)
        return $true
    } catch { return $false } finally { $client.Close() }
}

function Read-RecordedPid {
    param([string]$Name, [string]$Pattern, [string]$ExpectedName = '')
    $pidFile = Join-Path $runDir ($Name + '.pid')
    if (-not (Test-Path -LiteralPath $pidFile)) { return 0 }
    $raw = (Get-Content -LiteralPath $pidFile -ErrorAction SilentlyContinue | Select-Object -First 1)
    $processId = 0
    if (-not [int]::TryParse([string]$raw, [ref]$processId) -or $processId -le 0) {
        Remove-Item -LiteralPath $pidFile -Force -ErrorAction SilentlyContinue
        return 0
    }
    $process = Get-Process -Id $processId -ErrorAction SilentlyContinue
    if (-not $process -or $process.HasExited) {
        Remove-Item -LiteralPath $pidFile -Force -ErrorAction SilentlyContinue
        return 0
    }
    if (-not $ExpectedName) {
        if ($Pattern -match 'product-warehouse-backend') { $ExpectedName = 'java' }
        elseif ($Pattern -match 'frontend-server') { $ExpectedName = 'node' }
    }
    try {
        $cim = Get-CimInstance -ClassName Win32_Process -Filter ("ProcessId = {0}" -f $processId) -ErrorAction Stop
        if ($cim.CommandLine) {
            if ($cim.CommandLine -match $Pattern) { return $processId }
            Remove-Item -LiteralPath $pidFile -Force -ErrorAction SilentlyContinue
            return 0
        }
    } catch { }
    if ($ExpectedName -and $process.ProcessName -ieq $ExpectedName) { return $processId }
    Remove-Item -LiteralPath $pidFile -Force -ErrorAction SilentlyContinue
    return 0
}

function Stop-RecordedService {
    param([string]$Name, [string]$Pattern, [string]$ExpectedName = '')
    $processId = Read-RecordedPid -Name $Name -Pattern $Pattern -ExpectedName $ExpectedName
    $pidFile = Join-Path $runDir ($Name + '.pid')
    if ($processId -le 0) { return $true }
    $killExit = -1
    try {
        $killer = Start-Process -FilePath (Join-Path $env:WINDIR 'System32\taskkill.exe') -ArgumentList @('/PID', [string]$processId, '/T', '/F') -WindowStyle Hidden -PassThru -Wait
        $killExit = $killer.ExitCode
    } catch { Write-RuntimeLog ("Could not invoke taskkill for {0}: {1}" -f $Name, $_.Exception.Message) 'WARN' }
    $deadline = (Get-Date).AddSeconds(8)
    while ((Get-Date) -lt $deadline -and (Get-Process -Id $processId -ErrorAction SilentlyContinue)) { Start-Sleep -Milliseconds 250 }
    if (Get-Process -Id $processId -ErrorAction SilentlyContinue) {
        Write-RuntimeLog ("Could not stop {0} process {1} (taskkill exit {2}); PID file kept for retry." -f $Name, $processId, $killExit) 'ERROR'
        return $false
    }
    Write-RuntimeLog ("Stopped {0} process {1}." -f $Name, $processId)
    Remove-Item -LiteralPath $pidFile -Force -ErrorAction SilentlyContinue
    return $true
}

function Stop-RuntimeProcesses {
    $frontendStopped = Stop-RecordedService -Name 'frontend' -Pattern 'frontend-server\.mjs'
    $backendStopped = Stop-RecordedService -Name 'backend' -Pattern 'product-warehouse-backend-.*\.jar'
    return ($frontendStopped -and $backendStopped)
}

function Invoke-HttpProbe {
    param([string]$Url, [int]$TimeoutSeconds = 3)
    $old = $ErrorActionPreference
    $ErrorActionPreference = 'Stop'
    try {
        $response = Invoke-WebRequest -Uri $Url -UseBasicParsing -TimeoutSec $TimeoutSeconds
        $text = $response.Content
        if ($text -is [byte[]]) { $text = [Text.Encoding]::UTF8.GetString($text) }
        return @{ Ok = $true; Status = [int]$response.StatusCode; Content = [string]$text }
    } catch { return @{ Ok = $false; Status = 0; Content = '' } } finally { $ErrorActionPreference = $old }
}

function Test-RuntimeReady {
    param([string]$Version)
    $health = Invoke-HttpProbe ("http://127.0.0.1:{0}/actuator/health" -f $script:backendPort)
    if (-not $health.Ok -or $health.Content -notmatch '"status"\s*:\s*"UP"') { return $false }
    if ($Version) {
        $info = Invoke-HttpProbe ("http://127.0.0.1:{0}/actuator/info" -f $script:backendPort)
        if (-not $info.Ok -or $info.Content -notmatch ('"version"\s*:\s*"' + [regex]::Escape($Version) + '"')) { return $false }
    }
    $front = Invoke-HttpProbe ("http://127.0.0.1:{0}/" -f $script:frontendPort)
    return ($front.Ok -and $front.Status -eq 200 -and $front.Content -match '<title>')
}

function Protect-RuntimeOutput {
    param([AllowNull()][string]$Text)
    if ($null -eq $Text) { return '' }
    foreach ($secret in @($env:DB_PASSWORD, $env:DB_ADMIN_PASSWORD)) {
        if ($secret) { $Text = $Text.Replace([string]$secret, '***') }
    }
    return $Text
}

function Invoke-MySqlCli {
    param(
        [Parameter(Mandatory = $true)][string]$Exe,
        [Parameter(Mandatory = $true)][int]$Port,
        [Parameter(Mandatory = $true)][string]$User,
        [AllowNull()][AllowEmptyString()][string]$Password = '',
        [string[]]$Arguments = @()
    )
    $oldPreference = $ErrorActionPreference
    $oldPassword = $env:MYSQL_PWD
    $ErrorActionPreference = 'Continue'
    try {
        $prefix = @('--no-defaults', '--protocol=TCP', '--host=127.0.0.1', ('--port={0}' -f $Port), ('--user={0}' -f $User), '--connect-timeout=3')
        if ($Password) { $env:MYSQL_PWD = $Password; $all = $prefix + $Arguments }
        else { if ($null -eq $oldPassword) { Remove-Item Env:\MYSQL_PWD -ErrorAction SilentlyContinue } else { Remove-Item Env:\MYSQL_PWD -ErrorAction SilentlyContinue }; $all = $prefix + @('--skip-password') + $Arguments }
        $text = (& $Exe @all 2>&1 | Out-String)
        return @{ ExitCode = [int]$LASTEXITCODE; Output = (Protect-RuntimeOutput -Text $text) }
    } finally {
        $ErrorActionPreference = $oldPreference
        if ($null -eq $oldPassword) { Remove-Item Env:\MYSQL_PWD -ErrorAction SilentlyContinue } else { $env:MYSQL_PWD = $oldPassword }
    }
}

function Invoke-MySqlSelectOne {
    param([string]$User, [string]$Password)
    return Invoke-MySqlCli -Exe $mysqlExe -Port $script:dbPort -User $User -Password $Password -Arguments @('--batch', '--skip-column-names', '--execute=SELECT 1')
}

function Wait-MySqlStopped {
    param([int]$ProcessId, [int]$Seconds = 20)
    $deadline = (Get-Date).AddSeconds($Seconds)
    while ((Get-Date) -lt $deadline) {
        if (-not (Get-Process -Id $ProcessId -ErrorAction SilentlyContinue)) { return $true }
        Start-Sleep -Milliseconds 250
    }
    return (-not (Get-Process -Id $ProcessId -ErrorAction SilentlyContinue))
}

function Stop-MySqlService {
    $processId = Read-RecordedPid -Name 'mysql' -Pattern 'mysqld' -ExpectedName 'mysqld'
    $pidFile = Join-Path $runDir 'mysql.pid'
    if ($processId -le 0) {
        Remove-Item -LiteralPath $pidFile -Force -ErrorAction SilentlyContinue
        return $true
    }
    $adminPassword = [string]$env:DB_ADMIN_PASSWORD
    $stopped = $false
    if (Test-Path -LiteralPath $mysqladminExe -PathType Leaf) {
        if ($adminPassword) { $null = Invoke-MySqlCli -Exe $mysqladminExe -Port $script:dbPort -User 'root' -Password $adminPassword -Arguments @('shutdown') }
        if (-not (Get-Process -Id $processId -ErrorAction SilentlyContinue)) { $stopped = $true }
        if (-not $stopped -and $adminPassword) {
            # A first start interrupted before account setup can leave the
            # freshly initialized root without a password. Only reachable locally.
            $null = Invoke-MySqlCli -Exe $mysqladminExe -Port $script:dbPort -User 'root' -Password '' -Arguments @('shutdown')
        }
        if (Wait-MySqlStopped -ProcessId $processId -Seconds 20) { $stopped = $true }
    }
    if (-not $stopped) {
        Write-RuntimeLog ("MySQL process {0} did not stop gracefully; stopping this installation's recorded process." -f $processId) 'WARN'
        try { $killer = Start-Process -FilePath (Join-Path $env:WINDIR 'System32\taskkill.exe') -ArgumentList @('/PID', [string]$processId, '/T', '/F') -WindowStyle Hidden -PassThru -Wait } catch { }
        $stopped = Wait-MySqlStopped -ProcessId $processId -Seconds 8
    }
    if (-not $stopped) {
        Write-RuntimeLog ("Could not stop MySQL process {0}; PID file kept for retry." -f $processId) 'ERROR'
        return $false
    }
    Write-RuntimeLog ("Stopped MySQL process {0}." -f $processId)
    Remove-Item -LiteralPath $pidFile -Force -ErrorAction SilentlyContinue
    return $true
}

function Resolve-NativeRuntimePorts {
    $map = Get-RuntimeEnvMap -Path $envFile
    $mysqlProcess = Read-RecordedPid -Name 'mysql' -Pattern 'mysqld' -ExpectedName 'mysqld'
    $mysqlOwned = ($mysqlProcess -gt 0 -and (Test-PortOpen -Port ([int]$script:dbPort)))
    $preferredDb = ConvertTo-RuntimePortValue -Value $map['DB_PORT'] -Default 33306
    $preferredBackend = ConvertTo-RuntimePortValue -Value $map['SERVER_PORT'] -Default 8080
    $preferredFrontend = ConvertTo-RuntimePortValue -Value $map['FRONTEND_PORT'] -Default 5173
    if ($mysqlOwned) { $newDb = [int]$script:dbPort }
    else { $newDb = Select-RuntimeAvailablePort -Preferred $preferredDb }
    $newBackend = Select-RuntimeAvailablePort -Preferred $preferredBackend -Reserved @($newDb)
    $newFrontend = Select-RuntimeAvailablePort -Preferred $preferredFrontend -Reserved @($newDb, $newBackend)
    $dbName = if ([string]$map['DB_NAME'] -match '^[A-Za-z0-9_]+$') { [string]$map['DB_NAME'] } else { 'product_warehouse' }
    $dbUser = if ([string]$map['DB_USERNAME'] -match '^[A-Za-z0-9_]+$') { [string]$map['DB_USERNAME'] } else { 'pw_admin' }
    $newUrl = 'jdbc:mysql://127.0.0.1:{0}/{1}?useUnicode=true&characterEncoding=utf8&serverTimezone=UTC&allowPublicKeyRetrieval=true&useSSL=false' -f $newDb, $dbName
    $oldCors = [string]$map['APP_CORS_ALLOWED_ORIGINS']
    $newCors = Update-RuntimeCorsOrigins -Current $oldCors -FrontendPort $newFrontend
    $updates = @{
        DB_NAME = $dbName
        DB_USERNAME = $dbUser
        DB_PORT = [string]$newDb
        DB_URL = $newUrl
        SERVER_PORT = [string]$newBackend
        FRONTEND_PORT = [string]$newFrontend
        APP_CORS_ALLOWED_ORIGINS = $newCors
        VITE_PROXY_TARGET = ('http://127.0.0.1:{0}' -f $newBackend)
    }
    if (-not $map.ContainsKey('FRONTEND_HOST') -or [string]::IsNullOrWhiteSpace([string]$map['FRONTEND_HOST'])) { $updates['FRONTEND_HOST'] = '127.0.0.1' }
    $changed = @()
    foreach ($key in @($updates.Keys)) {
        if (-not $map.ContainsKey($key) -or [string]$map[$key] -ne [string]$updates[$key]) { $changed += $key }
    }
    if ($changed.Count -gt 0) { Set-RuntimeEnvValues -Path $envFile -Values $updates }
    Import-RuntimeEnv
    if ($newDb -ne $preferredDb -or $newBackend -ne $preferredBackend -or $newFrontend -ne $preferredFrontend) {
        Write-RuntimeLog ("Ports reconciled: MySQL {0}->{1}, backend {2}->{3}, frontend {4}->{5}. Occupied or conflicting loopback ports are avoided automatically." -f $preferredDb, $newDb, $preferredBackend, $newBackend, $preferredFrontend, $newFrontend)
    }
}

function Initialize-MySqlDataDirectory {
    if (Test-Path -LiteralPath (Join-Path $mysqlData 'mysql')) { return }
    Write-RuntimeLog ("First start: initializing private MySQL data directory at {0}..." -f $mysqlData)
    if (Test-Path -LiteralPath $mysqlData) {
        $remaining = @(Get-ChildItem -LiteralPath $mysqlData -Force -ErrorAction SilentlyContinue)
        if ($remaining.Count -gt 0) { throw ("MySQL data directory exists but is not initialized: {0}. Move it aside or restore a backup; it is never overwritten automatically." -f $mysqlData) }
    } else { New-Item -ItemType Directory -Path $mysqlData -Force | Out-Null }
    if (-not (Test-Path -LiteralPath $mysqlTmp)) { New-Item -ItemType Directory -Path $mysqlTmp -Force | Out-Null }
    $initLog = Join-Path $logDir 'mysql-init.log'
    $initArgs = @('--no-defaults', '--initialize-insecure', ('--basedir="{0}"' -f $mysqlBase), ('--datadir="{0}"' -f $mysqlData), ('--tmpdir="{0}"' -f $mysqlTmp), '--innodb-buffer-pool-size=64M', ('--log-error="{0}"' -f $initLog))
    $initializer = Start-Process -FilePath $mysqldExe -ArgumentList $initArgs -WorkingDirectory (Join-Path $mysqlBase 'bin') -WindowStyle Hidden -PassThru -Wait
    if ($initializer.ExitCode -ne 0) {
        $tail = ''
        try { $tail = (Get-Content -LiteralPath $initLog -Tail 20 -ErrorAction SilentlyContinue) -join ' | ' } catch { }
        throw ("MySQL data initialization failed (exit {0}). See logs\mysql-init.log. {1}" -f $initializer.ExitCode, $tail)
    }
    Write-RuntimeLog 'MySQL data directory initialized.'
}

function Start-MySqlService {
    if (-not (Test-Path -LiteralPath $mysqldExe -PathType Leaf)) { throw ('Bundled MySQL runtime is missing: {0}. Please reinstall.' -f $mysqldExe) }
    if (-not (Test-Path -LiteralPath $mysqlData)) { New-Item -ItemType Directory -Path $mysqlData -Force | Out-Null }
    if (-not (Test-Path -LiteralPath $mysqlTmp)) { New-Item -ItemType Directory -Path $mysqlTmp -Force | Out-Null }
    Initialize-MySqlDataDirectory
    $mysqlOut = Join-Path $logDir 'mysql.out.log'
    $mysqlErr = Join-Path $logDir 'mysql.err.log'
    $mysqlLog = Join-Path $logDir 'mysql.log'
    $mysqlPidFile = Join-Path $runDir 'mysql-server.pid'
    $mysqlArgs = @(
        '--no-defaults', ('--basedir="{0}"' -f $mysqlBase), ('--datadir="{0}"' -f $mysqlData), ('--tmpdir="{0}"' -f $mysqlTmp),
        ('--port={0}' -f $script:dbPort), '--bind-address=127.0.0.1', '--mysqlx=OFF', '--skip-log-bin',
        '--innodb-buffer-pool-size=64M', '--performance-schema=OFF', '--max-connections=60',
        '--thread-cache-size=8', '--table-open-cache=200', '--character-set-server=utf8mb4', '--collation-server=utf8mb4_0900_as_cs',
        ('--log-error="{0}"' -f $mysqlLog), ('--pid-file="{0}"' -f $mysqlPidFile)
    )
    Write-RuntimeLog ("Starting bundled MySQL 8.4 on 127.0.0.1:{0} (64 MiB buffer pool, no Docker/WSL)..." -f $script:dbPort)
    $mysql = Start-Process -FilePath $mysqldExe -ArgumentList $mysqlArgs -WorkingDirectory (Join-Path $mysqlBase 'bin') -WindowStyle Hidden -RedirectStandardOutput $mysqlOut -RedirectStandardError $mysqlErr -PassThru
    $mysqlPid = $mysql.Id
    Set-Content -LiteralPath (Join-Path $runDir 'mysql.pid') -Value $mysqlPid -Encoding ASCII
    $deadline = (Get-Date).AddSeconds(45)
    $opened = $false
    while ((Get-Date) -lt $deadline) {
        if ($mysql.HasExited) {
            $tail = ''
            try { $tail = (Get-Content -LiteralPath $mysqlLog -Tail 20 -ErrorAction SilentlyContinue) -join ' | ' } catch { }
            throw ("MySQL exited before opening its port (exit {0}). See logs\mysql.log. {1}" -f $mysql.ExitCode, $tail)
        }
        if (Test-PortOpen -Port $script:dbPort) { $opened = $true; break }
        Start-Sleep -Milliseconds 400
    }
    if (-not $opened) { throw ("MySQL did not become reachable within 45 seconds on port {0}. See logs\mysql.log." -f $script:dbPort) }
    return $mysqlPid
}

function Initialize-MySqlAccount {
    $dbName = [string]$env:DB_NAME
    $dbUser = [string]$env:DB_USERNAME
    $dbPassword = [string]$env:DB_PASSWORD
    $rootPassword = [string]$env:DB_ADMIN_PASSWORD
    if ($dbName -notmatch '^[A-Za-z0-9_]+$' -or $dbUser -notmatch '^[A-Za-z0-9_]+$') { throw 'DB_NAME and DB_USERNAME must contain letters, digits, or underscores only.' }
    if (-not $dbPassword -or -not $rootPassword) { throw 'MySQL credentials are missing from .env. Restore the environment file and retry.' }
    $existing = Invoke-MySqlSelectOne -User $dbUser -Password $dbPassword
    if ($existing.ExitCode -eq 0 -and $existing.Output -match '1') { return }
    $root = Invoke-MySqlSelectOne -User 'root' -Password $rootPassword
    if ($root.ExitCode -ne 0 -or $root.Output -notmatch '1') {
        $first = Invoke-MySqlSelectOne -User 'root' -Password ''
        if ($first.ExitCode -ne 0 -or $first.Output -notmatch '1') { throw ("Could not authenticate to the bundled MySQL server. Check logs\mysql.log and preserve .env. Details: {0}" -f $root.Output.Trim()) }
        $alter = Invoke-MySqlCli -Exe $mysqlExe -Port $script:dbPort -User 'root' -Password '' -Arguments @('--execute=' + ("ALTER USER 'root'@'localhost' IDENTIFIED BY '{0}';" -f $rootPassword))
        if ($alter.ExitCode -ne 0) { throw ("Could not protect the MySQL root account. {0}" -f $alter.Output.Trim()) }
        $root = Invoke-MySqlSelectOne -User 'root' -Password $rootPassword
        if ($root.ExitCode -ne 0 -or $root.Output -notmatch '1') { throw ('MySQL root account was updated but verification failed. See logs\mysql.log.') }
    }
    $sql = "CREATE DATABASE IF NOT EXISTS ``$dbName`` CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_as_cs; CREATE USER IF NOT EXISTS '$dbUser'@'%' IDENTIFIED BY '$dbPassword'; ALTER USER '$dbUser'@'%' IDENTIFIED BY '$dbPassword'; GRANT ALL PRIVILEGES ON ``$dbName``.* TO '$dbUser'@'%'; FLUSH PRIVILEGES;"
    $created = Invoke-MySqlCli -Exe $mysqlExe -Port $script:dbPort -User 'root' -Password $rootPassword -Arguments @('--execute=' + $sql)
    if ($created.ExitCode -ne 0) { throw ("Could not configure the MySQL application database/account. {0}" -f $created.Output.Trim()) }
    $verify = Invoke-MySqlSelectOne -User $dbUser -Password $dbPassword
    if ($verify.ExitCode -ne 0 -or $verify.Output -notmatch '1') { throw 'MySQL application account verification failed after provisioning.' }
    Write-RuntimeLog ("MySQL database '{0}' and private application account '{1}' are ready." -f $dbName, $dbUser)
}

function Invoke-Start {
    foreach ($dir in @($dataDir, $runDir, $logDir, $mysqlTmp, (Join-Path $dataDir 'uploads'), (Join-Path $dataDir 'Goods'))) {
        if (-not (Test-Path -LiteralPath $dir)) { New-Item -ItemType Directory -Path $dir -Force | Out-Null }
    }
    foreach ($required in @($javaExe, $nodeExe, $mysqldExe, $mysqlExe, $mysqladminExe, (Join-Path $serverDir 'frontend-server.mjs'))) {
        if (-not (Test-Path -LiteralPath $required -PathType Leaf)) { throw ("Bundled runtime file is missing: {0}. Please reinstall." -f $required) }
    }
    Initialize-EnvFile
    Import-RuntimeEnv
    $versionFile = Join-Path $projectDir 'VERSION'
    $expectedVersion = ''
    if (Test-Path -LiteralPath $versionFile) { $expectedVersion = (Get-Content -LiteralPath $versionFile | Select-Object -First 1).Trim() }
    $jars = @(Get-ChildItem -LiteralPath $appDir -Filter 'product-warehouse-backend-*.jar' -File -ErrorAction SilentlyContinue | Where-Object { $_.Name -notmatch '\.original$' })
    if ($jars.Count -ne 1) { throw ("Expected exactly one backend jar in app\, found {0}. Please reinstall." -f $jars.Count) }
    $jar = $jars[0]
    $runningBackend = Read-RecordedPid -Name 'backend' -Pattern 'product-warehouse-backend-.*\.jar'
    $runningFrontend = Read-RecordedPid -Name 'frontend' -Pattern 'frontend-server\.mjs'
    if ($runningBackend -gt 0 -and $runningFrontend -gt 0) {
        $wait = (Get-Date).AddSeconds(8)
        while ((Get-Date) -lt $wait) {
            if (Test-RuntimeReady -Version $expectedVersion) {
                Write-RuntimeLog ("Already running: backend pid {0}, frontend pid {1}. http://127.0.0.1:{2}/" -f $runningBackend, $runningFrontend, $script:frontendPort)
                if (-not $NoBrowser) { try { Start-Process ("http://127.0.0.1:{0}/" -f $script:frontendPort) | Out-Null } catch { } }
                return
            }
            Start-Sleep -Milliseconds 500
        }
        Write-RuntimeLog 'Recorded backend/frontend processes are unhealthy or a different version; restarting them.' 'WARN'
    }
    if (-not (Stop-RuntimeProcesses)) { throw 'Could not stop the previous backend/frontend processes. See logs\launcher.log.' }
    $ownedDbProcess = Read-RecordedPid -Name 'mysql' -Pattern 'mysqld' -ExpectedName 'mysqld'
    if ($ownedDbProcess -gt 0 -and -not (Test-PortOpen -Port $script:dbPort)) {
        Start-Sleep -Seconds 2
        if (-not (Test-PortOpen -Port $script:dbPort)) { $null = Stop-MySqlService }
    }
    Resolve-NativeRuntimePorts
    if (Test-PortOpen -Port $script:backendPort) { throw ("Backend port {0} became unavailable while selecting runtime ports. Retry startup." -f $script:backendPort) }
    if (Test-PortOpen -Port $script:frontendPort) { throw ("Frontend port {0} became unavailable while selecting runtime ports. Retry startup." -f $script:frontendPort) }
    $backendPid = 0
    $frontendPid = 0
    $mysqlPid = 0
    try {
        $mysqlPid = Start-MySqlService
        Initialize-MySqlAccount
        $backendOut = Join-Path $logDir 'backend.out.log'
        $backendErr = Join-Path $logDir 'backend.err.log'
        $frontendOut = Join-Path $logDir 'frontend.out.log'
        $frontendErr = Join-Path $logDir 'frontend.err.log'
        Write-RuntimeLog ("Starting backend {0} with bundled JRE (bounded memory)..." -f $jar.Name)
        $backendArgs = @('-Xms64m', '-Xmx512m', '-XX:MaxMetaspaceSize=192m', '-Dfile.encoding=UTF-8', '-Dstdout.encoding=UTF-8', '-Dstderr.encoding=UTF-8', '-jar', $jar.Name)
        $backend = Start-Process -FilePath $javaExe -ArgumentList $backendArgs -WorkingDirectory $appDir -WindowStyle Hidden -RedirectStandardOutput $backendOut -RedirectStandardError $backendErr -PassThru
        $backendPid = $backend.Id
        Set-Content -LiteralPath (Join-Path $runDir 'backend.pid') -Value $backendPid -Encoding ASCII
        Write-RuntimeLog ("Starting frontend gateway with bundled Node on port {0}..." -f $script:frontendPort)
        $frontend = Start-Process -FilePath $nodeExe -ArgumentList @('frontend-server.mjs') -WorkingDirectory $serverDir -WindowStyle Hidden -RedirectStandardOutput $frontendOut -RedirectStandardError $frontendErr -PassThru
        $frontendPid = $frontend.Id
        Set-Content -LiteralPath (Join-Path $runDir 'frontend.pid') -Value $frontendPid -Encoding ASCII
        $deadline = (Get-Date).AddSeconds(120)
        $ready = $false
        while ((Get-Date) -lt $deadline) {
            if (-not (Get-Process -Id $backendPid -ErrorAction SilentlyContinue)) { throw 'Backend process exited before becoming ready. See logs\backend.out.log and logs\backend.err.log.' }
            if (-not (Get-Process -Id $frontendPid -ErrorAction SilentlyContinue)) { throw 'Frontend process exited before becoming ready. See logs\frontend.out.log and logs\frontend.err.log.' }
            if (Test-RuntimeReady -Version $expectedVersion) { $ready = $true; break }
            Start-Sleep -Milliseconds 750
        }
        if (-not $ready) { throw 'Services did not become ready within 120 seconds. See logs\backend.out.log and logs\backend.err.log.' }
        Write-RuntimeLog ("READY v{0}: http://127.0.0.1:{1}/ (backend {2}, frontend {3}, mysql {4})" -f $expectedVersion, $script:frontendPort, $backendPid, $frontendPid, $mysqlPid)
        Write-RuntimeLog ("Native MySQL {0}; no Docker, WSL, Redis or administrator setup is used." -f $script:dbPort)
        if (-not $NoBrowser) { try { Start-Process ("http://127.0.0.1:{0}/" -f $script:frontendPort) | Out-Null } catch { } }
    } catch {
        if ($backendPid -gt 0) { $null = Stop-RecordedService -Name 'backend' -Pattern 'product-warehouse-backend-.*\.jar' }
        if ($frontendPid -gt 0) { $null = Stop-RecordedService -Name 'frontend' -Pattern 'frontend-server\.mjs' }
        if ($mysqlPid -gt 0) { $null = Stop-MySqlService }
        throw
    }
}

function Invoke-Stop {
    if (-not (Stop-RuntimeProcesses)) { throw 'Could not stop all Product Warehouse backend/frontend services. See logs\launcher.log.' }
    if (Test-Path -LiteralPath $envFile -PathType Leaf) { Import-RuntimeEnv }
    if (-not (Stop-MySqlService)) { throw 'Could not stop the native MySQL process. See logs\launcher.log.' }
    Write-RuntimeLog 'Backend, frontend and native MySQL stopped. Database files were preserved.'
}

function Invoke-UninstallCleanup {
    if (Test-Path -LiteralPath $envFile -PathType Leaf) { Import-RuntimeEnv }
    if (-not (Stop-RuntimeProcesses)) { throw 'Could not stop all Product Warehouse backend/frontend services. Uninstall was not completed.' }
    if (-not (Stop-MySqlService)) { throw 'Could not stop native MySQL. Uninstall was not completed.' }
    if ($PurgeData) {
        foreach ($target in @($dataDir, $logDir, $envFile)) {
            if (Test-Path -LiteralPath $target) {
                $resolved = [IO.Path]::GetFullPath($target)
                if (-not $resolved.StartsWith($projectDir + [IO.Path]::DirectorySeparatorChar)) { throw 'Refusing to remove a path outside the installation directory.' }
                Remove-Item -LiteralPath $resolved -Recurse -Force -ErrorAction SilentlyContinue
            }
        }
    } else {
        Remove-Item -LiteralPath $runDir -Recurse -Force -ErrorAction SilentlyContinue
    }
}

$exitCode = 0
try {
    Update-SessionPath
    if ($Uninstall) {
        Invoke-UninstallCleanup
    } elseif ($Stop) {
        Invoke-Stop
    } elseif ($Status) {
        if (-not (Test-Path -LiteralPath $envFile)) { throw 'Not initialized yet. Start the application once.' }
        Import-RuntimeEnv
        $expectedVersion = ''
        if (Test-Path -LiteralPath (Join-Path $projectDir 'VERSION')) { $expectedVersion = (Get-Content -LiteralPath (Join-Path $projectDir 'VERSION') | Select-Object -First 1).Trim() }
        $mysqlPid = Read-RecordedPid -Name 'mysql' -Pattern 'mysqld' -ExpectedName 'mysqld'
        if ((Test-PortOpen -Port $script:dbPort) -and $mysqlPid -gt 0 -and (Test-RuntimeReady -Version $expectedVersion)) {
            Write-RuntimeLog ("RUNNING v{0} at http://127.0.0.1:{1}/ (native MySQL pid {2})" -f $expectedVersion, $script:frontendPort, $mysqlPid)
        } else { Write-RuntimeLog 'NOT RUNNING'; $exitCode = 1 }
    } else {
        Invoke-Start
    }
} catch {
    Write-RuntimeLog ($_.Exception.Message) 'ERROR'
    $exitCode = 1
}
exit $exitCode
