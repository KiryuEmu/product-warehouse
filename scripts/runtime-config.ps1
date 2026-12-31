#requires -Version 5.1
# Product Warehouse shared runtime configuration helpers.
# ASCII only: this file is dot-sourced by Windows PowerShell 5.1 launchers.
#
# Design rules:
#   * Keep all existing secrets and explicit non-loopback database URLs.
#   * Prefer configured ports; move only a conflicting or invalid listener.
#   * A port published by this project's own PostgreSQL/Redis container is not
#     a conflict: Docker keeps that container and its named volume.
#   * Update the backend JDBC URL and frontend CORS origins with the chosen
#     ports, using atomic .env replacement and a UTF-8 file without BOM.
#   * A fresh development checkout gets its own random database/Redis/JWT
#     secrets from the checked-in template; an existing .env is never rotated.

function ConvertTo-RuntimePortValue {
    param([AllowNull()]$Value, [int]$Default = 0)
    $parsed = 0
    if ($null -ne $Value -and [int]::TryParse(([string]$Value).Trim(), [ref]$parsed) -and
        $parsed -ge 1 -and $parsed -le 65535) {
        return $parsed
    }
    return $Default
}

function Get-RuntimeEnvMap {
    param([Parameter(Mandatory = $true)][string]$Path)
    $map = @{}
    if (-not (Test-Path -LiteralPath $Path -PathType Leaf)) { return $map }
    foreach ($line in [IO.File]::ReadAllLines($Path, [Text.Encoding]::UTF8)) {
        $trimmed = $line.Trim()
        if (-not $trimmed -or $trimmed.StartsWith('#')) { continue }
        $eq = $trimmed.IndexOf('=')
        if ($eq -lt 1) { continue }
        $key = $trimmed.Substring(0, $eq).Trim()
        $value = $trimmed.Substring($eq + 1).Trim()
        if ($value.Length -ge 2 -and
            (($value.StartsWith('"') -and $value.EndsWith('"')) -or
             ($value.StartsWith("'") -and $value.EndsWith("'")))) {
            $value = $value.Substring(1, $value.Length - 2)
        }
        $map[$key] = $value
    }
    return $map
}

function Set-RuntimeEnvValues {
    param(
        [Parameter(Mandatory = $true)][string]$Path,
        [Parameter(Mandatory = $true)][hashtable]$Values
    )
    if (-not (Test-Path -LiteralPath $Path -PathType Leaf)) { throw "Runtime environment file not found: $Path" }
    $sourceLines = [IO.File]::ReadAllLines($Path, [Text.Encoding]::UTF8)
    foreach ($key in @($Values.Keys)) {
        if ($key -notmatch '^[A-Za-z_][A-Za-z0-9_]*$') { throw "Invalid environment key: $key" }
        $pattern = '^\s*' + [regex]::Escape([string]$key) + '\s*='
        $nextLines = New-Object 'System.Collections.Generic.List[string]'
        $replaced = $false
        foreach ($line in $sourceLines) {
            if ($line -match $pattern) {
                if (-not $replaced) { $nextLines.Add(([string]$key + '=' + [string]$Values[$key])); $replaced = $true }
                continue
            }
            $nextLines.Add($line)
        }
        if (-not $replaced) { $nextLines.Add(([string]$key + '=' + [string]$Values[$key])) }
        $sourceLines = $nextLines.ToArray()
    }
    $text = ($sourceLines -join [Environment]::NewLine) + [Environment]::NewLine
    $temporary = $Path + '.tmp-' + [string]$PID
    try {
        [IO.File]::WriteAllText($temporary, $text, (New-Object Text.UTF8Encoding($false)))
        [IO.File]::Copy($temporary, $Path, $true)
    } finally {
        Remove-Item -LiteralPath $temporary -Force -ErrorAction SilentlyContinue
    }
}

function New-RuntimeSecret {
    param([int]$ByteCount)
    $bytes = New-Object byte[] $ByteCount
    $rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
    try { $rng.GetBytes($bytes) } finally { $rng.Dispose() }
    return -join ($bytes | ForEach-Object { $_.ToString('x2') })
}

function Initialize-RuntimeEnvironmentFile {
    param(
        [Parameter(Mandatory = $true)][string]$Path,
        [Parameter(Mandatory = $true)][string]$TemplatePath
    )
    if (Test-Path -LiteralPath $Path) { return $false }
    if (-not (Test-Path -LiteralPath $TemplatePath -PathType Leaf)) {
        throw "Runtime environment template not found: $TemplatePath"
    }
    $pgPassword = New-RuntimeSecret -ByteCount 24
    $values = @{
        POSTGRES_PASSWORD = $pgPassword
        DB_PASSWORD = $pgPassword
        REDIS_PASSWORD = New-RuntimeSecret -ByteCount 24
        APP_JWT_SECRET = New-RuntimeSecret -ByteCount 48
        APP_WECHAT_CREDENTIAL_KEY = New-RuntimeSecret -ByteCount 32
    }
    $temporary = $Path + '.new-' + [string]$PID
    try {
        $text = [IO.File]::ReadAllText($TemplatePath, [Text.Encoding]::UTF8)
        [IO.File]::WriteAllText($temporary, $text, (New-Object Text.UTF8Encoding($false)))
        Set-RuntimeEnvValues -Path $temporary -Values $values
        [IO.File]::Move($temporary, $Path)
    } finally {
        Remove-Item -LiteralPath $temporary -Force -ErrorAction SilentlyContinue
    }
    return $true
}

function Test-RuntimePortAvailable {
    param([int]$Port)
    if ($Port -lt 1 -or $Port -gt 65535) { return $false }
    try {
        $listeners = [Net.NetworkInformation.IPGlobalProperties]::GetIPGlobalProperties().GetActiveTcpListeners()
        foreach ($endpoint in $listeners) {
            if ([int]$endpoint.Port -eq $Port) { return $false }
        }
    } catch { return $false }
    $listener = $null
    try {
        $listener = New-Object System.Net.Sockets.TcpListener([Net.IPAddress]::Loopback, $Port)
        $listener.Server.ExclusiveAddressUse = $true
        $listener.Start()
        return $true
    } catch { return $false } finally {
        if ($listener) { try { $listener.Stop() } catch { } }
    }
}

function Select-RuntimeAvailablePort {
    param(
        [Parameter(Mandatory = $true)][int]$Preferred,
        [int[]]$Reserved = @()
    )
    $reservedSet = @{}
    foreach ($port in @($Reserved)) { $reservedSet[[int]$port] = $true }
    $start = $Preferred
    if ($start -lt 1024) { $start = 1024 }
    $candidates = @($start..65535) + @(1024..($start - 1))
    foreach ($candidate in $candidates) {
        if ($reservedSet.ContainsKey([int]$candidate)) { continue }
        if (Test-RuntimePortAvailable -Port ([int]$candidate)) { return [int]$candidate }
    }
    throw "No free TCP port was found starting at $Preferred."
}

function Resolve-RuntimePortPlan {
    param(
        [hashtable]$Preferred,
        [hashtable]$Defaults,
        [int[]]$Owned = @()
    )
    $roles = @('postgres', 'redis', 'backend', 'frontend')
    $wanted = @{}
    foreach ($role in $roles) {
        $default = if ($Defaults.ContainsKey($role)) { [int]$Defaults[$role] } else { 0 }
        $raw = if ($Preferred.ContainsKey($role)) { $Preferred[$role] } else { $null }
        $wanted[$role] = ConvertTo-RuntimePortValue -Value $raw -Default $default
        if ($wanted[$role] -lt 1 -or $wanted[$role] -gt 65535) { throw "No default port is defined for runtime role $role." }
    }
    $ownedSet = @{}
    foreach ($port in @($Owned)) { if ($port) { $ownedSet[[int]$port] = $true } }
    $assigned = New-Object 'System.Collections.Generic.HashSet[int]'
    $planned = @{}
    for ($i = 0; $i -lt $roles.Count; $i++) {
        $role = $roles[$i]
        $desired = [int]$wanted[$role]
        $canKeep = (-not $assigned.Contains($desired)) -and
            ($ownedSet.ContainsKey($desired) -or (Test-RuntimePortAvailable -Port $desired))
        if ($canKeep) {
            $chosen = $desired
        } else {
            $future = New-Object 'System.Collections.Generic.List[int]'
            foreach ($used in $assigned) { $future.Add([int]$used) }
            for ($j = $i + 1; $j -lt $roles.Count; $j++) {
                $candidateWanted = [int]$wanted[$roles[$j]]
                if (-not $assigned.Contains($candidateWanted)) { $future.Add($candidateWanted) }
            }
            $chosen = Select-RuntimeAvailablePort -Preferred $desired -Reserved $future.ToArray()
        }
        $planned[$role] = [int]$chosen
        [void]$assigned.Add([int]$chosen)
    }
    return $planned
}

function Update-RuntimeLoopbackJdbcPort {
    param([AllowNull()][string]$Url, [int]$Port)
    if ([string]::IsNullOrWhiteSpace($Url)) {
        return "jdbc:postgresql://127.0.0.1:$Port/management_system"
    }
    $pattern = '^(jdbc:postgresql://(?:127\.0\.0\.1|localhost))(?::\d+)?(/.*)?$'
    $match = [regex]::Match($Url.Trim(), $pattern)
    if (-not $match.Success) { return $Url }
    return $match.Groups[1].Value + ':' + [string]$Port + $match.Groups[2].Value
}

function Update-RuntimeCorsOrigins {
    param([AllowNull()][string]$Current, [int]$FrontendPort)
    $result = New-Object 'System.Collections.Generic.List[string]'
    if (-not [string]::IsNullOrWhiteSpace($Current)) {
        foreach ($raw in $Current.Split(',')) {
            $origin = $raw.Trim()
            if (-not $origin) { continue }
            $match = [regex]::Match($origin, '^(https?)://(127\.0\.0\.1|localhost):\d+/?$')
            if ($match.Success) {
                $origin = $match.Groups[1].Value + '://' + $match.Groups[2].Value + ':' + [string]$FrontendPort
            }
            if (-not ($result -contains $origin)) { $result.Add($origin) }
        }
    }
    foreach ($local in @("http://127.0.0.1:$FrontendPort", "http://localhost:$FrontendPort")) {
        if (-not ($result -contains $local)) { $result.Add($local) }
    }
    return ($result -join ',')
}

function Update-RuntimeEnvironment {
    param(
        [Parameter(Mandatory = $true)][string]$Path,
        [Parameter(Mandatory = $true)][hashtable]$PortKeys,
        [Parameter(Mandatory = $true)][hashtable]$Defaults,
        [int[]]$Owned = @(),
        [switch]$SyncDatabaseUrl,
        [switch]$SyncCors,
        [switch]$SyncViteProxyTarget
    )
    $map = Get-RuntimeEnvMap -Path $Path
    $preferred = @{}
    $previous = @{}
    foreach ($role in @('postgres', 'redis', 'backend', 'frontend')) {
        if (-not $PortKeys.ContainsKey($role)) { throw "Missing environment key mapping for role $role." }
        $key = [string]$PortKeys[$role]
        $raw = if ($map.ContainsKey($key)) { $map[$key] } else { $null }
        $preferred[$role] = $raw
        $previous[$role] = ConvertTo-RuntimePortValue -Value $raw -Default ([int]$Defaults[$role])
    }
    $plan = Resolve-RuntimePortPlan -Preferred $preferred -Defaults $Defaults -Owned $Owned
    $updates = @{}
    foreach ($role in @('postgres', 'redis', 'backend', 'frontend')) {
        $key = [string]$PortKeys[$role]
        $wanted = [string]$plan[$role]
        if (-not $map.ContainsKey($key) -or [string]$map[$key] -ne $wanted) { $updates[$key] = $wanted }
    }
    $frontendPort = [int]$plan['frontend']
    $backendPort = [int]$plan['backend']
    if ($SyncDatabaseUrl) {
        $oldUrl = if ($map.ContainsKey('DB_URL')) { [string]$map['DB_URL'] } else { '' }
        $newUrl = Update-RuntimeLoopbackJdbcPort -Url $oldUrl -Port ([int]$plan['postgres'])
        if (-not $map.ContainsKey('DB_URL') -or $oldUrl -ne $newUrl) { $updates['DB_URL'] = $newUrl }
    }
    if ($SyncCors) {
        $oldCors = if ($map.ContainsKey('APP_CORS_ALLOWED_ORIGINS')) { [string]$map['APP_CORS_ALLOWED_ORIGINS'] } else { '' }
        $newCors = Update-RuntimeCorsOrigins -Current $oldCors -FrontendPort $frontendPort
        if (-not $map.ContainsKey('APP_CORS_ALLOWED_ORIGINS') -or $oldCors -ne $newCors) { $updates['APP_CORS_ALLOWED_ORIGINS'] = $newCors }
    }
    if ($SyncViteProxyTarget) {
        $newTarget = 'http://127.0.0.1:' + [string]$backendPort
        if (-not $map.ContainsKey('VITE_PROXY_TARGET') -or [string]$map['VITE_PROXY_TARGET'] -ne $newTarget) {
            $updates['VITE_PROXY_TARGET'] = $newTarget
        }
    }
    if ($updates.Count -gt 0) { Set-RuntimeEnvValues -Path $Path -Values $updates }
    return [pscustomobject]@{
        Ports = $plan
        PreviousPorts = $previous
        Changed = ($updates.Count -gt 0)
        UpdatedKeys = @($updates.Keys | Sort-Object)
    }
}

function Get-RuntimeOwnedPublishedPorts {
    param(
        [Parameter(Mandatory = $true)][string]$DockerPath,
        [Parameter(Mandatory = $true)][string]$ProjectName,
        [string[]]$Services = @()
    )
    if (-not $DockerPath -or -not (Test-Path -LiteralPath $DockerPath -PathType Leaf)) { return @() }
    $old = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    try {
        $idOutput = (& $DockerPath 'ps' '-q' 2>$null | Out-String)
        if ($LASTEXITCODE -ne 0) { return @() }
        $ports = New-Object 'System.Collections.Generic.List[int]'
        foreach ($rawId in ($idOutput -split '\r?\n')) {
            $containerId = $rawId.Trim()
            if (-not $containerId) { continue }
            $json = (& $DockerPath 'inspect' $containerId 2>$null | Out-String)
            if ($LASTEXITCODE -ne 0) { continue }
            try {
                $parsed = @($json | ConvertFrom-Json)
                if ($parsed.Count -lt 1) { continue }
                $container = $parsed[0]
                $labels = $container.Config.Labels
                $projectProp = $labels.PSObject.Properties['com.docker.compose.project']
                $serviceProp = $labels.PSObject.Properties['com.docker.compose.service']
                if (-not $projectProp -or [string]$projectProp.Value -ne $ProjectName) { continue }
                $service = if ($serviceProp) { [string]$serviceProp.Value } else { '' }
                if (@($Services).Count -gt 0 -and -not (@($Services) -contains $service)) { continue }
                foreach ($property in $container.NetworkSettings.Ports.PSObject.Properties) {
                    foreach ($binding in @($property.Value)) {
                        if (-not $binding -or -not $binding.HostPort) { continue }
                        $port = ConvertTo-RuntimePortValue -Value $binding.HostPort -Default 0
                        if ($port -gt 0 -and -not $ports.Contains($port)) { $ports.Add($port) }
                    }
                }
            } catch { continue }
        }
        return @($ports.ToArray() | Sort-Object -Unique)
    } catch { return @() } finally { $ErrorActionPreference = $old }
}

# v0.24.0: shared Docker Desktop discovery and CLI environment helpers.
# Docker Desktop installs per-user by default, and the CLI/plugin folders vary
# by release. Keep discovery in one place so first-install setup and every
# launcher agree, including when the process inherited an old PATH.
function Merge-RuntimePathList {
    param(
        [AllowNull()][AllowEmptyString()][string]$Current = '',
        [AllowNull()][string[]]$Entries = @(),
        [string]$Separator = ';'
    )
    $items = New-Object 'System.Collections.Generic.List[string]'
    $all = @()
    if ($Current) { $all += @($Current.Split([char]$Separator)) }
    if ($Entries) { $all += @($Entries) }
    foreach ($raw in $all) {
        if ($null -eq $raw) { continue }
        $value = ([string]$raw).Trim().Trim('"')
        if (-not $value) { continue }
        $normalized = $value.TrimEnd('\', '/')
        $duplicate = $false
        foreach ($existing in $items) {
            if ($existing.TrimEnd('\', '/') -ieq $normalized) { $duplicate = $true; break }
        }
        if (-not $duplicate) { $items.Add($value) }
    }
    return ($items -join $Separator)
}

function Get-RuntimeDockerDesktopExecutable {
    param(
        [AllowEmptyString()][string]$Preferred = '',
        [AllowNull()][string[]]$SearchRoots = @(),
        [switch]$SkipRegistry
    )
    if ($Preferred) {
        if (Test-Path -LiteralPath $Preferred -PathType Leaf) {
            return [IO.Path]::GetFullPath($Preferred)
        }
        return ''
    }
    $roots = New-Object 'System.Collections.Generic.List[string]'
    if ($SearchRoots -and @($SearchRoots).Count -gt 0) {
        foreach ($root in @($SearchRoots)) {
            if ($root -and -not $roots.Contains([string]$root)) { $roots.Add([string]$root) }
        }
    }
    else {
        foreach ($root in @(
            $env:ProgramFiles,
            $env:ProgramW6432,
            $env:LOCALAPPDATA
        )) {
            if ($root -and -not $roots.Contains([string]$root)) { $roots.Add([string]$root) }
        }
    }
    $candidates = New-Object 'System.Collections.Generic.List[string]'
    foreach ($root in $roots) {
        foreach ($relative in @(
            'Docker\Docker\Docker Desktop.exe',
            'Programs\DockerDesktop\Docker Desktop.exe',
            'DockerDesktop\Docker Desktop.exe'
        )) { $candidates.Add((Join-Path $root $relative)) }
    }
    if (-not $SkipRegistry) {
        foreach ($pattern in @(
            'HKLM:\SOFTWARE\Microsoft\Windows\CurrentVersion\Uninstall\*',
            'HKLM:\SOFTWARE\WOW6432Node\Microsoft\Windows\CurrentVersion\Uninstall\*',
            'HKCU:\SOFTWARE\Microsoft\Windows\CurrentVersion\Uninstall\*'
        )) {
            try {
                $entries = @(Get-ItemProperty -Path $pattern -ErrorAction SilentlyContinue |
                    Where-Object {
                        $_.PSObject.Properties['DisplayName'] -and
                        ([string]$_.DisplayName -match '^Docker Desktop')
                    })
                foreach ($entry in $entries) {
                    $iconProperty = $entry.PSObject.Properties['DisplayIcon']
                    if ($iconProperty -and $iconProperty.Value) {
                        $rawIcon = [string]$iconProperty.Value
                        $icon = if ($rawIcon -match '^\s*"([^"]+)"') { $Matches[1] } else { ($rawIcon -split ',')[0].Trim() }
                        if ($icon -match '\.exe$') { $candidates.Add($icon) }
                        elseif ($icon) { $candidates.Add((Join-Path $icon 'Docker Desktop.exe')) }
                    }
                    $locationProperty = $entry.PSObject.Properties['InstallLocation']
                    if ($locationProperty -and $locationProperty.Value) {
                        $candidates.Add((Join-Path ([string]$locationProperty.Value) 'Docker Desktop.exe'))
                    }
                }
            }
            catch { }
        }
    }
    foreach ($path in $candidates) {
        if ($path -and (Test-Path -LiteralPath $path -PathType Leaf)) {
            return [IO.Path]::GetFullPath($path)
        }
    }
    return ''
}

function Get-RuntimeDockerCliCandidates {
    param([AllowEmptyString()][string]$DesktopPath = '')
    $candidates = New-Object 'System.Collections.Generic.List[string]'
    if ($DesktopPath) {
        $desktopDir = Split-Path -Parent $DesktopPath
        foreach ($relative in @('resources\bin\docker.exe', 'bin\docker.exe')) {
            $candidates.Add((Join-Path $desktopDir $relative))
        }
    }
    foreach ($root in @($env:ProgramFiles, $env:ProgramW6432)) {
        if ($root) {
            $candidates.Add((Join-Path $root 'Docker\Docker\resources\bin\docker.exe'))
            $candidates.Add((Join-Path $root 'Docker\resources\bin\docker.exe'))
            $candidates.Add((Join-Path $root 'Docker\cli-bin\docker.exe'))
        }
    }
    if ($env:LOCALAPPDATA) {
        foreach ($relative in @(
            'Docker\Docker\resources\bin\docker.exe',
            'Programs\DockerDesktop\resources\bin\docker.exe',
            'Programs\DockerDesktop\bin\docker.exe',
            'Programs\Docker\Docker\resources\bin\docker.exe',
            'Docker\cli-bin\docker.exe'
        )) { $candidates.Add((Join-Path $env:LOCALAPPDATA $relative)) }
    }
    if ($env:USERPROFILE) { $candidates.Add((Join-Path $env:USERPROFILE '.docker\bin\docker.exe')) }
    if ($env:ProgramData) { $candidates.Add((Join-Path $env:ProgramData 'Docker\Docker\resources\bin\docker.exe')) }
    return @($candidates)
}

function Resolve-RuntimeDockerCli {
    param(
        [AllowEmptyString()][string]$Preferred = '',
        [AllowEmptyString()][string]$DesktopPath = '',
        [switch]$SkipRegistry
    )
    if ($Preferred) {
        if (Test-Path -LiteralPath $Preferred -PathType Leaf) { return [IO.Path]::GetFullPath($Preferred) }
        $explicit = Get-Command $Preferred -ErrorAction SilentlyContinue
        if ($explicit -and $explicit.Source) { return [string]$explicit.Source }
        return ''
    }
    if (-not $DesktopPath -and -not $SkipRegistry) {
        $DesktopPath = Get-RuntimeDockerDesktopExecutable
    }
    if ($DesktopPath) {
        foreach ($path in @(Get-RuntimeDockerCliCandidates -DesktopPath $DesktopPath)) {
            if ($path -and (Test-Path -LiteralPath $path -PathType Leaf)) { return [IO.Path]::GetFullPath($path) }
        }
    }
    foreach ($name in @('docker.exe', 'docker.cmd', 'docker')) {
        $candidate = Get-Command $name -ErrorAction SilentlyContinue
        if ($candidate -and $candidate.Source) { return [string]$candidate.Source }
    }
    foreach ($path in @(Get-RuntimeDockerCliCandidates)) {
        if ($path -and (Test-Path -LiteralPath $path -PathType Leaf)) { return [IO.Path]::GetFullPath($path) }
    }
    return ''
}

function Find-RuntimeDockerDesktopPlugin {
    param(
        [AllowEmptyString()][string]$DesktopPath = '',
        [AllowEmptyString()][string]$DockerCli = ''
    )
    $candidates = New-Object 'System.Collections.Generic.List[string]'
    if ($DesktopPath) {
        $desktopDir = Split-Path -Parent $DesktopPath
        foreach ($relative in @('cli-plugins', 'resources\cli-plugins', 'resources\bin\cli-plugins', 'bin\cli-plugins')) {
            $candidates.Add((Join-Path $desktopDir $relative))
        }
        $parent = Split-Path -Parent $desktopDir
        if ($parent) { $candidates.Add((Join-Path $parent 'cli-plugins')) }
    }
    if ($DockerCli) {
        $bin = Split-Path -Parent $DockerCli
        $candidates.Add((Join-Path $bin 'cli-plugins'))
        $parent = Split-Path -Parent $bin
        if ($parent) {
            $candidates.Add((Join-Path $parent 'cli-plugins'))
            $candidates.Add((Join-Path $parent 'plugins'))
        }
    }
    if ($env:ProgramFiles) { $candidates.Add((Join-Path $env:ProgramFiles 'Docker\cli-plugins')) }
    if ($env:LOCALAPPDATA) {
        foreach ($relative in @('Programs\DockerDesktop\resources\cli-plugins', 'Docker\cli-plugins', 'Docker\Docker\resources\cli-plugins')) {
            $candidates.Add((Join-Path $env:LOCALAPPDATA $relative))
        }
    }
    if ($env:USERPROFILE) { $candidates.Add((Join-Path $env:USERPROFILE '.docker\cli-plugins')) }
    if ($env:ProgramData) { $candidates.Add((Join-Path $env:ProgramData 'Docker\cli-plugins')) }
    if ($env:DOCKER_CLI_PLUGINS_EXTRA_DIRS) {
        foreach ($entry in @($env:DOCKER_CLI_PLUGINS_EXTRA_DIRS -split ';')) {
            if ($entry.Trim()) { $candidates.Add($entry.Trim()) }
        }
    }
    foreach ($dir in $candidates) {
        if ($dir -and (Test-Path -LiteralPath $dir -PathType Container)) {
            $plugin = Get-ChildItem -LiteralPath $dir -Filter 'docker-desktop.exe' -File -ErrorAction SilentlyContinue | Select-Object -First 1
            if ($plugin) { return [IO.Path]::GetFullPath($dir) }
        }
    }
    if ($DesktopPath) {
        $root = Split-Path -Parent $DesktopPath
        if (Test-Path -LiteralPath $root -PathType Container) {
            $plugin = Get-ChildItem -LiteralPath $root -Filter 'docker-desktop.exe' -File -Recurse -ErrorAction SilentlyContinue | Select-Object -First 1
            if ($plugin) { return [IO.Path]::GetFullPath($plugin.DirectoryName) }
        }
    }
    return ''
}

function Set-RuntimeDockerCliEnvironment {
    param(
        [Parameter(Mandatory = $true)][string]$DockerCli,
        [AllowEmptyString()][string]$DockerDesktop = '',
        [AllowEmptyString()][string]$PluginDirectory = '',
        [switch]$Persist
    )
    $cliDir = Split-Path -Parent $DockerCli
    if (-not $PluginDirectory) {
        $PluginDirectory = Find-RuntimeDockerDesktopPlugin -DesktopPath $DockerDesktop -DockerCli $DockerCli
    }
    $oldPath = [string]$env:Path
    $newPath = Merge-RuntimePathList -Current $oldPath -Entries @($cliDir)
    $env:Path = $newPath
    if ($PluginDirectory) {
        $oldExtra = [string]$env:DOCKER_CLI_PLUGINS_EXTRA_DIRS
        $env:DOCKER_CLI_PLUGINS_EXTRA_DIRS = Merge-RuntimePathList -Current $oldExtra -Entries @($PluginDirectory)
    }
    if ($Persist) {
        $userPath = [Environment]::GetEnvironmentVariable('Path', 'User')
        $mergedUserPath = Merge-RuntimePathList -Current ([string]$userPath) -Entries @($cliDir)
        if ($mergedUserPath -ne [string]$userPath) {
            [Environment]::SetEnvironmentVariable('Path', $mergedUserPath, 'User')
        }
        if ($PluginDirectory) {
            $userExtra = [Environment]::GetEnvironmentVariable('DOCKER_CLI_PLUGINS_EXTRA_DIRS', 'User')
            $mergedUserExtra = Merge-RuntimePathList -Current ([string]$userExtra) -Entries @($PluginDirectory)
            if ($mergedUserExtra -ne [string]$userExtra) {
                [Environment]::SetEnvironmentVariable('DOCKER_CLI_PLUGINS_EXTRA_DIRS', $mergedUserExtra, 'User')
            }
        }
    }
    return [pscustomobject]@{
        DockerCli = $DockerCli
        CliDirectory = $cliDir
        DockerDesktop = $DockerDesktop
        PluginDirectory = $PluginDirectory
        PathChanged = ($newPath -ne $oldPath)
    }
}
