#requires -Version 5.1
# Pre-overlay stop helper for the installer.
# The previously installed code may be older than this package, so this helper
# must not dot-source or trust the installed one-click-start.ps1. It identifies
# only this installation's Java/Node services by recorded PID, executable name,
# configured port and (when the PID files were already removed) HTTP identity.
# If a same-user service runs with a higher integrity level, it requests UAC and
# retries itself elevated instead of reporting success while the files remain locked.
[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)][string]$InstallRoot,
    [switch]$Elevated
)
$ErrorActionPreference = 'Stop'
$root = [IO.Path]::GetFullPath($InstallRoot).TrimEnd('\')
if (-not (Test-Path -LiteralPath $root -PathType Container)) { throw "Installation directory not found: $root" }
$logDir = Join-Path $root 'logs'
$logFile = Join-Path $logDir 'pre-upgrade-stop.log'
$runDir = Join-Path $root 'data\run'
$envFile = Join-Path $root '.env'
$script:agentToken = ''
if (Test-Path -LiteralPath $envFile -PathType Leaf) {
    $tokenLine = Get-Content -LiteralPath $envFile -ErrorAction SilentlyContinue | Where-Object { $_ -match '^\s*APP_NETWORK_AGENT_TOKEN\s*=' } | Select-Object -First 1
    if ($tokenLine) { $script:agentToken = ([string]$tokenLine -replace '^\s*APP_NETWORK_AGENT_TOKEN\s*=\s*', '').Trim().Trim('"').Trim("'") }
}

function Write-StopLog {
    param([string]$Message, [string]$Level = 'INFO')
    $line = '{0} [{1}] {2}' -f (Get-Date -Format 'yyyy-MM-dd HH:mm:ss'), $Level, $Message
    try {
        if (-not (Test-Path -LiteralPath $logDir)) { New-Item -ItemType Directory -Path $logDir -Force | Out-Null }
        Add-Content -LiteralPath $logFile -Value $line -Encoding UTF8
    } catch { }
    Write-Host $line
}

function Test-IsElevated {
    $identity = [Security.Principal.WindowsIdentity]::GetCurrent()
    $principal = New-Object Security.Principal.WindowsPrincipal($identity)
    return $principal.IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator)
}

function Get-PortSetting {
    param([string]$Key, [int]$Default)
    if (Test-Path -LiteralPath $envFile -PathType Leaf) {
        $line = Get-Content -LiteralPath $envFile -ErrorAction SilentlyContinue | Where-Object { $_ -match ('^\s*' + [regex]::Escape($Key) + '\s*=') } | Select-Object -First 1
        if ($line -and ([string]$line) -match '^\s*[^=]+=\s*"?(\d+)"?\s*$') { return [int]$Matches[1] }
    }
    return $Default
}

function Get-ListeningProcessIds {
    param([int]$Port)
    try {
        return @(Get-NetTCPConnection -State Listen -LocalPort $Port -ErrorAction SilentlyContinue |
            Select-Object -ExpandProperty OwningProcess -Unique | Where-Object { $_ -gt 0 })
    } catch { return @() }
}

function Test-ProductEndpoint {
    param([int]$Port, [string]$Kind)
    $old = $ErrorActionPreference
    $ErrorActionPreference = 'Stop'
    try {
        $path = if ($Kind -eq 'backend') { '/actuator/info' } elseif ($Kind -eq 'agent') { '/control/health' } else { '/' }
        $request = @{ Uri = ('http://127.0.0.1:{0}{1}' -f $Port, $path); UseBasicParsing = $true; TimeoutSec = 3 }
        if ($Kind -eq 'agent') { $request.Headers = @{ Authorization = ('Bearer ' + $script:agentToken) } }
        $response = Invoke-WebRequest @request
        $text = $response.Content
        if ($text -is [byte[]]) { $text = [Text.Encoding]::UTF8.GetString($text) }
        if ($Kind -eq 'backend') {
            return (([string]$text) -match '"name"\s*:\s*"Product Warehouse"' -and ([string]$text) -match '"version"\s*:\s*"\d+\.\d+\.')
        }
        if ($Kind -eq 'agent') { return ([string]$text -match '"ok"\s*:\s*true') }
        return (([string]$text) -match '<div id="app">' -and ([string]$text) -match 'src="/assets/index-')
    } catch {
        return $false
    } finally {
        $ErrorActionPreference = $old
    }
}

$backendPort = Get-PortSetting 'SERVER_PORT' 8080
$frontendPort = Get-PortSetting 'FRONTEND_PORT' 5173
$services = @(
    @{ Name = 'backend'; ProcessName = 'java'; Pattern = 'product-warehouse-backend-.*\.jar'; Port = $backendPort },
    @{ Name = 'frontend'; ProcessName = 'node'; Pattern = 'frontend-server\.mjs'; Port = $frontendPort },
    @{ Name = 'agent'; ProcessName = 'java'; Pattern = 'pw-auth-agent\.jar'; Port = (Get-PortSetting 'PW_AGENT_CONTROL_PORT' 18444) }
)
$script:candidates = @{}

function Add-Candidate {
    param([int]$ProcessId, [string]$Name, [string]$Source)
    if ($script:candidates.ContainsKey($ProcessId)) { return }
    $script:candidates[$ProcessId] = @{ Name = $Name; Source = $Source }
}

function Stop-NativeMySql {
    # v0.25+ keeps the database inside the installation directory as an ordinary
    # user process. Stop only a PID whose executable is actually this copy.
    $mysqlBin = Join-Path $root 'runtime\mysql\bin'
    if (-not (Test-Path -LiteralPath (Join-Path $mysqlBin 'mysqld.exe') -PathType Leaf)) { return $true }
    $mysqlPidFile = Join-Path $runDir 'mysql.pid'
    if (-not (Test-Path -LiteralPath $mysqlPidFile -PathType Leaf)) { return $true }
    $recorded = 0
    $raw = Get-Content -LiteralPath $mysqlPidFile -ErrorAction SilentlyContinue | Select-Object -First 1
    if (-not [int]::TryParse([string]$raw, [ref]$recorded) -or $recorded -le 0) { return $true }
    $process = Get-Process -Id $recorded -ErrorAction SilentlyContinue
    if (-not $process) {
        Remove-Item -LiteralPath $mysqlPidFile -Force -ErrorAction SilentlyContinue
        return $true
    }
    $owned = $false
    try {
        $cim = Get-CimInstance -ClassName Win32_Process -Filter ('ProcessId = {0}' -f $recorded) -ErrorAction Stop
        if ($cim.Name -ieq 'mysqld.exe' -and $cim.ExecutablePath -and $cim.ExecutablePath.StartsWith($root + '\runtime\mysql\', [StringComparison]::OrdinalIgnoreCase)) { $owned = $true }
    } catch { }
    if (-not $owned) {
        Write-StopLog ("Ignored stale mysql.pid ({0}): the process is not verifiably this installation's MySQL server." -f $recorded) 'WARN'
        return $true
    }
    $adminPassword = ''
    $mysqlPort = '3306'
    if (Test-Path -LiteralPath $envFile -PathType Leaf) {
        foreach ($line in @(Get-Content -LiteralPath $envFile -ErrorAction SilentlyContinue)) {
            if ([string]$line -match '^\s*DB_ADMIN_PASSWORD=(.*)$') { $adminPassword = $Matches[1].Trim().Trim('"') }
            if ([string]$line -match '^\s*DB_PORT=(\d+)\s*$') { $mysqlPort = $Matches[1] }
        }
    }
    Write-StopLog ("Stopping native MySQL process {0}..." -f $recorded)
    $oldPassword = $env:MYSQL_PWD
    try {
        $env:MYSQL_PWD = $adminPassword
        $adminExe = Join-Path $mysqlBin 'mysqladmin.exe'
        if (Test-Path -LiteralPath $adminExe -PathType Leaf) {
            & $adminExe --no-defaults --protocol=TCP --host=127.0.0.1 "--port=$mysqlPort" --user=root --connect-timeout=3 shutdown 2>&1 | Out-Host
            $deadline = (Get-Date).AddSeconds(15)
            while ((Get-Date) -lt $deadline -and (Get-Process -Id $recorded -ErrorAction SilentlyContinue)) { Start-Sleep -Milliseconds 300 }
        }
    } catch {
        Write-StopLog ("Graceful MySQL shutdown returned: {0}" -f $_.Exception.Message) 'WARN'
    } finally {
        if ($null -eq $oldPassword) { Remove-Item Env:\MYSQL_PWD -ErrorAction SilentlyContinue } else { $env:MYSQL_PWD = $oldPassword }
    }
    if (Get-Process -Id $recorded -ErrorAction SilentlyContinue) {
        # The verified process is this installation's private mysqld; a bounded
        # forced stop is still safer than overlaying binaries it has mapped.
        try {
            $killer = Start-Process -FilePath (Join-Path $env:WINDIR 'System32\taskkill.exe') -ArgumentList @('/PID', [string]$recorded, '/T', '/F') -WindowStyle Hidden -PassThru -Wait
            Start-Sleep -Seconds 1
        } catch { Write-StopLog ("Could not stop native MySQL: {0}" -f $_.Exception.Message) 'ERROR' }
    }
    if (Get-Process -Id $recorded -ErrorAction SilentlyContinue) {
        Write-StopLog ("Native MySQL process {0} is still running; program files were not replaced." -f $recorded) 'ERROR'
        return $false
    }
    Remove-Item -LiteralPath $mysqlPidFile -Force -ErrorAction SilentlyContinue
    Write-StopLog ("Stopped native MySQL process {0}; database files were preserved." -f $recorded)
    return $true
}

function Stop-LegacyDockerInfrastructure {
    # Older releases may have this installation's private PostgreSQL/Redis
    # containers still running. Stopping them is best-effort: a migrated native
    # installation must never require Docker to be installed or running again.
    $legacyCompose = Join-Path $root 'server\docker-compose.runtime.yml'
    if (-not (Test-Path -LiteralPath $legacyCompose -PathType Leaf)) { return }
    $project = 'product-warehouse-installed'
    if (Test-Path -LiteralPath $envFile -PathType Leaf) {
        foreach ($line in @(Get-Content -LiteralPath $envFile -ErrorAction SilentlyContinue)) {
            if ([string]$line -match '^\s*APP_COMPOSE_PROJECT_NAME=([A-Za-z0-9_.-]+)\s*$') { $project = $Matches[1] }
        }
    }
    if ($project -notmatch '^[A-Za-z0-9][A-Za-z0-9_.-]*$') { return }
    try {
        $dockerCommand = Get-Command docker.exe, docker.cmd, docker -ErrorAction SilentlyContinue | Select-Object -First 1
        if (-not $dockerCommand) { Write-StopLog 'Legacy Docker CLI not found; no old containers were stopped.' 'WARN'; return }
        Write-StopLog ("Stopping legacy container services for project '{0}' (named volumes are preserved)..." -f $project)
        $previous = $ErrorActionPreference
        $ErrorActionPreference = 'Continue'
        try { $output = (& $dockerCommand.Source compose -p $project --env-file $envFile -f $legacyCompose down --remove-orphans 2>&1 | Out-String) } finally { $ErrorActionPreference = $previous }
        $dockerExit = $LASTEXITCODE
        foreach ($line in @($output -split "`r?`n")) { if ($line.Trim()) { Write-StopLog ('  ' + $line.Trim()) } }
        if ($dockerExit -ne 0) { Write-StopLog ("Legacy container cleanup returned exit {0}; install can continue without Docker." -f $dockerExit) 'WARN' }
    } catch {
        Write-StopLog ("Legacy container cleanup was skipped: {0}" -f $_.Exception.Message) 'WARN'
    }
}

try {
    # Normal upgrades still have the PID files written by the previous runtime.
    foreach ($service in $services) {
        $pidFile = Join-Path $runDir ($service.Name + '.pid')
        if (-not (Test-Path -LiteralPath $pidFile -PathType Leaf)) { continue }
        $recorded = 0
        $raw = Get-Content -LiteralPath $pidFile -ErrorAction SilentlyContinue | Select-Object -First 1
        if (-not [int]::TryParse([string]$raw, [ref]$recorded) -or $recorded -le 0) { continue }
        $process = Get-Process -Id $recorded -ErrorAction SilentlyContinue
        if (-not $process -or $process.ProcessName -ine $service.ProcessName) { continue }
        $owned = $false
        try {
            $cim = Get-CimInstance -ClassName Win32_Process -Filter ('ProcessId = {0}' -f $recorded) -ErrorAction Stop
            if ($cim.CommandLine -and $cim.CommandLine -match $service.Pattern) { $owned = $true }
            if ($cim.ExecutablePath -and $cim.ExecutablePath.StartsWith($root + '\', [StringComparison]::OrdinalIgnoreCase)) { $owned = $true }
        } catch { }
        if (-not $owned -and ((Get-ListeningProcessIds $service.Port) -contains $recorded)) { $owned = $true }
        if ($owned) { Add-Candidate $recorded $service.Name 'recorded PID' }
        else { Write-StopLog ("Ignored stale {0}.pid ({1}): the process is not verifiably this installation's service." -f $service.Name, $recorded) 'WARN' }
    }

    # v0.24.0 could delete PID files after a failed taskkill. Recover ownership
    # from the configured listeners, but only when process kind and HTTP identity both match.
    foreach ($service in $services) {
        foreach ($listenerPid in @(Get-ListeningProcessIds $service.Port)) {
            if ($script:candidates.ContainsKey($listenerPid)) { continue }
            $process = Get-Process -Id $listenerPid -ErrorAction SilentlyContinue
            if (-not $process -or $process.ProcessName -ine $service.ProcessName) { continue }
            if (Test-ProductEndpoint -Port $service.Port -Kind $service.Name) {
                Add-Candidate $listenerPid $service.Name ("verified {0} listener on port {1}" -f $service.Name, $service.Port)
            }
        }
    }

    if ($script:candidates.Count -eq 0) { Write-StopLog 'No running Product Warehouse backend, frontend or authentication agent process was found.' }

    foreach ($processId in @($script:candidates.Keys)) {
        $candidate = $script:candidates[$processId]
        Write-StopLog ("Stopping {0} process {1} ({2})..." -f $candidate.Name, $processId, $candidate.Source)
        $killExit = -1
        try {
            $killer = Start-Process -FilePath (Join-Path $env:WINDIR 'System32\taskkill.exe') -ArgumentList @('/PID', [string]$processId, '/T', '/F') -WindowStyle Hidden -PassThru -Wait
            $killExit = $killer.ExitCode
        } catch { Write-StopLog ("taskkill could not be started: {0}" -f $_.Exception.Message) 'WARN' }
        if ($killExit -eq 0) {
            $deadline = (Get-Date).AddSeconds(8)
            while ((Get-Date) -lt $deadline -and (Get-Process -Id $processId -ErrorAction SilentlyContinue)) { Start-Sleep -Milliseconds 250 }
        }
        if (Get-Process -Id $processId -ErrorAction SilentlyContinue) {
            Write-StopLog ("Could not stop {0} process {1} with the current permissions (taskkill exit {2})." -f $candidate.Name, $processId, $killExit) 'WARN'
        } else {
            Write-StopLog ("Stopped {0} process {1}." -f $candidate.Name, $processId)
            Remove-Item -LiteralPath (Join-Path $runDir ($candidate.Name + '.pid')) -Force -ErrorAction SilentlyContinue
        }
    }

    $remaining = @($script:candidates.Keys | Where-Object { Get-Process -Id $_ -ErrorAction SilentlyContinue })
    if ($remaining.Count -gt 0 -and -not ($Elevated -or (Test-IsElevated))) {
        Write-StopLog 'Administrator permission is required to stop the elevated service. Requesting Windows elevation...' 'WARN'
        $powerShell = Join-Path $env:WINDIR 'System32\WindowsPowerShell\v1.0\powershell.exe'
        $arguments = @(
            '-NoLogo', '-NoProfile', '-ExecutionPolicy', 'Bypass',
            '-File', ('"{0}"' -f $PSCommandPath),
            '-InstallRoot', ('"{0}"' -f $root), '-Elevated'
        )
        try {
            $child = Start-Process -FilePath $powerShell -Verb RunAs -ArgumentList $arguments -WindowStyle Hidden -PassThru -Wait
            Write-StopLog ("Elevated stop helper finished with exit code {0}." -f $child.ExitCode)
        } catch {
            Write-StopLog ("Windows elevation was cancelled or unavailable: {0}" -f $_.Exception.Message) 'ERROR'
        }
        Start-Sleep -Milliseconds 500
        $remaining = @($script:candidates.Keys | Where-Object { Get-Process -Id $_ -ErrorAction SilentlyContinue })
    }

    if ($remaining.Count -gt 0) {
        Write-StopLog ("Still running after stop attempts: {0}. Close Product Warehouse or run the installer as administrator and retry. Program files were not replaced." -f ($remaining -join ', ')) 'ERROR'
        exit 1
    }
    Stop-LegacyDockerInfrastructure
    if (-not (Stop-NativeMySql)) { exit 1 }
    Write-StopLog 'All Product Warehouse backend, frontend, authentication agent and native database processes are stopped; upgrade can proceed safely.'
    exit 0
} catch {
    Write-StopLog ("Upgrade stop failed: {0}" -f $_.Exception.Message) 'ERROR'
    exit 1
}
