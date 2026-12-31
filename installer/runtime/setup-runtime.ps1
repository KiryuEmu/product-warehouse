#requires -Version 5.1
<#
First-install host preparation for Product Warehouse.

The desktop package still runs as a per-user application. Only the host setup
step asks for UAC when Windows features, WSL, or Docker Desktop must be changed.
An existing compatible Docker daemon (for example a maintained WSL Docker
service) is used as-is: this script never installs Docker Desktop over a working
daemon.

Exit codes used by the installer and launcher:
  0    Docker + Compose v2 are ready
  3010 an action performed by this setup requires Windows to restart;
       launch Product Warehouse again afterwards
  5    the UAC prompt was cancelled or elevation was unavailable
  1    setup failed; details are in logs\setup-runtime.log
#>
[CmdletBinding()]
param(
    [switch]$CheckOnly,
    [switch]$EnsureReady,
    [switch]$AcceptDockerLicense,
    [switch]$ElevatedWorker,
    [switch]$SkipDockerInstall,
    [switch]$Quiet,
    [ValidateRange(10, 1800)]
    [int]$DockerTimeoutSeconds = 300,
    [string]$LogPath = '',
    [string]$DockerCommand = '',
    [string]$DockerDesktopPath = '',
    [string]$DockerInstallerPath = ''
)

$ErrorActionPreference = 'Stop'
$script:SetupQuiet = [bool]$Quiet
$script:SetupDockerOverride = $DockerCommand
$script:SetupDesktopOverride = $DockerDesktopPath
$script:SetupInstallerOverride = $DockerInstallerPath
$script:WslFeatureNames = @(
    'Microsoft-Windows-Subsystem-Linux',
    'VirtualMachinePlatform'
)
$script:DockerInstallerUrl = 'https://desktop.docker.com/win/main/amd64/Docker%20Desktop%20Installer.exe'
$runtimeHelper = Join-Path $PSScriptRoot 'runtime-config.ps1'
if (-not (Test-Path -LiteralPath $runtimeHelper -PathType Leaf)) {
    $runtimeHelper = Join-Path (Split-Path -Parent (Split-Path -Parent $PSScriptRoot)) 'scripts\runtime-config.ps1'
}
if (-not (Test-Path -LiteralPath $runtimeHelper -PathType Leaf)) {
    throw 'Shared runtime-config.ps1 is missing. Please reinstall Product Warehouse.'
}
. $runtimeHelper

if ($LogPath) {
    $script:SetupLogPath = [IO.Path]::GetFullPath($LogPath)
}
else {
    $candidateRoot = Split-Path -Parent $PSScriptRoot
    if ((Test-Path -LiteralPath (Join-Path $candidateRoot 'VERSION')) -and
        (Test-Path -LiteralPath (Join-Path $candidateRoot 'scripts'))) {
        $candidateLogDir = Join-Path $candidateRoot 'logs'
    }
    else {
        $candidateLogDir = Join-Path $env:TEMP 'ProductWarehouse'
    }
    $script:SetupLogPath = Join-Path $candidateLogDir 'setup-runtime.log'
}

function Write-SetupLog {
    param(
        [Parameter(Mandatory = $true)][string]$Message,
        [ValidateSet('INFO', 'WARN', 'ERROR')][string]$Level = 'INFO'
    )
    $line = '{0} [{1}] {2}' -f (Get-Date).ToString('yyyy-MM-dd HH:mm:ss'), $Level, $Message
    try {
        $parent = Split-Path -Parent $script:SetupLogPath
        if ($parent -and -not (Test-Path -LiteralPath $parent)) {
            New-Item -ItemType Directory -Path $parent -Force | Out-Null
        }
        Add-Content -LiteralPath $script:SetupLogPath -Value $line -Encoding UTF8
    }
    catch { }
    if (-not $script:SetupQuiet) {
        Write-Host ('[setup-runtime] {0}' -f $Message)
    }
}

function Invoke-SetupNative {
    param(
        [Parameter(Mandatory = $true)][string]$FilePath,
        [string[]]$Arguments = @()
    )
    $old = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    try {
        $global:LASTEXITCODE = 0
        $raw = & $FilePath @Arguments 2>&1 | Out-String
        $code = $LASTEXITCODE
        if ($null -eq $code) { $code = 0 }
        return [pscustomobject]@{ ExitCode = [int]$code; Output = ([string]$raw).Trim() }
    }
    catch {
        return [pscustomobject]@{ ExitCode = 1; Output = $_.Exception.Message }
    }
    finally { $ErrorActionPreference = $old }
}

function Test-SetupAdministrator {
    $identity = [Security.Principal.WindowsIdentity]::GetCurrent()
    $principal = New-Object Security.Principal.WindowsPrincipal($identity)
    return $principal.IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator)
}

function Get-SetupPendingRestartSources {
    # These are OS-wide flags, not a receipt for work done by Product Warehouse.
    # They can remain set by an unrelated update or a pending file rename even
    # after several restarts. Report them for diagnostics, but never use them
    # to block a repair or to claim that this application needs another reboot.
    $sources = @()
    foreach ($path in @(
        @{ Path = 'HKLM:\SOFTWARE\Microsoft\Windows\CurrentVersion\Component Based Servicing\RebootPending'; Name = 'CBS RebootPending' },
        @{ Path = 'HKLM:\SOFTWARE\Microsoft\Windows\CurrentVersion\WindowsUpdate\Auto Update\RebootRequired'; Name = 'Windows Update RebootRequired' }
    )) {
        try { if (Test-Path -LiteralPath $path.Path) { $sources += $path.Name } } catch { }
    }
    try {
        $sessionManager = Get-ItemProperty -LiteralPath 'HKLM:\SYSTEM\CurrentControlSet\Control\Session Manager' -ErrorAction Stop
        $pending = $sessionManager.PSObject.Properties['PendingFileRenameOperations']
        if ($pending -and @($pending.Value).Count -gt 0) { $sources += 'PendingFileRenameOperations' }
    }
    catch { }
    return @($sources)
}

function Test-SetupPendingRestart {
    return (@(Get-SetupPendingRestartSources).Count -gt 0)
}

function Find-SetupDockerDesktop {
    if ($script:SetupDesktopOverride) {
        if (Test-Path -LiteralPath $script:SetupDesktopOverride -PathType Leaf) {
            return [IO.Path]::GetFullPath($script:SetupDesktopOverride)
        }
        return ''
    }
    return (Get-RuntimeDockerDesktopExecutable)
}

function Resolve-SetupDockerCli {
    if ($script:SetupDockerOverride) {
        if (Test-Path -LiteralPath $script:SetupDockerOverride -PathType Leaf) {
            return [IO.Path]::GetFullPath($script:SetupDockerOverride)
        }
        $explicit = Get-Command $script:SetupDockerOverride -ErrorAction SilentlyContinue
        if ($explicit) { return $explicit.Source }
        return ''
    }
    $desktop = Find-SetupDockerDesktop
    return (Resolve-RuntimeDockerCli -DesktopPath $desktop)
}

function Test-SetupDockerDesktopCliPath {
    param([AllowEmptyString()][string]$Path = '')
    if (-not $Path) { return $false }
    return [bool]($Path -match '(?i)\\(?:Docker\\Docker|DockerDesktop|Programs\\DockerDesktop|Programs\\Docker\\Docker)\\resources\\bin\\docker\.exe$')
}

function Get-SetupFeatureInfo {
    $states = [ordered]@{}
    foreach ($name in $script:WslFeatureNames) { $states[$name] = $false }
    $known = $false
    try {
        $rows = @(Get-CimInstance -ClassName Win32_OptionalFeature -ErrorAction Stop |
            Where-Object { $script:WslFeatureNames -contains $_.Name })
        foreach ($row in $rows) {
            if ($script:WslFeatureNames -contains $row.Name) {
                $states[$row.Name] = ([int]$row.InstallState -eq 1)
            }
        }
        $known = ($rows.Count -eq $script:WslFeatureNames.Count)
    }
    catch { $known = $false }
    return [pscustomobject]@{ Known = $known; States = $states }
}

function Get-SetupWslInfo {
    $wsl = Join-Path $env:SystemRoot 'System32\wsl.exe'
    if (-not (Test-Path -LiteralPath $wsl -PathType Leaf)) {
        return [pscustomobject]@{ Executable = $wsl; Ready = $false; Version = '' }
    }
    $oldUtf8 = $env:WSL_UTF8
    try {
        $env:WSL_UTF8 = '1'
        $result = Invoke-SetupNative -FilePath $wsl -Arguments @('--version')
        $version = ''
        if ($result.Output) {
            $version = (($result.Output -split "`r?`n") | Where-Object { $_.Trim() } | Select-Object -First 1)
        }
        return [pscustomobject]@{
            Executable = $wsl
            Ready = ($result.ExitCode -eq 0)
            Version = ([string]$version).Trim()
        }
    }
    finally {
        if ($null -eq $oldUtf8) { Remove-Item Env:WSL_UTF8 -ErrorAction SilentlyContinue }
        else { $env:WSL_UTF8 = $oldUtf8 }
    }
}

function Get-SetupDockerProbe {
    param([string]$Cli)
    if (-not $Cli) {
        return [pscustomobject]@{
            Ready = $false; ServerVersion = ''; ComposeReady = $false; ComposeVersion = ''
        }
    }
    $info = Invoke-SetupNative -FilePath $Cli -Arguments @('info', '--format', '{{.ServerVersion}}')
    $serverVersion = ''
    $ready = $false
    if ($info.ExitCode -eq 0 -and $info.Output) {
        $serverVersion = [string](($info.Output -split "`r?`n") |
            Where-Object { $_ -match '^\s*\d+\.\d+\.\d+' } | Select-Object -Last 1)
        $serverVersion = $serverVersion.Trim()
        $ready = [bool]($serverVersion -match '^\d+\.\d+\.\d+')
    }
    $composeVersion = ''
    $composeReady = $false
    if ($ready) {
        $compose = Invoke-SetupNative -FilePath $Cli -Arguments @('compose', 'version', '--short')
        if ($compose.ExitCode -eq 0 -and $compose.Output) {
            $composeVersion = [string](($compose.Output -split "`r?`n") |
                Where-Object { $_.Trim() } | Select-Object -Last 1)
            $composeVersion = $composeVersion.Trim()
            $composeReady = [bool]$composeVersion
        }
    }
    return [pscustomobject]@{
        Ready = $ready
        ServerVersion = $serverVersion
        ComposeReady = $composeReady
        ComposeVersion = $composeVersion
    }
}

function Get-SetupHostState {
    $isAdmin = Test-SetupAdministrator
    $os = $null
    $computer = $null
    try { $os = Get-CimInstance -ClassName Win32_OperatingSystem -ErrorAction Stop } catch { }
    try { $computer = Get-CimInstance -ClassName Win32_ComputerSystem -ErrorAction Stop } catch { }
    $hypervisor = [bool]($computer -and $computer.HypervisorPresent)
    $firmware = $false
    try {
        $cpu = @(Get-CimInstance -ClassName Win32_Processor -ErrorAction Stop)
        foreach ($item in $cpu) {
            if ([bool]$item.VirtualizationFirmwareEnabled) { $firmware = $true }
        }
    }
    catch { }

    $features = Get-SetupFeatureInfo
    $featureValues = @($features.States.Values)
    $featuresReady = [bool]($features.Known -and (($featureValues | Where-Object { -not $_ }).Count -eq 0))
    $wsl = Get-SetupWslInfo
    $desktop = Find-SetupDockerDesktop
    $cli = Resolve-SetupDockerCli
    $desktopCli = Test-SetupDockerDesktopCliPath -Path $cli
    $pluginDirectory = ''
    if ($cli -and ($desktop -or $desktopCli)) {
        try {
            $pluginDirectory = Find-RuntimeDockerDesktopPlugin -DesktopPath $desktop -DockerCli $cli
            Set-RuntimeDockerCliEnvironment -DockerCli $cli -DockerDesktop $desktop -PluginDirectory $pluginDirectory | Out-Null
        }
        catch { $pluginDirectory = '' }
    }
    $probe = Get-SetupDockerProbe -Cli $cli
    $restartSources = @(Get-SetupPendingRestartSources)
    return [pscustomobject][ordered]@{
        checkedAt = (Get-Date).ToString('o')
        isAdministrator = $isAdmin
        osCaption = [string]($(if ($os) { $os.Caption } else { '' }))
        osVersion = [string]($(if ($os) { $os.Version } else { '' }))
        osBuild = [string]($(if ($os) { $os.BuildNumber } else { '' }))
        hypervisorPresent = $hypervisor
        virtualizationFirmwareEnabled = $firmware
        virtualizationReady = [bool]($hypervisor -or $firmware)
        featureQueryKnown = [bool]$features.Known
        featureStates = $features.States
        featuresReady = $featuresReady
        wslReady = [bool]$wsl.Ready
        wslVersion = [string]$wsl.Version
        dockerDesktopPath = [string]$desktop
        dockerDesktopInstalled = [bool]$desktop
        dockerCliBelongsToDesktop = [bool]$desktopCli
        dockerDesktopCliPluginDirectory = [string]$pluginDirectory
        dockerCommand = [string]$cli
        dockerReady = [bool]$probe.Ready
        dockerServerVersion = [string]$probe.ServerVersion
        composeReady = [bool]$probe.ComposeReady
        composeVersion = [string]$probe.ComposeVersion
        ready = [bool]($probe.Ready -and $probe.ComposeReady)
        restartPending = [bool]($restartSources.Count -gt 0)
        restartPendingSources = $restartSources
    }
}

function New-SetupPlan {
    param([string]$Outcome, [string[]]$Actions = @(), [string]$Message = '')
    return [pscustomobject]@{ Outcome = $Outcome; Actions = @($Actions); Message = $Message }
}

function Get-SetupPlan {
    param(
        [Parameter(Mandatory = $true)]$State,
        [switch]$AcceptDockerLicense,
        [switch]$SkipDockerInstall
    )
    if ($State.DockerReady -and $State.ComposeReady) {
        return New-SetupPlan -Outcome 'Ready' -Message 'Docker engine and Compose v2 are already available; no changes are needed.'
    }
    if ($State.DockerReady -and -not $State.ComposeReady) {
        return New-SetupPlan -Outcome 'Blocked' -Message 'Docker is running, but the Docker Compose v2 plugin is missing. Install the Compose plugin or repair Docker Desktop, then retry.'
    }
    if (-not $State.VirtualizationReady) {
        return New-SetupPlan -Outcome 'Blocked' -Message 'Hardware virtualization is disabled. Enable Intel VT-x / AMD-V (and nested virtualization on a VM host) in firmware, then retry.'
    }

    $actions = @()
    $missingFeatures = @()
    if (-not $State.FeatureQueryKnown) {
        $actions += 'EnsureWindowsFeatures'
        $missingFeatures = @($script:WslFeatureNames)
    }
    else {
        $missingFeatures = @($State.FeatureStates.Keys | Where-Object { -not $State.FeatureStates[$_] })
        if ($missingFeatures.Count -gt 0) { $actions += 'EnsureWindowsFeatures' }
    }
    if (-not $State.WslReady) { $actions += 'EnsureWsl' }

    $desktopCliProperty = $State.PSObject.Properties['dockerCliBelongsToDesktop']
    $desktopCli = [bool]($desktopCliProperty -and [bool]$desktopCliProperty.Value)
    if ($State.DockerDesktopInstalled -and $desktopCli) {
        $actions += 'StartDockerDesktop'
    }
    elseif ($State.DockerDesktopInstalled) {
        if ($SkipDockerInstall) {
            return New-SetupPlan -Outcome 'Blocked' -Message 'Docker Desktop is installed but its CLI is missing and -SkipDockerInstall was requested. Repair Docker Desktop or add its CLI directory to PATH, then retry.'
        }
        elseif (-not $AcceptDockerLicense) {
            return New-SetupPlan -Outcome 'Blocked' -Message 'Repairing Docker Desktop and its CLI requires accepting its license. Re-run with -AcceptDockerLicense after reviewing https://docs.docker.com/subscription/desktop-license/.'
        }
        else { $actions += 'InstallDockerDesktop' }
    }
    elseif ($State.DockerCommand -and -not $desktopCli) {
        return New-SetupPlan -Outcome 'Blocked' -Message 'A Docker CLI exists, but its daemon is not reachable and Docker Desktop is not installed. Start that custom daemon (for example the WSL-based Docker service) or install Docker Desktop, then retry.'
    }
    elseif ($SkipDockerInstall) {
        return New-SetupPlan -Outcome 'Blocked' -Message 'Docker Desktop is missing and -SkipDockerInstall was requested. Install Docker Desktop or a compatible daemon with Compose v2, then retry.'
    }
    elseif (-not $AcceptDockerLicense) {
        return New-SetupPlan -Outcome 'Blocked' -Message 'Docker Desktop installation requires accepting its license. Re-run with -AcceptDockerLicense after reviewing https://docs.docker.com/subscription/desktop-license/.'
    }
    else {
        $actions += 'InstallDockerDesktop'
    }
    return New-SetupPlan -Outcome 'Provision' -Actions $actions -Message 'Host runtime preparation is required.'
}

function Test-SetupRequiresElevation {
    param([Parameter(Mandatory = $true)]$Plan)
    foreach ($action in @('EnsureWindowsFeatures', 'EnsureWsl', 'InstallDockerDesktop')) {
        if ($Plan.Actions -contains $action) { return $true }
    }
    return $false
}

function Enable-SetupWindowsFeatures {
    param([string[]]$Names)
    $restart = $false
    $dism = Join-Path $env:SystemRoot 'System32\dism.exe'
    foreach ($name in $Names) {
        Write-SetupLog ("Enabling optional Windows feature: {0}" -f $name)
        $result = Invoke-SetupNative -FilePath $dism -Arguments @('/Online', '/Enable-Feature', ("/FeatureName:{0}" -f $name), '/All', '/NoRestart')
        Write-SetupLog ("DISM {0}: exit {1}" -f $name, $result.ExitCode)
        if ($result.ExitCode -eq 3010) { $restart = $true }
        elseif ($result.ExitCode -ne 0) {
            throw ("Failed to enable Windows feature {0} (DISM exit {1}): {2}" -f $name, $result.ExitCode, $result.Output)
        }
    }
    return $restart
}

function Initialize-SetupWsl {
    $wsl = Join-Path $env:SystemRoot 'System32\wsl.exe'
    if (-not (Test-Path -LiteralPath $wsl -PathType Leaf)) {
        throw 'The Windows Subsystem for Linux command is missing. Use Windows 10/11 x64 with Microsoft WSL installed.'
    }
    Write-SetupLog 'Installing or updating the Microsoft WSL runtime (no Linux distribution is installed by this step)...'
    $oldUtf8 = $env:WSL_UTF8
    try {
        $env:WSL_UTF8 = '1'
        $attempts = @(
            @{ Label = 'wsl --install --no-distribution'; Arguments = @('--install', '--no-distribution') },
            @{ Label = 'wsl --install --no-distribution --web-download'; Arguments = @('--install', '--no-distribution', '--web-download') },
            @{ Label = 'wsl --update --web-download'; Arguments = @('--update', '--web-download') },
            @{ Label = 'wsl --update'; Arguments = @('--update') }
        )
        $lastOutput = ''
        $restartPossible = $false
        foreach ($attempt in $attempts) {
            Write-SetupLog ("Trying {0}..." -f $attempt.Label)
            $result = Invoke-SetupNative -FilePath $wsl -Arguments $attempt.Arguments
            $lastOutput = [string]$result.Output
            $summary = ($lastOutput -replace '\s+', ' ').Trim()
            if ($summary.Length -gt 500) { $summary = $summary.Substring(0, 500) }
            Write-SetupLog ("{0}: exit {1}. {2}" -f $attempt.Label, $result.ExitCode, $summary)
            $info = Get-SetupWslInfo
            if ($info.Ready) {
                Write-SetupLog ("WSL runtime is ready: {0}" -f $info.Version)
                return [pscustomobject]@{ Ready = $true; RestartRequired = $false; Version = [string]$info.Version }
            }
            if (($result.ExitCode -in @(3010, 1641)) -or ($lastOutput -match '(?i)restart|reboot')) {
                Write-SetupLog ("{0} explicitly reported that Windows must restart before WSL can be used. No Docker Desktop installation is attempted in this boot." -f $attempt.Label) 'WARN'
                return [pscustomobject]@{ Ready = $false; RestartRequired = $true; Version = '' }
            }
            if ($result.ExitCode -eq 0) {
                # Some inbox WSL versions return 0 after staging a component but
                # leave --version unavailable. Do not stop here: a later update
                # attempt can finish the installation without a reboot. Remember
                # this attempt and only ask for a restart after all supported
                # installation/update paths have been tried.
                $restartPossible = $true
            }
            Write-SetupLog ("{0} did not make WSL ready; trying the next supported installation path." -f $attempt.Label) 'WARN'
        }
        if ($restartPossible) {
            Write-SetupLog 'WSL installation/update completed but the runtime is still not queryable after all supported attempts. Windows may need one restart to activate it; no unrelated OS reboot flag was used to reach this result.' 'WARN'
            return [pscustomobject]@{ Ready = $false; RestartRequired = $true; Version = '' }
        }
        throw ("WSL runtime setup failed after install and update attempts. Check Windows Update/network access, then run 'wsl --install --no-distribution' manually. Last output: {0}" -f $lastOutput)
    }
    finally {
        if ($null -eq $oldUtf8) { Remove-Item Env:WSL_UTF8 -ErrorAction SilentlyContinue }
        else { $env:WSL_UTF8 = $oldUtf8 }
    }
}

function Install-SetupDockerDesktop {
    $installer = $script:SetupInstallerOverride
    if ($installer) {
        if (-not (Test-Path -LiteralPath $installer -PathType Leaf)) {
            throw ("Docker Desktop installer not found: {0}" -f $installer)
        }
        $installer = [IO.Path]::GetFullPath($installer)
    }
    else {
        $cacheDir = Join-Path $env:TEMP 'ProductWarehouse-bootstrap'
        if (-not (Test-Path -LiteralPath $cacheDir)) {
            New-Item -ItemType Directory -Path $cacheDir -Force | Out-Null
        }
        $installer = Join-Path $cacheDir 'Docker Desktop Installer.exe'
        $download = $installer + '.download'
        $cached = $false
        if ((Test-Path -LiteralPath $installer -PathType Leaf) -and ((Get-Item -LiteralPath $installer).Length -gt 10MB)) {
            try {
                $oldSignature = Get-AuthenticodeSignature -LiteralPath $installer -ErrorAction Stop
                $cached = ($oldSignature.Status -eq 'Valid' -and $oldSignature.SignerCertificate -and $oldSignature.SignerCertificate.Subject -match 'Docker')
            }
            catch { $cached = $false }
        }
        if ($cached) {
            Write-SetupLog ("Reusing the verified Docker Desktop installer cache: {0}" -f $installer)
        }
        else {
            Write-SetupLog 'Docker Desktop is missing. Downloading the official installer from desktop.docker.com; this can take several minutes...'
            $oldProgress = $ProgressPreference
            $ProgressPreference = 'SilentlyContinue'
            try {
                [Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
                Remove-Item -LiteralPath $download -Force -ErrorAction SilentlyContinue
                Invoke-WebRequest -Uri $script:DockerInstallerUrl -OutFile $download -UseBasicParsing -TimeoutSec 900
                if (-not (Test-Path -LiteralPath $download -PathType Leaf) -or (Get-Item -LiteralPath $download).Length -lt 10MB) {
                    throw 'The downloaded installer file is missing or unexpectedly small.'
                }
                Move-Item -LiteralPath $download -Destination $installer -Force
            }
            catch {
                throw ("Could not download Docker Desktop. Install it manually from https://www.docker.com/products/docker-desktop/ or retry with -DockerInstallerPath <official-installer.exe>. Detail: {0}" -f $_.Exception.Message)
            }
            finally { $ProgressPreference = $oldProgress }
        }
    }

    $signature = Get-AuthenticodeSignature -LiteralPath $installer -ErrorAction Stop
    if ($signature.Status -ne 'Valid') {
        throw ("Refusing to run Docker Desktop installer: Authenticode signature status is {0}." -f $signature.Status)
    }
    if (-not $signature.SignerCertificate -or $signature.SignerCertificate.Subject -notmatch 'Docker') {
        throw 'Refusing to run Docker Desktop installer: the valid signer is not Docker.'
    }
    Write-SetupLog ("Docker Desktop installer signature is valid: {0}" -f $signature.SignerCertificate.Subject)
    Write-SetupLog 'Installing Docker Desktop in quiet mode with the WSL 2 backend. The Docker Desktop Subscription Service Agreement is accepted for this installation...'
    $attempts = @(
        @{ Label = 'per-user'; Arguments = @('install', '--user', '--quiet', '--accept-license', '--backend=wsl-2') },
        @{ Label = 'all-users fallback'; Arguments = @('install', '--quiet', '--accept-license', '--backend=wsl-2', '--always-run-service') }
    )
    $failures = @()
    foreach ($attempt in $attempts) {
        Write-SetupLog ("Starting Docker Desktop installer ({0})..." -f $attempt.Label)
        $process = Start-Process -FilePath $installer -ArgumentList ($attempt.Arguments -join ' ') -Wait -PassThru -ErrorAction Stop
        Write-SetupLog ("Docker Desktop installer ({0}) exited with code {1}." -f $attempt.Label, $process.ExitCode)
        if ($process.ExitCode -eq 3010) {
            Write-SetupLog 'Docker Desktop requires a Windows restart to finish installation.' 'WARN'
            return $true
        }
        if ($process.ExitCode -eq 0) {
            $desktop = ''
            $cli = ''
            for ($i = 0; $i -lt 20; $i++) {
                $desktop = Find-SetupDockerDesktop
                $cli = Resolve-SetupDockerCli
                if ($desktop -and $cli) { break }
                Start-Sleep -Seconds 2
            }
            if ($desktop -and $cli) {
                Write-SetupLog ("Docker Desktop installed at {0}; CLI={1}." -f $desktop, $cli)
                return $false
            }
            if ($desktop -and -not $cli) {
                $failures += ("{0}: Docker Desktop.exe was found at {1}, but its Docker CLI was not found" -f $attempt.Label, $desktop)
            }
            else {
                $failures += ("{0}: installer returned 0 but Docker Desktop.exe was not found" -f $attempt.Label)
            }
        }
        else {
            $failures += ("{0}: exit {1}" -f $attempt.Label, $process.ExitCode)
        }
        Write-SetupLog ("Docker Desktop installer attempt did not complete normally: {0}" -f $failures[-1]) 'WARN'
    }
    throw ("Docker Desktop automatic installation failed. Attempts: {0}. See Docker Desktop installer logs under %LOCALAPPDATA%\\Docker\\log and %LOCALAPPDATA%\\Docker\\log\\host." -f ($failures -join '; '))
}

function Initialize-SetupDockerCliEnvironment {
    param([Parameter(Mandatory = $true)]$State)
    $cli = ''
    if ($State.PSObject.Properties['dockerCommand']) { $cli = [string]$State.dockerCommand }
    if (-not $cli) { return $null }
    $desktop = ''
    if ($State.PSObject.Properties['dockerDesktopPath']) { $desktop = [string]$State.dockerDesktopPath }
    $belongsProperty = $State.PSObject.Properties['dockerCliBelongsToDesktop']
    $belongs = [bool]($belongsProperty -and $belongsProperty.Value)
    $installedProperty = $State.PSObject.Properties['dockerDesktopInstalled']
    $installed = [bool]($installedProperty -and $installedProperty.Value)
    if (-not $desktop -and -not $belongs -and -not $installed) { return $null }
    try {
        $pluginDirectory = Find-RuntimeDockerDesktopPlugin -DesktopPath $desktop -DockerCli $cli
        $configured = Set-RuntimeDockerCliEnvironment -DockerCli $cli -DockerDesktop $desktop -PluginDirectory $pluginDirectory -Persist
        Write-SetupLog ("Docker CLI environment configured: CLI={0}; Desktop CLI plugin directory={1}." -f $configured.DockerCli, $(if ($configured.PluginDirectory) { $configured.PluginDirectory } else { 'not found (optional for older Docker Desktop releases)' }))
        if ($configured.PluginDirectory) {
            $status = Invoke-SetupNative -FilePath $cli -Arguments @('desktop', 'status', '--format', 'json')
            $statusSummary = ([string]$status.Output -replace '\s+', ' ').Trim()
            if ($statusSummary.Length -gt 300) { $statusSummary = $statusSummary.Substring(0, 300) }
            if ($status.ExitCode -eq 0) { Write-SetupLog ("Docker Desktop CLI is available: {0}" -f $statusSummary) }
            else { Write-SetupLog ("Docker Desktop CLI status returned exit {0}: {1}" -f $status.ExitCode, $statusSummary) 'WARN' }
        }
        return $configured
    }
    catch {
        Write-SetupLog ("Docker CLI environment configuration will be retried by the launcher: {0}" -f $_.Exception.Message) 'WARN'
        return $null
    }
}

function Start-SetupDockerDesktopAndWait {
    param(
        [Parameter(Mandatory = $true)][string]$DesktopPath,
        [Parameter(Mandatory = $true)][int]$TimeoutSeconds
    )
    if (-not (Test-Path -LiteralPath $DesktopPath -PathType Leaf)) {
        throw ("Docker Desktop executable not found: {0}" -f $DesktopPath)
    }
    Write-SetupLog ("Starting Docker Desktop: {0}" -f $DesktopPath)
    try { Start-Process -FilePath $DesktopPath -ErrorAction Stop | Out-Null }
    catch { throw ("Could not start Docker Desktop: {0}" -f $_.Exception.Message) }
    $deadline = (Get-Date).AddSeconds($TimeoutSeconds)
    $nextNotice = (Get-Date).AddSeconds(15)
    while ((Get-Date) -lt $deadline) {
        Start-Sleep -Seconds 2
        $cli = Resolve-SetupDockerCli
        if ($cli) {
            $probe = Get-SetupDockerProbe -Cli $cli
            if ($probe.Ready -and $probe.ComposeReady) {
                Write-SetupLog ("Docker Desktop is ready: engine {0}, Compose {1}." -f $probe.ServerVersion, $probe.ComposeVersion)
                return
            }
        }
        if ((Get-Date) -ge $nextNotice) {
            Write-SetupLog ("Still waiting for Docker Desktop engine (up to {0}s total). Complete any Docker Desktop welcome or sign-in prompt; sign-in is optional for local containers." -f $TimeoutSeconds)
            $nextNotice = (Get-Date).AddSeconds(15)
        }
    }
    throw ("Docker Desktop did not become ready within {0} seconds. Open Docker Desktop and check its WSL 2 engine status, then retry. Log: {1}" -f $TimeoutSeconds, $script:SetupLogPath)
}

function Invoke-SetupSelfElevation {
    $arguments = '-NoLogo -NoProfile -ExecutionPolicy Bypass -File "{0}" -EnsureReady -ElevatedWorker -DockerTimeoutSeconds {1} -LogPath "{2}"' -f $PSCommandPath, $DockerTimeoutSeconds, $script:SetupLogPath
    if ($AcceptDockerLicense) { $arguments += ' -AcceptDockerLicense' }
    if ($SkipDockerInstall) { $arguments += ' -SkipDockerInstall' }
    $powershell = Join-Path $env:SystemRoot 'System32\WindowsPowerShell\v1.0\powershell.exe'
    Write-SetupLog 'Administrator approval is required to enable Windows virtualization features, update WSL, or install Docker Desktop. Waiting for the UAC prompt...'
    try {
        $process = Start-Process -FilePath $powershell -Verb RunAs -ArgumentList $arguments -PassThru -Wait -ErrorAction Stop
        $code = [int]$process.ExitCode
        Write-SetupLog ("Elevated runtime setup finished with exit code {0}." -f $code)
        return $code
    }
    catch {
        Write-SetupLog ("Administrator authorization was cancelled or unavailable. No elevated changes were made. {0}" -f $_.Exception.Message) 'WARN'
        return 5
    }
}

function Invoke-SetupMain {
    if ($CheckOnly -and $EnsureReady) { throw 'Use either -CheckOnly or -EnsureReady, not both.' }
    if (-not $CheckOnly -and -not $EnsureReady) { $CheckOnly = $true }
    Write-SetupLog ("Product Warehouse host setup starting: mode={0}, admin={1}." -f $(if ($CheckOnly) { 'check' } else { 'ensure' }), (Test-SetupAdministrator))
    $state = Get-SetupHostState
    if ($state.PSObject.Properties['restartPendingSources'] -and @($state.restartPendingSources).Count -gt 0) {
        Write-SetupLog ("Windows has OS-level pending restart flags ({0}). They can be stale or unrelated; they are diagnostic only and will not block Docker runtime repair or trigger another restart by themselves." -f (@($state.restartPendingSources) -join '; ')) 'WARN'
    }

    if ($CheckOnly) {
        Write-SetupLog ("Check result: ready={0}; Docker={1}; Compose={2}; WSL={3}; features={4}; DockerDesktop={5}." -f $state.ready, $state.dockerReady, $state.composeReady, $state.wslReady, $state.featuresReady, $state.dockerDesktopInstalled)
        ConvertTo-Json -InputObject $state -Depth 8
        return 0
    }

    $plan = Get-SetupPlan -State $state -AcceptDockerLicense:$AcceptDockerLicense -SkipDockerInstall:$SkipDockerInstall
    Write-SetupLog ("Plan: {0}; actions: {1}" -f $plan.Outcome, ($(if ($plan.Actions.Count -gt 0) { $plan.Actions -join ', ' } else { 'none' })))
    if ($plan.Outcome -eq 'Ready') {
        Initialize-SetupDockerCliEnvironment -State $state | Out-Null
        Write-SetupLog 'Host runtime is ready. No change needed.'
        return 0
    }
    if ($plan.Outcome -eq 'Blocked') {
        Write-SetupLog $plan.Message 'ERROR'
        return 1
    }
    if ($plan.Outcome -eq 'RestartRequired') {
        Write-SetupLog $plan.Message 'WARN'
        return 3010
    }

    if ((Test-SetupRequiresElevation -Plan $plan) -and -not $state.isAdministrator) {
        if ($ElevatedWorker) {
            Write-SetupLog 'The elevated setup worker is not running as administrator.' 'ERROR'
            return 1
        }
        return Invoke-SetupSelfElevation
    }

    if ($plan.Actions -contains 'EnsureWindowsFeatures') {
        $missing = @($script:WslFeatureNames)
        if ($state.FeatureQueryKnown) {
            $missing = @($script:WslFeatureNames | Where-Object { -not $state.FeatureStates[$_] })
        }
        if ($missing.Count -gt 0) {
            if (Enable-SetupWindowsFeatures -Names $missing) {
                Write-SetupLog 'Windows restart is required to finish enabling virtualization features. WSL and Docker Desktop installation is deferred until after restart; launch Product Warehouse again afterwards.' 'WARN'
                return 3010
            }
        }
    }
    if ($plan.Actions -contains 'EnsureWsl') {
        $wslSetup = Initialize-SetupWsl
        if ($wslSetup -is [bool]) {
            if (-not $wslSetup) {
                Write-SetupLog 'WSL must be finalized after restart. Docker Desktop installation is deferred until then.' 'WARN'
                return 3010
            }
        }
        elseif ($wslSetup.RestartRequired) {
            Write-SetupLog 'WSL must be finalized after restart. Docker Desktop installation is deferred until then.' 'WARN'
            return 3010
        }
        elseif (-not $wslSetup.Ready) {
            throw 'WSL runtime did not report readiness after setup.'
        }
    }
    if ($plan.Actions -contains 'InstallDockerDesktop') {
        if (Install-SetupDockerDesktop) {
            Write-SetupLog 'Windows restart is required to finish installing Docker Desktop. Restart Windows, then launch Product Warehouse again: the first-run setup resumes automatically.' 'WARN'
            return 3010
        }
    }

    $fresh = Get-SetupHostState
    if ($fresh.ready) {
        Initialize-SetupDockerCliEnvironment -State $fresh | Out-Null
        Write-SetupLog ("Host runtime is ready: Docker engine {0}, Compose {1}." -f $fresh.dockerServerVersion, $fresh.composeVersion)
        return 0
    }
    if ($fresh.dockerDesktopInstalled) {
        Start-SetupDockerDesktopAndWait -DesktopPath $fresh.dockerDesktopPath -TimeoutSeconds $DockerTimeoutSeconds
        $fresh = Get-SetupHostState
        if (-not $fresh.ready) {
            throw ("Docker Desktop reported readiness but the follow-up probe failed. DockerOK={0}; ComposeOK={1}. See {2}" -f $fresh.dockerReady, $fresh.composeReady, $script:SetupLogPath)
        }
        Initialize-SetupDockerCliEnvironment -State $fresh | Out-Null
        Write-SetupLog ("Host runtime is ready: Docker engine {0}, Compose {1}." -f $fresh.dockerServerVersion, $fresh.composeVersion)
        return 0
    }
    throw ("Docker still is not ready after host preparation. DockerOK={0}; ComposeOK={1}; WSL={2}; DesktopInstalled={3}. See {4}" -f $fresh.dockerReady, $fresh.composeReady, $fresh.wslReady, $fresh.dockerDesktopInstalled, $script:SetupLogPath)
}

function Invoke-SetupEntryPoint {
    try { return (Invoke-SetupMain) }
    catch {
        Write-SetupLog ("Host setup failed: {0}" -f $_.Exception.Message) 'ERROR'
        return 1
    }
}

if ($MyInvocation.InvocationName -ne '.') {
    # The check mode emits JSON on the success stream. Keep it separate from
    # the numeric process exit code so callers can pipe the check to JSON tools.
    $output = @(Invoke-SetupEntryPoint)
    $exitCode = 0
    foreach ($item in $output) {
        if ($item -is [int] -or $item -is [long]) { $exitCode = [int]$item }
        else { Write-Output $item }
    }
    exit $exitCode
}
