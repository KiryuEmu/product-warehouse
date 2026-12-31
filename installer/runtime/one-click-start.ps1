#requires -Version 5.1
# Product Warehouse installed-edition runtime. Self-contained: bundled JRE + Node,
# Docker Desktop is used only for this installation's PostgreSQL and Redis.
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
$envFile = Join-Path $projectDir '.env'
$composeFile = Join-Path $serverDir 'docker-compose.runtime.yml'
$dataDir = Join-Path $projectDir 'data'
$runDir = Join-Path $dataDir 'run'
$logDir = Join-Path $projectDir 'logs'
$script:launcherLog = Join-Path $logDir 'launcher.log'
$script:dockerPath = $null
$script:backendPort = 8080
$script:frontendPort = 5173
$script:projectName = 'product-warehouse-installed'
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
    $machinePath = [Environment]::GetEnvironmentVariable('Path', 'Machine')
    $userPath = [Environment]::GetEnvironmentVariable('Path', 'User')
    $env:Path = "$machinePath;$userPath"
    $plugins = [Environment]::GetEnvironmentVariable('DOCKER_CLI_PLUGINS_EXTRA_DIRS', 'User')
    if ($plugins) { $env:DOCKER_CLI_PLUGINS_EXTRA_DIRS = $plugins }
}

function New-RandomHex {
    param([int]$ByteCount)
    $bytes = New-Object byte[] $ByteCount
    $rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
    try { $rng.GetBytes($bytes) } finally { $rng.Dispose() }
    return -join ($bytes | ForEach-Object { $_.ToString('x2') })
}

function Initialize-EnvFile {
    if (Test-Path -LiteralPath $envFile) { return }
    Write-RuntimeLog 'First start: generating private .env (random database/Redis/JWT/credential keys).'
    $pgPassword = New-RandomHex 24
    $redisPassword = New-RandomHex 24
    $jwtSecret = New-RandomHex 48
    $credentialKey = New-RandomHex 32
    $lines = @(
        '# Product Warehouse installed edition - generated once, preserved by upgrades.',
        '# Keep this file private. Occupied ports are reassigned automatically and recorded here.',
        'POSTGRES_DB=management_system',
        'POSTGRES_USER=pw_admin',
        ("POSTGRES_PASSWORD=$pgPassword"),
        'POSTGRES_PORT=25432',
        ("REDIS_PASSWORD=$redisPassword"),
        'REDIS_PORT=26379',
        'DB_URL=jdbc:postgresql://127.0.0.1:25432/management_system',
        'DB_USERNAME=pw_admin',
        ("DB_PASSWORD=$pgPassword"),
        ("APP_JWT_SECRET=$jwtSecret"),
        ("APP_WECHAT_CREDENTIAL_KEY=$credentialKey"),
        'APP_CORS_ALLOWED_ORIGINS=http://127.0.0.1:5173,http://localhost:5173',
        'SERVER_PORT=8080',
        'FRONTEND_PORT=5173',
        'FRONTEND_HOST=127.0.0.1',
        'APP_COMPOSE_PROJECT_NAME=product-warehouse-installed',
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
    $script:backendPort = [int]($env:SERVER_PORT)
    $script:frontendPort = [int]($env:FRONTEND_PORT)
    if ($env:APP_COMPOSE_PROJECT_NAME) { $script:projectName = $env:APP_COMPOSE_PROJECT_NAME }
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
    param([string]$Name, [string]$Pattern)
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
    $expectedName = ''
    if ($Pattern -match 'product-warehouse-backend') { $expectedName = 'java' }
    elseif ($Pattern -match 'frontend-server') { $expectedName = 'node' }
    try {
        $cim = Get-CimInstance -ClassName Win32_Process -Filter ("ProcessId = {0}" -f $processId) -ErrorAction Stop
        if ($cim.CommandLine) {
            if ($cim.CommandLine -match $Pattern) { return $processId }
            Remove-Item -LiteralPath $pidFile -Force -ErrorAction SilentlyContinue
            return 0
        }
    } catch { }
    # A service started from an elevated terminal can hide its command line
    # from this medium-integrity process. Keep the PID file when the executable
    # name still matches; Stop-RecordedService will request elevation and
    # verify the result instead of silently deleting the record and proceeding.
    if ($expectedName -and $process.ProcessName -ieq $expectedName) { return $processId }
    Remove-Item -LiteralPath $pidFile -Force -ErrorAction SilentlyContinue
    return 0
}

function Test-RuntimeElevated {
    $identity = [Security.Principal.WindowsIdentity]::GetCurrent()
    $principal = New-Object Security.Principal.WindowsPrincipal($identity)
    return $principal.IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator)
}

function Invoke-ElevatedRuntimeStop {
    try {
        $powerShell = Join-Path $env:WINDIR 'System32\WindowsPowerShell\v1.0\powershell.exe'
        $arguments = @(
            '-NoLogo', '-NoProfile', '-ExecutionPolicy', 'Bypass',
            '-File', ('"{0}"' -f $PSCommandPath), '-Stop', '-NoPause'
        )
        $helper = Start-Process -FilePath $powerShell -Verb RunAs -ArgumentList $arguments -WindowStyle Hidden -PassThru -Wait
        return ($helper.ExitCode -eq 0)
    } catch {
        Write-RuntimeLog ("Windows elevation was cancelled or unavailable while stopping services: {0}" -f $_.Exception.Message) 'WARN'
        return $false
    }
}

function Stop-RecordedService {
    param([string]$Name, [string]$Pattern)
    $processId = Read-RecordedPid -Name $Name -Pattern $Pattern
    $pidFile = Join-Path $runDir ($Name + '.pid')
    if ($processId -le 0) { return $true }
    $killExit = -1
    try {
        $killer = Start-Process -FilePath (Join-Path $env:WINDIR 'System32\taskkill.exe') -ArgumentList @('/PID', [string]$processId, '/T', '/F') -WindowStyle Hidden -PassThru -Wait
        $killExit = $killer.ExitCode
    } catch { Write-RuntimeLog ("Could not invoke taskkill for {0}: {1}" -f $Name, $_.Exception.Message) 'WARN' }
    if ($killExit -eq 0) {
        $deadline = (Get-Date).AddSeconds(8)
        while ((Get-Date) -lt $deadline -and (Get-Process -Id $processId -ErrorAction SilentlyContinue)) { Start-Sleep -Milliseconds 250 }
    }
    if (Get-Process -Id $processId -ErrorAction SilentlyContinue) {
        Write-RuntimeLog ("Could not stop {0} process {1} with current permissions (taskkill exit {2})." -f $Name, $processId, $killExit) 'WARN'
        # A service started from an elevated terminal (or an older installer)
        # cannot be terminated by a medium-integrity launcher. Ask Windows to
        # elevate just this stop operation, then verify the actual result.
        if (-not (Test-RuntimeElevated)) {
            Write-RuntimeLog ("Requesting administrator permission to stop {0} process {1}..." -f $Name, $processId) 'WARN'
            if (Invoke-ElevatedRuntimeStop) {
                $deadline = (Get-Date).AddSeconds(5)
                while ((Get-Date) -lt $deadline -and (Get-Process -Id $processId -ErrorAction SilentlyContinue)) { Start-Sleep -Milliseconds 250 }
            }
        }
    }
    if (Get-Process -Id $processId -ErrorAction SilentlyContinue) {
        Write-RuntimeLog ("Failed to stop {0} process {1}. It is still running; PID file kept for retry. Close Product Warehouse or run Stop as administrator." -f $Name, $processId) 'ERROR'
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
        # Windows PowerShell 5.1 returns a byte[] for vendor JSON media types
        # such as application/vnd.spring-boot.actuator.v3+json. Casting that
        # array directly to string produces space-separated byte numbers, so
        # the JSON readiness checks can never match. Decode it as UTF-8 first.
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

function Resolve-DockerPath {
    $resolved = Resolve-RuntimeDockerCli
    if (-not $resolved) { return $null }
    # Refresh this launcher process from the installed Desktop layout even when
    # it inherited a PATH from before Docker Desktop was installed. This makes
    # the docker-desktop CLI plugin and Compose discoverable by child processes.
    try {
        $desktop = Get-RuntimeDockerDesktopExecutable
        $plugin = Find-RuntimeDockerDesktopPlugin -DesktopPath $desktop -DockerCli $resolved
        Set-RuntimeDockerCliEnvironment -DockerCli $resolved -DockerDesktop $desktop -PluginDirectory $plugin | Out-Null
    }
    catch { }
    return $resolved
}

function Invoke-DockerQuiet {
    param([string[]]$DockerArgs)
    $old = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    try { $output = & $script:dockerPath @DockerArgs 2>&1 | Out-String; return @{ ExitCode = $LASTEXITCODE; Output = $output } }
    finally { $ErrorActionPreference = $old }
}

function Invoke-ComposeQuiet {
    param([string[]]$ComposeArgs)
    $allArgs = @('compose', '-p', $script:projectName, '--env-file', '../.env', '-f', 'docker-compose.runtime.yml') + $ComposeArgs
    # Use a relative compose filename and env-file from the server directory.
    # This is portable on Docker Desktop for Windows and also works with a
    # command-line Docker wrapper that translates the working directory into WSL
    # but does not translate Windows environment variables or absolute paths.
    Push-Location -LiteralPath $serverDir
    try { return Invoke-DockerQuiet -DockerArgs $allArgs } finally { Pop-Location }
}

function Invoke-HostRuntimeSetup {
    # v0.22+: the installer prepares Windows virtualization/WSL/Docker on the
    # first install. This hook also runs on a cold launch, which resumes the
    # preparation after a required Windows restart and starts Docker Desktop
    # when its engine is merely stopped. Older overlays without the helper keep
    # their existing startup path unchanged.
    $setupScript = Join-Path $PSScriptRoot 'setup-runtime.ps1'
    if (-not (Test-Path -LiteralPath $setupScript -PathType Leaf)) { return }
    $powershell = Join-Path $env:SystemRoot 'System32\WindowsPowerShell\v1.0\powershell.exe'
    $setupLog = Join-Path $logDir 'setup-runtime.log'
    $argLine = '-NoLogo -NoProfile -ExecutionPolicy Bypass -File "{0}" -EnsureReady -AcceptDockerLicense -Quiet -LogPath "{1}"' -f $setupScript, $setupLog
    Write-RuntimeLog 'Checking Windows virtualization/WSL and Docker runtime (first-run preparation)...'
    try {
        $process = Start-Process -FilePath $powershell -ArgumentList $argLine -WindowStyle Hidden -PassThru -Wait -ErrorAction Stop
    } catch {
        throw ("Could not start the runtime preparation script: {0}" -f $_.Exception.Message)
    }
    if ($process.ExitCode -eq 0) {
        Write-RuntimeLog 'Host runtime preparation reports Docker and Compose v2 ready.'
        return
    }
    if ($process.ExitCode -eq 3010) {
        throw 'Windows restart is required to finish first-run preparation (WSL/VirtualMachinePlatform). Restart Windows, then launch Product Warehouse again; preparation resumes automatically. See logs\setup-runtime.log.'
    }
    if ($process.ExitCode -eq 5) {
        throw 'Administrator authorization was cancelled. Launch Product Warehouse again and approve UAC to prepare WSL 2 and Docker Desktop, or install them manually. See logs\setup-runtime.log.'
    }
    throw ("Host runtime preparation did not finish (exit {0}). See logs\setup-runtime.log and the Docker Desktop logs under %LOCALAPPDATA%\Docker\log." -f $process.ExitCode)
}

function Initialize-DockerInfra {
    Invoke-HostRuntimeSetup
    $script:dockerPath = Resolve-DockerPath
    if (-not $script:dockerPath) { throw 'Docker CLI not found after host preparation. See logs\setup-runtime.log, then retry.' }
    $deadline = (Get-Date).AddSeconds(45)
    $ready = $false
    while ((Get-Date) -lt $deadline) {
        $probe = Invoke-DockerQuiet -DockerArgs @('info', '--format', '{{.ServerVersion}}')
        if ($probe.ExitCode -eq 0) { $ready = $true; break }
        Start-Sleep -Seconds 2
    }
    if (-not $ready) { throw 'Docker daemon is not ready. Start Docker Desktop (or your configured Docker daemon), then retry.' }
    $result = Invoke-ComposeQuiet -ComposeArgs @('up', '-d', '--wait', 'postgres', 'redis')
    try { Add-Content -LiteralPath (Join-Path $logDir 'infra.log') -Value $result.Output -Encoding UTF8 } catch { }
    if ($result.ExitCode -ne 0) { throw ("Docker Compose failed to start PostgreSQL/Redis (exit {0}). See logs\runtime\infra.log or logs\infra.log." -f $result.ExitCode) }
}

function Invoke-Start {
    foreach ($dir in @($dataDir, $runDir, $logDir, (Join-Path $dataDir 'uploads'), (Join-Path $dataDir 'Goods'))) {
        if (-not (Test-Path -LiteralPath $dir)) { New-Item -ItemType Directory -Path $dir -Force | Out-Null }
    }
    if (-not (Test-Path -LiteralPath $javaExe)) { throw ("Bundled Java runtime is missing: {0}" -f $javaExe) }
    if (-not (Test-Path -LiteralPath $nodeExe)) { throw ("Bundled Node runtime is missing: {0}" -f $nodeExe) }
    if (-not (Test-Path -LiteralPath (Join-Path $serverDir 'frontend-server.mjs'))) { throw 'Frontend gateway is missing. Please reinstall.' }
    if (-not (Test-Path -LiteralPath $composeFile)) { throw 'Runtime docker-compose file is missing. Please reinstall.' }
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
        $deadline = (Get-Date).AddSeconds(8)
        while ((Get-Date) -lt $deadline) {
            if (Test-RuntimeReady -Version $expectedVersion) {
                Write-RuntimeLog ("Already running: backend pid {0}, frontend pid {1}. http://127.0.0.1:{2}/" -f $runningBackend, $runningFrontend, $script:frontendPort)
                if (-not $NoBrowser) { try { Start-Process ("http://127.0.0.1:{0}/" -f $script:frontendPort) | Out-Null } catch { } }
                return
            }
            Start-Sleep -Milliseconds 500
        }
        Write-RuntimeLog 'Recorded processes are unhealthy; restarting them.' 'WARN'
    }
    Stop-RuntimeProcesses
    # v0.23+: keep existing secrets and explicit configuration, but reconcile
    # occupied/invalid ports before starting the stack. A port published by this
    # installation's own PostgreSQL/Redis container is reusable and keeps its
    # named volume. Backend/frontend listeners started above are already stopped.
    $dockerCli = Resolve-DockerPath
    $ownedPorts = @()
    if ($dockerCli) {
        $ownedPorts = @(Get-RuntimeOwnedPublishedPorts -DockerPath $dockerCli -ProjectName $script:projectName -Services @('postgres', 'redis'))
    }
    $config = Update-RuntimeEnvironment -Path $envFile -Owned $ownedPorts -SyncDatabaseUrl -SyncCors -PortKeys @{
        postgres = 'POSTGRES_PORT'; redis = 'REDIS_PORT'; backend = 'SERVER_PORT'; frontend = 'FRONTEND_PORT'
    } -Defaults @{ postgres = 25432; redis = 26379; backend = 8080; frontend = 5173 }
    if ($config.Changed) {
        Import-RuntimeEnv
        Write-RuntimeLog ("Runtime configuration updated: PostgreSQL {0}->{1}, Redis {2}->{3}, backend {4}->{5}, frontend {6}->{7}. Existing secrets and data volumes are preserved." -f $config.PreviousPorts.postgres, $config.Ports.postgres, $config.PreviousPorts.redis, $config.Ports.redis, $config.PreviousPorts.backend, $config.Ports.backend, $config.PreviousPorts.frontend, $config.Ports.frontend)
    }
    # Recheck after selection so a race or an unavailable port never silently
    # hands the wrong listener to Spring Boot, Node, or Docker.
    if (Test-PortOpen $script:backendPort) { throw ("Backend port {0} became unavailable while selecting runtime ports. Retry startup." -f $script:backendPort) }
    if (Test-PortOpen $script:frontendPort) { throw ("Frontend port {0} became unavailable while selecting runtime ports. Retry startup." -f $script:frontendPort) }
    $script:dockerPath = Resolve-DockerPath
    Write-RuntimeLog ("Starting private PostgreSQL/Redis stack '{0}'..." -f $script:projectName)
    Initialize-DockerInfra
    $backendPid = 0
    $frontendPid = 0
    try {
        $backendOut = Join-Path $logDir 'backend.out.log'
        $backendErr = Join-Path $logDir 'backend.err.log'
        $frontendOut = Join-Path $logDir 'frontend.out.log'
        $frontendErr = Join-Path $logDir 'frontend.err.log'
        Write-RuntimeLog ("Starting backend {0} with bundled JRE..." -f $jar.Name)
        # Bound the heap so a freshly installed desktop server does not reserve
        # most of the machine's commit budget; leave memory for Docker and the UI.
        $backendArgs = @('-Xms128m', '-Xmx768m', '-Dfile.encoding=UTF-8', '-Dstdout.encoding=UTF-8', '-Dstderr.encoding=UTF-8', '-jar', $jar.Name)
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
        if (-not $ready) { throw 'Services did not become ready within 120 seconds. See logs\backend.out.log and logs\launcher.log.' }
        Write-RuntimeLog ("READY v{0}: http://127.0.0.1:{1}/ (backend {2}, frontend {3})" -f $expectedVersion, $script:frontendPort, $backendPid, $frontendPid)
        if (-not $NoBrowser) { try { Start-Process ("http://127.0.0.1:{0}/" -f $script:frontendPort) | Out-Null } catch { } }
    } catch {
        if ($backendPid -gt 0) { $null = Stop-RecordedService -Name 'backend' -Pattern 'product-warehouse-backend-.*\.jar' }
        if ($frontendPid -gt 0) { $null = Stop-RecordedService -Name 'frontend' -Pattern 'frontend-server\.mjs' }
        throw
    }
}

function Invoke-Stop {
    if (-not (Stop-RuntimeProcesses)) { throw 'Could not stop all Product Warehouse services. See logs\launcher.log for details.' }
    Write-RuntimeLog 'Backend and frontend stopped. PostgreSQL/Redis were left running for the next start.'
}

function Invoke-UninstallCleanup {
    if (-not (Stop-RuntimeProcesses)) { throw 'Could not stop all Product Warehouse services. Uninstall was not completed; see logs\launcher.log for details.' }
    if (Test-Path -LiteralPath $envFile) { try { Import-RuntimeEnv } catch { } }
    $docker = Resolve-DockerPath
    if ($docker -and (Test-Path -LiteralPath $composeFile) -and (Test-Path -LiteralPath $envFile)) {
        $script:dockerPath = $docker
        $probe = Invoke-DockerQuiet -DockerArgs @('info', '--format', '{{.ServerVersion}}')
        if ($probe.ExitCode -eq 0) {
            $downArgs = @('down', '--remove-orphans')
            if ($PurgeData) { $downArgs += '-v' }
            $down = Invoke-ComposeQuiet -ComposeArgs $downArgs
            if ($down.ExitCode -ne 0) { Write-RuntimeLog ("Docker cleanup returned exit {0}; optional volumes may remain." -f $down.ExitCode) 'WARN' }
        } else { Write-RuntimeLog 'Docker is not running during uninstall; skipped container cleanup.' 'WARN' }
    }
    if ($PurgeData) {
        foreach ($target in @($dataDir, $logDir, $envFile)) {
            if (Test-Path -LiteralPath $target) {
                $resolved = [IO.Path]::GetFullPath($target)
                if (-not $resolved.StartsWith($projectDir + [IO.Path]::DirectorySeparatorChar)) { throw 'Refusing to remove path outside installation directory.' }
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
        if (Test-RuntimeReady -Version $expectedVersion) { Write-RuntimeLog ("RUNNING v{0} at http://127.0.0.1:{1}/" -f $expectedVersion, $script:frontendPort) }
        else { Write-RuntimeLog 'NOT RUNNING'; $exitCode = 1 }
    } else {
        Invoke-Start
    }
} catch {
    Write-RuntimeLog ($_.Exception.Message) 'ERROR'
    if ($_.Exception.Message -match '^Windows restart is required to finish first-run preparation') { $exitCode = 3010 }
    else { $exitCode = 1 }
}
exit $exitCode
