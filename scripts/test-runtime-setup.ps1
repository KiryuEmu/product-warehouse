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
        [string]$DockerCommand = '',
        [bool]$IsAdministrator = $false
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
        dockerDesktopPath = ''
        dockerDesktopInstalled = $DockerDesktopInstalled
        dockerCommand = $DockerCommand
        dockerReady = $DockerReady
        dockerServerVersion = ''
        composeReady = $ComposeReady
        composeVersion = ''
        ready = $DockerReady -and $ComposeReady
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
    Assert-Test ($Plan.Outcome -eq $Outcome) "$Name outcome=$Outcome"
    Assert-Test (($Plan.Actions -join ',') -eq ($Actions -join ',')) "$Name actions=$($Actions -join ',')"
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

$plan = Get-SetupPlan -State (New-TestState -DockerDesktopInstalled $true)
Assert-Actions $plan 'Provision' @('StartDockerDesktop') 'installed Docker Desktop is started'
Assert-Test (-not (Test-SetupRequiresElevation $plan)) 'starting Docker Desktop needs no elevation'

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
foreach ($name in @('Get-SetupHostState', 'Get-SetupPlan', 'Start-SetupDockerDesktopAndWait', 'Invoke-SetupSelfElevation', 'Enable-SetupWindowsFeatures')) {
    $originalFunctions[$name] = (Get-Command -Name $name -CommandType Function).ScriptBlock
}
function Restore-TestFunctions {
    foreach ($name in $originalFunctions.Keys) {
        Set-Item -Path ("function:{0}" -f $name) -Value $originalFunctions[$name]
    }
}

Restore-TestFunctions
function Get-SetupHostState { return (New-TestState -DockerReady $true -ComposeReady $true -DockerCommand 'docker') }
$CheckOnly = $false
$EnsureReady = $true
$nextPlan = Get-SetupPlan -State (Get-SetupHostState)
function Get-SetupPlan { param($State, [switch]$AcceptDockerLicense, [switch]$SkipDockerInstall) return $nextPlan }
$code = Invoke-SetupMain
Assert-Test ($code -eq 0) 'main returns 0 for an already-ready host without elevation'

Restore-TestFunctions
$script:hostCalls = 0
function Get-SetupHostState {
    $script:hostCalls++
    if ($script:hostCalls -le 2) { return (New-TestState -DockerDesktopInstalled $true) }
    return (New-TestState -DockerReady $true -ComposeReady $true -DockerDesktopInstalled $true)
}
$script:desktopStarted = $false
function Start-SetupDockerDesktopAndWait { param($DesktopPath, $TimeoutSeconds) $script:desktopStarted = $true }
$CheckOnly = $false
$EnsureReady = $true
$ElevatedWorker = $false
$code = Invoke-SetupMain
Assert-Test ($code -eq 0 -and $script:desktopStarted) 'main starts an installed-but-stopped Docker Desktop and returns 0 when ready'

Restore-TestFunctions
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
function Get-SetupHostState { return (New-TestState -DockerCommand 'custom-docker') }
$CheckOnly = $false
$EnsureReady = $true
$ElevatedWorker = $false
$AcceptDockerLicense = $false
$code = Invoke-SetupMain
Assert-Test ($code -eq 1) 'unreachable custom engine exits 1 without changing host'

Write-Host "Runtime setup tests passed: $script:passed"
