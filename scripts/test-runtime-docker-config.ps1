#requires -Version 5.1
[CmdletBinding()]
param()

$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'runtime-config.ps1')

$script:passed = 0
function Assert-DockerConfigTest {
    param([bool]$Condition, [string]$Name)
    if (-not $Condition) { throw "FAILED: $Name" }
    $script:passed++
    Write-Host "PASS $Name"
}

$names = @('Path', 'DOCKER_CLI_PLUGINS_EXTRA_DIRS', 'LOCALAPPDATA', 'ProgramFiles', 'ProgramW6432', 'USERPROFILE', 'ProgramData')
$saved = @{}
foreach ($name in $names) { $saved[$name] = [string][Environment]::GetEnvironmentVariable($name, 'Process') }
$root = Join-Path ([IO.Path]::GetTempPath()) ('pw-docker-config-' + [guid]::NewGuid().ToString('N'))

function New-TestFile {
    param([string]$Path)
    $parent = Split-Path -Parent $Path
    if (-not (Test-Path -LiteralPath $parent -PathType Container)) {
        New-Item -ItemType Directory -Path $parent -Force | Out-Null
    }
    [IO.File]::WriteAllText($Path, 'fixture')
}

try {
    $merged = Merge-RuntimePathList -Current 'A;;"B";a\' -Entries @('C', 'b', 'D') -Separator ';'
    Assert-DockerConfigTest ($merged -eq 'A;B;C;D') 'PATH merge drops blanks, quotes, and case-insensitive duplicates'

    $local = Join-Path $root 'LocalAppData'
    $env:LOCALAPPDATA = $local
    $env:ProgramFiles = Join-Path $root 'ProgramFiles'
    $env:ProgramW6432 = Join-Path $root 'ProgramFiles64'
    $env:ProgramData = Join-Path $root 'ProgramData'
    $env:USERPROFILE = Join-Path $root 'UserProfile'
    $env:DOCKER_CLI_PLUGINS_EXTRA_DIRS = ''
    $env:Path = 'C:\Windows\System32'

    $userRoot = Join-Path $local 'Programs\DockerDesktop'
    $userDesktop = Join-Path $userRoot 'Docker Desktop.exe'
    $userCli = Join-Path $userRoot 'resources\bin\docker.exe'
    $userPluginDir = Join-Path $userRoot 'resources\cli-plugins'
    $userPlugin = Join-Path $userPluginDir 'docker-desktop.exe'
    New-TestFile $userDesktop
    New-TestFile $userCli
    New-TestFile $userPlugin

    $desktop = Get-RuntimeDockerDesktopExecutable -SkipRegistry
    Assert-DockerConfigTest ($desktop -ieq [IO.Path]::GetFullPath($userDesktop)) 'per-user Docker Desktop is discovered without PATH'
    $cli = Resolve-RuntimeDockerCli -DesktopPath $desktop -SkipRegistry
    Assert-DockerConfigTest ($cli -ieq [IO.Path]::GetFullPath($userCli)) 'Desktop CLI is resolved from its own resources directory'
    $plugin = Find-RuntimeDockerDesktopPlugin -DesktopPath $desktop -DockerCli $cli
    Assert-DockerConfigTest ($plugin -ieq [IO.Path]::GetFullPath($userPluginDir)) 'Desktop CLI plugin is discovered even when not on PATH'

    $beforePath = [string]$env:Path
    $state = Set-RuntimeDockerCliEnvironment -DockerCli $cli -DockerDesktop $desktop
    Assert-DockerConfigTest ($state.PathChanged -and @($env:Path -split ';') -contains (Split-Path -Parent $cli)) 'current-process PATH gains the Desktop CLI directory'
    Assert-DockerConfigTest (@($env:DOCKER_CLI_PLUGINS_EXTRA_DIRS -split ';') -contains $plugin) 'current-process plugin search path gains the Desktop CLI plugin directory'
    $afterFirst = [string]$env:Path
    $null = Set-RuntimeDockerCliEnvironment -DockerCli $cli -DockerDesktop $desktop
    Assert-DockerConfigTest ([string]$env:Path -eq $afterFirst) 'CLI environment configuration is idempotent'
    Assert-DockerConfigTest ($beforePath -ne $afterFirst) 'fixture starts without the Desktop CLI directory'

    $allRoot = Join-Path $env:ProgramFiles 'Docker\Docker'
    $allDesktop = Join-Path $allRoot 'Docker Desktop.exe'
    $allCli = Join-Path $allRoot 'resources\bin\docker.exe'
    $allPluginDir = Join-Path $allRoot 'resources\cli-plugins'
    New-TestFile $allDesktop
    New-TestFile $allCli
    New-TestFile (Join-Path $allPluginDir 'docker-desktop.exe')
    $env:LOCALAPPDATA = Join-Path $root 'EmptyLocalAppData'
    $desktop = Get-RuntimeDockerDesktopExecutable -SkipRegistry
    Assert-DockerConfigTest ($desktop -ieq [IO.Path]::GetFullPath($allDesktop)) 'all-users Docker Desktop layout is discovered'
    $cli = Resolve-RuntimeDockerCli -DesktopPath $desktop -SkipRegistry
    Assert-DockerConfigTest ($cli -ieq [IO.Path]::GetFullPath($allCli)) 'all-users Desktop CLI layout is discovered'
    $plugin = Find-RuntimeDockerDesktopPlugin -DesktopPath $desktop -DockerCli $cli
    Assert-DockerConfigTest ($plugin -ieq [IO.Path]::GetFullPath($allPluginDir)) 'all-users Desktop plugin directory is discovered'

    $env:ProgramFiles = Join-Path $root 'EmptyProgramFiles'
    $custom = Join-Path $root 'CustomPlugins'
    New-TestFile (Join-Path $custom 'docker-desktop.exe')
    $env:DOCKER_CLI_PLUGINS_EXTRA_DIRS = $custom
    $found = Find-RuntimeDockerDesktopPlugin
    Assert-DockerConfigTest ($found -ieq [IO.Path]::GetFullPath($custom)) 'existing DOCKER_CLI_PLUGINS_EXTRA_DIRS is honored'

    $preferred = Join-Path $root 'CustomDocker\docker.exe'
    New-TestFile $preferred
    $resolved = Resolve-RuntimeDockerCli -Preferred $preferred
    Assert-DockerConfigTest ($resolved -ieq [IO.Path]::GetFullPath($preferred)) 'explicit Docker CLI override remains authoritative'
    Write-Host "Runtime Docker CLI discovery tests passed: $script:passed"
}
finally {
    if (Test-Path -LiteralPath $root -PathType Container) {
        Remove-Item -LiteralPath $root -Recurse -Force -ErrorAction SilentlyContinue
    }
    foreach ($name in $names) { [Environment]::SetEnvironmentVariable($name, $saved[$name], 'Process') }
}
