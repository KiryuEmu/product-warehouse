#requires -Version 5.1
[CmdletBinding()]
param()

$ErrorActionPreference = 'Stop'
$runtime = Join-Path (Split-Path -Parent $PSScriptRoot) 'installer\runtime\setup-runtime.ps1'
$testLog = Join-Path ([IO.Path]::GetTempPath()) 'product-warehouse-setup-unit.log'
. $runtime -Quiet -LogPath $testLog

function New-TestState {
    param(
        [bool]$DockerReady = $false,
        [bool]$ComposeReady = $false,
        [bool]$VirtualizationReady = $true,
        [bool]$FeatureQueryKnown = $true,
        [bool]$FeatureWsl = $true,
        [bool]$FeaturePlatform = $true,
        [bool]$WslReady = $true,
        [bool]$DockerDesktopInstalled = $false,
        [bool]$DockerCliBelongsToDesktop = $false,
        [string]$DockerDesktopPath = '',
        [string]$DockerCommand = '',
        [bool]$IsAdministrator = $false,
        [bool]$RestartPending = $false
    )
    [pscustomobject]@{
        isAdministrator = $IsAdministrator
        hypervisorPresent = $VirtualizationReady
        virtualizationFirmwareEnabled = $false
        virtualizationReady = $VirtualizationReady
        featureQueryKnown = $FeatureQueryKnown
        featureStates = @{
            'Microsoft-Windows-Subsystem-Linux' = $FeatureWsl
            'VirtualMachinePlatform' = $FeaturePlatform
        }
        featuresReady = $FeatureQueryKnown -and $FeatureWsl -and $FeaturePlatform
        wslReady = $WslReady
        wslVersion = 'test'
        dockerDesktopPath = $DockerDesktopPath
        dockerDesktopInstalled = $DockerDesktopInstalled
        dockerCliBelongsToDesktop = $DockerCliBelongsToDesktop
        dockerCommand = $DockerCommand
        dockerReady = $DockerReady
        dockerServerVersion = ''
        composeReady = $ComposeReady
        composeVersion = ''
        ready = $DockerReady -and $ComposeReady
        restartPending = $RestartPending
    }
}

$script:passed = 0
function Assert-Test {
    param([bool]$Condition, [string]$Name)
    if (-not $Condition) { throw "FAILED: $Name" }
    $script:passed++
    Write-Host "PASS $Name"
}
function Assert-Actions {
    param($Plan, [string]$Outcome, [string[]]$Actions = @(), [string]$Name)
    $actualOutcome = [string]$Plan.Outcome
    $actualActions = [string]($Plan.Actions -join ',')
    $expectedActions = [string]($Actions -join ',')
    if ($actualOutcome -ne $Outcome -or $actualActions -ne $expectedActions) {
        throw ("FAILED: {0}; expected outcome={1} actions=[{2}], actual outcome={3} actions=[{4}], message={5}" -f $Name, $Outcome, $expectedActions, $actualOutcome, $actualActions, $Plan.Message)
    }
    Assert-Test $true "$Name outcome=$Outcome"
    Write-Host "PASS $Name actions=$expectedActions"
}

$ready = New-TestState -DockerReady $true -ComposeReady $true -DockerCommand 'docker'
$plan = Get-SetupPlan -State $ready
Assert-Actions $plan 'Ready' @() 'existing compatible engine reused'
Assert-Test (-not (Test-SetupRequiresElevation $plan)) 'ready plan requires no elevation'

$plan = Get-SetupPlan -State (New-TestState -DockerReady $true -DockerCommand 'docker')
Assert-Test ($plan.Outcome -eq 'Blocked' -and $plan.Message -match 'Compose') 'Docker without Compose is blocked'

$plan = Get-SetupPlan -State (New-TestState -VirtualizationReady $false -WslReady $false)
Assert-Test ($plan.Outcome -eq 'Blocked' -and $plan.Message -match 'firmware') 'disabled firmware virtualization is blocked'

$plan = Get-SetupPlan -State (New-TestState -FeatureWsl $false -WslReady $false) -AcceptDockerLicense
Assert-Actions $plan 'Provision' @('EnsureWindowsFeatures', 'EnsureWsl', 'InstallDockerDesktop') 'fresh PC provisions Windows features, WSL and Docker Desktop'
Assert-Test (Test-SetupRequiresElevation $plan) 'fresh provisioning requires elevation'

$plan = Get-SetupPlan -State (New-TestState -WslReady $false) -AcceptDockerLicense
Assert-Actions $plan 'Provision' @('EnsureWsl', 'InstallDockerDesktop') 'WSL-only missing also installs Docker Desktop'

$desktopCommand = 'C:\Program Files\Docker\Docker\resources\bin\docker.exe'
$desktopPath = 'C:\Program Files\Docker\Docker\Docker Desktop.exe'
$installedState = New-TestState -DockerDesktopInstalled $true -DockerCliBelongsToDesktop $true -DockerDesktopPath $desktopPath -DockerCommand $desktopCommand -RestartPending $true
$plan = Get-SetupPlan -State $installedState
Assert-Actions $plan 'Provision' @('StartDockerDesktop') 'installed Docker Desktop is started despite a stale OS restart flag'
Assert-Test (-not (Test-SetupRequiresElevation $plan)) 'starting Docker Desktop needs no elevation'

$plan = Get-SetupPlan -State (New-TestState -RestartPending $true -FeatureWsl $false -FeaturePlatform $false -WslReady $false) -AcceptDockerLicense
Assert-Actions $plan 'Provision' @('EnsureWindowsFeatures', 'EnsureWsl', 'InstallDockerDesktop') 'stale OS pending restart does not block repair actions'
$plan = Get-SetupPlan -State (New-TestState -DockerDesktopInstalled $true -DockerDesktopPath $desktopPath -DockerCommand $desktopCommand) -AcceptDockerLicense
Assert-Actions $plan 'Provision' @('InstallDockerDesktop') 'installed Desktop without its CLI is repaired'
$plan = Get-SetupPlan -State (New-TestState -DockerDesktopInstalled $true -DockerDesktopPath $desktopPath -DockerCommand $desktopCommand) -SkipDockerInstall
Assert-Test ($plan.Outcome -eq 'Blocked' -and $plan.Message -match 'CLI is missing') 'repair honors SkipDockerInstall'
$plan = Get-SetupPlan -State (New-TestState -DockerDesktopInstalled $true -DockerDesktopPath $desktopPath -DockerCommand $desktopCommand)
Assert-Test ($plan.Outcome -eq 'Blocked' -and $plan.Message -match 'license') 'Desktop CLI repair requires license acceptance'
$plan = Get-SetupPlan -State (New-TestState -DockerDesktopInstalled $true -DockerDesktopPath $desktopPath -DockerCommand $desktopCommand) -AcceptDockerLicense
Assert-Actions $plan 'Provision' @('InstallDockerDesktop') 'explicit license enables Desktop CLI repair'

$plan = Get-SetupPlan -State (New-TestState -DockerCommand 'custom-docker')
Assert-Test ($plan.Outcome -eq 'Blocked' -and $plan.Message -match 'custom daemon') 'unreachable custom Docker daemon is blocked without overwriting it'

$plan = Get-SetupPlan -State (New-TestState)
Assert-Test ($plan.Outcome -eq 'Blocked' -and $plan.Message -match 'license') 'Docker Desktop install waits for explicit license acceptance'

$plan = Get-SetupPlan -State (New-TestState) -SkipDockerInstall
Assert-Test ($plan.Outcome -eq 'Blocked' -and $plan.Message -match 'SkipDockerInstall') 'skip switch leaves Docker Desktop uninstalled'

$manual = New-TestState -FeatureQueryKnown $false -FeatureWsl $false -FeaturePlatform $false -WslReady $false
$plan = Get-SetupPlan -State $manual -AcceptDockerLicense
Assert-Actions $plan 'Provision' @('EnsureWindowsFeatures', 'EnsureWsl', 'InstallDockerDesktop') 'unknown feature state is verified with elevation'

# Exercise orchestration without changing this host: mock only the discovery
# and action functions, leave the exported exit-code contract real.
$script:SetupLogPath = $testLog
$originalFunctions = @{}
foreach ($name in @('Get-SetupHostState', 'Get-SetupPlan', 'Start-SetupDockerDesktopAndWait', 'Invoke-SetupSelfElevation', 'Enable-SetupWindowsFeatures', 'Initialize-SetupWsl', 'Install-SetupDockerDesktop', 'Initialize-SetupDockerCliEnvironment')) {
    $originalFunctions[$name] = (Get-Command -Name $name -CommandType Function).ScriptBlock
}
function Restore-TestFunctions {
    foreach ($name in $originalFunctions.Keys) {
        Set-Item -Path ("function:{0}" -f $name) -Value $originalFunctions[$name]
    }
}
$script:cliConfiguredState = $null
function Initialize-SetupDockerCliEnvironment { param($State) $script:cliConfiguredState = $State; return $null }

Restore-TestFunctions
function Get-SetupHostState { return (New-TestState -DockerReady $true -ComposeReady $true -DockerCommand 'docker') }
$CheckOnly = $false
$EnsureReady = $true
$nextPlan = Get-SetupPlan -State (Get-SetupHostState)
function Get-SetupPlan { param($State, [switch]$AcceptDockerLicense, [switch]$SkipDockerInstall) return $nextPlan }
$code = Invoke-SetupMain
Assert-Test ($code -eq 0) 'main returns 0 for an already-ready host without elevation'

Restore-TestFunctions
function Initialize-SetupDockerCliEnvironment { param($State) $script:cliConfiguredState = $State; return $null }
$script:hostCalls = 0
function Get-SetupHostState {
    $script:hostCalls++
    if ($script:hostCalls -le 2) { return $installedState }
    return (New-TestState -DockerReady $true -ComposeReady $true -DockerDesktopInstalled $true -DockerCliBelongsToDesktop $true -DockerDesktopPath $desktopPath -DockerCommand $desktopCommand)
}
$script:desktopStarted = $false
function Start-SetupDockerDesktopAndWait { param($DesktopPath, $TimeoutSeconds) $script:desktopStarted = $true }
$CheckOnly = $false
$EnsureReady = $true
$ElevatedWorker = $false
$code = Invoke-SetupMain
Assert-Test ($code -eq 0 -and $script:desktopStarted) 'main starts an installed-but-stopped Docker Desktop and returns 0 when ready'

Restore-TestFunctions
function Initialize-SetupDockerCliEnvironment { param($State) $script:cliConfiguredState = $State; return $null }
$script:elevatedAsked = $false
function Get-SetupHostState { return (New-TestState -FeaturePlatform $false -WslReady $false) }
function Invoke-SetupSelfElevation { $script:elevatedAsked = $true; return 3010 }
$CheckOnly = $false
$EnsureReady = $true
$ElevatedWorker = $false
$AcceptDockerLicense = $true
$code = Invoke-SetupMain
Assert-Test ($code -eq 3010 -and $script:elevatedAsked) 'main self-elevates for fresh provisioning and propagates restart-required'

Restore-TestFunctions
function Initialize-SetupDockerCliEnvironment { param($State) $script:cliConfiguredState = $State; return $null }
$script:featureEnableCalls = @()
function Get-SetupHostState { return (New-TestState -FeatureWsl $false -FeaturePlatform $false -WslReady $false -DockerDesktopInstalled $true -IsAdministrator $true) }
function Enable-SetupWindowsFeatures { param($Names) $script:featureEnableCalls = @($Names); return $true }
$CheckOnly = $false
$EnsureReady = $true
$ElevatedWorker = $true
$AcceptDockerLicense = $true
$code = Invoke-SetupMain
Assert-Test ($code -eq 3010 -and $script:featureEnableCalls.Count -eq 2) 'elevated worker enables both WSL features and exits 3010 for restart'

Restore-TestFunctions
function Initialize-SetupDockerCliEnvironment { param($State) $script:cliConfiguredState = $State; return $null }
$script:featureSawWsl = $false
$script:featureSawInstall = $false
function Get-SetupHostState { return (New-TestState -FeatureWsl $false -FeaturePlatform $false -WslReady $false -IsAdministrator $true) }
function Enable-SetupWindowsFeatures { param($Names) return $true }
function Initialize-SetupWsl { $script:featureSawWsl = $true; return [pscustomobject]@{ Ready = $true; RestartRequired = $false; Version = 'test' } }
function Install-SetupDockerDesktop { $script:featureSawInstall = $true; return $false }
$CheckOnly = $false
$EnsureReady = $true
$ElevatedWorker = $true
$AcceptDockerLicense = $true
$code = Invoke-SetupMain
Assert-Test ($code -eq 3010 -and -not $script:featureSawWsl -and -not $script:featureSawInstall) 'restart after Windows features stops before WSL and Docker Desktop'

Restore-TestFunctions
function Initialize-SetupDockerCliEnvironment { param($State) $script:cliConfiguredState = $State; return $null }
$script:wslRestartSawInstall = $false
function Get-SetupHostState { return (New-TestState -WslReady $false -IsAdministrator $true) }
function Initialize-SetupWsl { return [pscustomobject]@{ Ready = $false; RestartRequired = $true; Version = '' } }
function Install-SetupDockerDesktop { $script:wslRestartSawInstall = $true; return $false }
$CheckOnly = $false
$EnsureReady = $true
$ElevatedWorker = $true
$AcceptDockerLicense = $true
$code = Invoke-SetupMain
Assert-Test ($code -eq 3010 -and -not $script:wslRestartSawInstall) 'restart after WSL install stops before Docker Desktop'

Restore-TestFunctions
function Initialize-SetupDockerCliEnvironment { param($State) $script:cliConfiguredState = $State; return $null }
$script:provisionCalls = @()
$script:provisionHostCalls = 0
function Get-SetupHostState {
    $script:provisionHostCalls++
    if ($script:provisionHostCalls -eq 1) { return (New-TestState -FeatureWsl $false -FeaturePlatform $false -WslReady $false -IsAdministrator $true) }
    return (New-TestState -DockerReady $true -ComposeReady $true -DockerDesktopInstalled $true -DockerCliBelongsToDesktop $true -DockerDesktopPath $desktopPath -DockerCommand $desktopCommand)
}
function Enable-SetupWindowsFeatures { param($Names) $script:provisionCalls += 'features'; return $false }
function Initialize-SetupWsl { $script:provisionCalls += 'wsl'; return [pscustomobject]@{ Ready = $true; RestartRequired = $false; Version = 'test' } }
function Install-SetupDockerDesktop { $script:provisionCalls += 'docker'; return $false }
$CheckOnly = $false
$EnsureReady = $true
$ElevatedWorker = $true
$AcceptDockerLicense = $true
$code = Invoke-SetupMain
Assert-Test ($code -eq 0 -and (($script:provisionCalls -join ',') -eq 'features,wsl,docker')) 'no-restart first install runs features, WSL, and Docker Desktop in order'
Assert-Test ($script:cliConfiguredState -and $script:cliConfiguredState.ready) 'ready Desktop install configures the CLI environment'

Restore-TestFunctions
function Get-SetupHostState { return (New-TestState -DockerCommand 'custom-docker') }
$CheckOnly = $false
$EnsureReady = $true
$ElevatedWorker = $false
$AcceptDockerLicense = $false
$code = Invoke-SetupMain
Assert-Test ($code -eq 1) 'unreachable custom engine exits 1 without changing host'

# WSL has several supported install/update paths. An exit 0 from the first one
# is not proof that Windows needs a reboot; keep trying the remaining paths.
$originalWslInfo = (Get-Command -Name 'Get-SetupWslInfo' -CommandType Function).ScriptBlock
$originalNative = (Get-Command -Name 'Invoke-SetupNative' -CommandType Function).ScriptBlock
$script:wslAttempts = 0
function Get-SetupWslInfo {
    if ($script:wslAttempts -ge 2) { return [pscustomobject]@{ Executable = 'wsl.exe'; Ready = $true; Version = '2.6.1' } }
    return [pscustomobject]@{ Executable = 'wsl.exe'; Ready = $false; Version = '' }
}
function Invoke-SetupNative {
    param([string]$FilePath, [string[]]$Arguments = @())
    $script:wslAttempts++
    return [pscustomobject]@{ ExitCode = 0; Output = 'The operation completed successfully.' }
}
$result = Initialize-SetupWsl
Assert-Test ($result.Ready -and -not $result.RestartRequired -and $script:wslAttempts -eq 2) 'WSL exit 0 without readiness continues to the next update path'

$script:wslAttempts = 0
function Get-SetupWslInfo { return [pscustomobject]@{ Executable = 'wsl.exe'; Ready = $false; Version = '' } }
$result = Initialize-SetupWsl
Assert-Test (-not $result.Ready -and $result.RestartRequired -and $script:wslAttempts -eq 4) 'WSL restart is requested only after all supported attempts complete without readiness'

$script:wslAttempts = 0
function Invoke-SetupNative {
    param([string]$FilePath, [string[]]$Arguments = @())
    $script:wslAttempts++
    return [pscustomobject]@{ ExitCode = 0; Output = 'The requested operation is successful. Changes will not be effective until the system is rebooted.' }
}
$result = Initialize-SetupWsl
Assert-Test (-not $result.Ready -and $result.RestartRequired -and $script:wslAttempts -eq 1) 'WSL explicit restart-required output stops provisioning without retry loops'

Set-Item -Path 'function:Get-SetupWslInfo' -Value $originalWslInfo
Set-Item -Path 'function:Invoke-SetupNative' -Value $originalNative

Write-Host "Runtime setup tests passed: $script:passed"
