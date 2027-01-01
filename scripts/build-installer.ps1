#requires -Version 5.1
<#
Build a self-contained per-user Windows installer for Product Warehouse.

The payload uses the already built backend jar and frontend dist so that packaging
does not overwrite a jar that may be locked by the running development service.
Use -RebuildApp before packaging after source changes (stop that service first).
No .env, database, upload, Goods file, log or key is ever copied into the payload.
#>
param(
    [string]$ProjectRoot = (Split-Path -Parent $PSScriptRoot),
    [switch]$RebuildApp,
    [string]$NodeExe = 'D:\Program Files\nodejs\node.exe',
    [string]$JavaHome = $(if ($env:JAVA_HOME) { $env:JAVA_HOME } else { 'E:\JDK\Java 21' }),
    [string]$MakeNsis = $(if ($env:NSIS_MAKENSIS) { $env:NSIS_MAKENSIS } else { 'D:\dev-tools\nsis-3.11\nsis-3.11\makensis.exe' }),
    [string]$MavenCmd = 'D:\dev-tools\apache-maven-3.9.16\bin\mvn.cmd',
    [string]$PnpmCmd = 'pnpm.cmd',
    [string]$MySqlRuntimeDir = $(if ($env:MYSQL_RUNTIME_DIR) { $env:MYSQL_RUNTIME_DIR } else { Join-Path $PSScriptRoot '..\.cache\mysql-8.4.11-trim' }),
    [switch]$KeepStage
)
$ErrorActionPreference = 'Stop'
$ProgressPreference = 'SilentlyContinue'
$root = [IO.Path]::GetFullPath($ProjectRoot)
$pomPath = Join-Path $root 'backend\pom.xml'
[xml]$pom = [IO.File]::ReadAllText($pomPath, [Text.Encoding]::UTF8)
$version = [string]$pom.project.version
if ($version -notmatch '^\d+\.\d+\.\d+$') { throw "Unexpected project version: $version" }
$agentPomPath = Join-Path $root 'auth-agent\pom.xml'
[xml]$agentPom = [IO.File]::ReadAllText($agentPomPath, [Text.Encoding]::UTF8)
if ([string]$agentPom.project.version -ne $version) { throw "auth-agent version $($agentPom.project.version) does not match backend version $version." }
$viVersion = "$version.0"
$jar = Join-Path $root "backend\target\product-warehouse-backend-$version.jar"
$agentJar = Join-Path $root 'auth-agent\target\pw-auth-agent.jar'
$dist = Join-Path $root 'frontend\dist'
$nsisScript = Join-Path $root 'installer\ProductWarehouse.nsi'
$icon = Join-Path $root 'installer\assets\product-warehouse.ico'
$stage = Join-Path $root 'installer\build\stage'
$buildDir = Join-Path $root 'installer\build'
$outputDir = Join-Path $root 'dist\installer'
$output = Join-Path $outputDir "ProductWarehouse-Setup-$version.exe"

function Assert-File([string]$Path, [string]$Label) {
    if (-not (Test-Path -LiteralPath $Path -PathType Leaf)) { throw "$Label not found: $Path" }
}
function Copy-DirectoryContent([string]$Source, [string]$Destination) {
    if (-not (Test-Path -LiteralPath $Source -PathType Container)) { throw "Source directory not found: $Source" }
    New-Item -ItemType Directory -Path $Destination -Force | Out-Null
    Copy-Item -Path (Join-Path $Source '*') -Destination $Destination -Recurse -Force
}

Write-Host "== Product Warehouse installer builder: v$version =="
if ($RebuildApp) {
    if (-not (Test-Path -LiteralPath $MavenCmd)) { throw "Maven not found: $MavenCmd" }
    $jdkBin = Join-Path $JavaHome 'bin'
    if (-not (Test-Path -LiteralPath (Join-Path $jdkBin 'javac.exe'))) { throw "JDK not found: $JavaHome" }
    Write-Host 'Building frontend...'
    Push-Location (Join-Path $root 'frontend')
    try { & $PnpmCmd run build; if ($LASTEXITCODE -ne 0) { throw 'Frontend build failed.' } } finally { Pop-Location }
    Write-Host 'Building backend jar...'
    Push-Location (Join-Path $root 'backend')
    $oldJavaHome = $env:JAVA_HOME
    try {
        $env:JAVA_HOME = $JavaHome
        & $MavenCmd -B -DskipTests package
        if ($LASTEXITCODE -ne 0) { throw 'Backend package failed.' }
        Write-Host 'Building LAN authentication agent jar...'
        & $MavenCmd -B -f $agentPomPath -DskipTests package
        if ($LASTEXITCODE -ne 0) { throw 'Authentication agent package failed.' }
    } finally {
        $env:JAVA_HOME = $oldJavaHome
        Pop-Location
    }
}

Assert-File $jar 'Backend jar'
Assert-File $agentJar 'LAN authentication agent jar (run mvn package in auth-agent)'
Assert-File (Join-Path $dist 'index.html') 'Frontend dist (run pnpm run build)'
Assert-File $nsisScript 'NSIS script'
Assert-File $icon 'Installer icon'
Assert-File $MakeNsis 'NSIS compiler'
Assert-File $NodeExe 'Node runtime'
$jlink = Join-Path $JavaHome 'bin\jlink.exe'
Assert-File $jlink 'jlink'
$csc = Join-Path $env:WINDIR 'Microsoft.NET\Framework64\v4.0.30319\csc.exe'
Assert-File $csc 'C# compiler'
$launcherSource = Join-Path $root 'launcher\OneClickLauncher.cs'
Assert-File $launcherSource 'Launcher source'
$runtimeSource = Join-Path $root 'installer\runtime'
foreach ($name in @('frontend-server.mjs', 'one-click-start.ps1', 'stop-installed.ps1', 'setup-runtime.ps1')) {
    Assert-File (Join-Path $runtimeSource $name) "Runtime source $name"
}
$mysqlRuntime = [IO.Path]::GetFullPath($MySqlRuntimeDir)
foreach ($name in @('bin\mysqld.exe', 'bin\mysql.exe', 'bin\mysqladmin.exe', 'share\english\errmsg.sys', 'bin\msvcp140.dll', 'bin\vcruntime140.dll', 'bin\vcruntime140_1.dll')) {
    Assert-File (Join-Path $mysqlRuntime $name) "Bundled MySQL runtime ($name). Run scripts\prepare-mysql-runtime.ps1 first or pass -MySqlRuntimeDir."
}
$runtimeConfig = Join-Path $root 'scripts\runtime-config.ps1'
Assert-File $runtimeConfig 'Runtime configuration helper'

if (Test-Path -LiteralPath $stage) {
    $resolvedStage = [IO.Path]::GetFullPath($stage)
    if (-not $resolvedStage.StartsWith($root + [IO.Path]::DirectorySeparatorChar)) { throw 'Unexpected stage path.' }
    Remove-Item -LiteralPath $resolvedStage -Recurse -Force
}
foreach ($dir in @($stage, (Join-Path $stage 'app'), (Join-Path $stage 'frontend'), (Join-Path $stage 'runtime\node'), (Join-Path $stage 'runtime\mysql'), (Join-Path $stage 'server'), (Join-Path $stage 'scripts'), $outputDir)) {
    New-Item -ItemType Directory -Path $dir -Force | Out-Null
}

# 1. Application artifacts only: never copy backend/data, backend/logs, Goods or any .env.
# The opt-in LAN feature uses the same bundled JRE for both backend and auth-agent.
Write-Host 'Copying backend jar, LAN authentication agent and frontend dist...'
Copy-Item -LiteralPath $jar -Destination (Join-Path $stage 'app') -Force
Copy-Item -LiteralPath $agentJar -Destination (Join-Path $stage 'app') -Force
# Optional Windows desktop plugin: the backend resolves tools/... relative to its
# working directory (the installed app directory), so bundle the UIA helper here.
$captureHelper = Join-Path $root 'tools\wechat-kuaishou-reader\read-kuaishou-window.ps1'
Assert-File $captureHelper 'WeChat window capture helper'
$captureTargetDir = Join-Path $stage 'app\tools\wechat-kuaishou-reader'
New-Item -ItemType Directory -Path $captureTargetDir -Force | Out-Null
Copy-Item -LiteralPath $captureHelper -Destination $captureTargetDir -Force
Copy-DirectoryContent $dist (Join-Path $stage 'frontend\dist')

# 2. Self-contained Java runtime (no JDK compiler, no external JAVA_HOME needed at run time).
Write-Host 'Building trimmed Java runtime with jlink...'
$jre = Join-Path $stage 'runtime\jre'
$modules = @(
    'java.base', 'java.logging', 'java.xml', 'java.sql', 'java.naming', 'java.management',
    'java.instrument', 'java.security.jgss', 'java.security.sasl', 'java.net.http',
    'java.desktop', 'jdk.unsupported', 'jdk.crypto.ec', 'jdk.crypto.cryptoki',
    'jdk.management', 'jdk.zipfs', 'jdk.unsupported.desktop', 'jdk.httpserver'
) -join ','
& $jlink --add-modules $modules --strip-debug --no-header-files --no-man-pages --compress=zip-6 --output $jre
if ($LASTEXITCODE -ne 0) { throw 'jlink failed.' }
Assert-File (Join-Path $jre 'bin\java.exe') 'Generated Java runtime'

# 3. Portable Node and official MySQL 8.4 runtime. The gateway uses only built-in node:http/https/fs modules.
Write-Host 'Copying bundled Node/MySQL runtimes and runtime scripts...'
Copy-Item -LiteralPath $NodeExe -Destination (Join-Path $stage 'runtime\node\node.exe') -Force
Copy-DirectoryContent $mysqlRuntime (Join-Path $stage 'runtime\mysql')
Assert-File (Join-Path $stage 'runtime\mysql\bin\mysqld.exe') 'Staged MySQL server'
Copy-Item -LiteralPath (Join-Path $runtimeSource 'frontend-server.mjs') -Destination (Join-Path $stage 'server\frontend-server.mjs') -Force
Copy-Item -LiteralPath (Join-Path $runtimeSource 'one-click-start.ps1') -Destination (Join-Path $stage 'scripts\one-click-start.ps1') -Force
Copy-Item -LiteralPath (Join-Path $runtimeSource 'stop-installed.ps1') -Destination (Join-Path $stage 'scripts\stop-installed.ps1') -Force
Copy-Item -LiteralPath (Join-Path $runtimeSource 'setup-runtime.ps1') -Destination (Join-Path $stage 'scripts\setup-runtime.ps1') -Force
Copy-Item -LiteralPath $runtimeConfig -Destination (Join-Path $stage 'scripts\runtime-config.ps1') -Force

# 4. Launcher executable, icon embedded, with the same -NoBrowser/-Stop/-NoPause interface.
Write-Host 'Compiling launcher executable...'
$launcherOut = Join-Path $stage 'ProductWarehouse.exe'
& $csc /nologo /target:winexe /optimize+ "/win32icon:$icon" "/out:$launcherOut" $launcherSource
if ($LASTEXITCODE -ne 0) { throw 'Launcher compilation failed.' }
Assert-File $launcherOut 'Compiled launcher'

# 5. Small metadata files, then compile the NSIS installer.
[IO.File]::WriteAllText((Join-Path $stage 'VERSION'), "$version`n", (New-Object Text.UTF8Encoding($false)))
Copy-Item -LiteralPath (Join-Path $root 'installer\README-INSTALL.txt') -Destination (Join-Path $stage 'README-INSTALL.txt') -Force
Copy-Item -LiteralPath (Join-Path $root 'installer\THIRD-PARTY-NOTICES.txt') -Destination (Join-Path $stage 'THIRD-PARTY-NOTICES.txt') -Force
$payloadBytes = (Get-ChildItem -LiteralPath $stage -Recurse -File | Measure-Object Length -Sum).Sum
Write-Host ("Staged payload: {0:N1} MiB" -f ($payloadBytes / 1MB))

Write-Host 'Compressing installer with NSIS...'
if (Test-Path -LiteralPath $output) { Remove-Item -LiteralPath $output -Force }
$arguments = @("/DVERSION=$version", "/DVI_VERSION=$viVersion", "/DSTAGE_DIR=$stage", "/DOUTPUT_FILE=$output", "/DICON_FILE=$icon", $nsisScript)
& $MakeNsis @arguments | ForEach-Object { Write-Host $_ }
if ($LASTEXITCODE -ne 0) { throw "NSIS failed with exit code $LASTEXITCODE" }
Assert-File $output 'Installer output'
$hash = (Get-FileHash -LiteralPath $output -Algorithm SHA256).Hash.ToLowerInvariant()
$size = (Get-Item -LiteralPath $output).Length
$manifest = [ordered]@{
    product = 'Product Warehouse'
    version = $version
    installer = [IO.Path]::GetFileName($output)
    bytes = $size
    sha256 = $hash
    stagedPayloadBytes = $payloadBytes
    builtAtUtc = [DateTime]::UtcNow.ToString('o')
    architecture = 'win-x64'
    prerequisites = 'Windows 10/11 x64. No administrator rights, WSL 2, Docker Desktop, external Java/Node, PostgreSQL, Redis or separately installed Visual C++ runtime are required at run time.'
    database = 'Bundled MySQL 8.4.11 (loopback only, private data directory under the installation folder)'
    vcRuntime = 'App-local unmodified Microsoft VC++ 14 x64 runtime 14.50.35719.0 (msvcp140.dll, vcruntime140.dll, vcruntime140_1.dll)'
    firstInstallBootstrap = 'scripts/setup-runtime.ps1 (local preflight only; first start generates private .env/MySQL data and selects free ports automatically)'
    runtimeSetupExitCodes = @{ ready = 0; failed = 1 }
    automaticPorts = $true
    lanDiscovery = 'Opt-in LAN mode: backend plus bundled auth-agent.jar; disabled by default. The agent binds its peer TLS port for LAN peers and its token-authenticated control API on loopback.'
}
$manifestPath = Join-Path $outputDir 'ProductWarehouse-Setup-manifest.json'
[IO.File]::WriteAllText($manifestPath, ($manifest | ConvertTo-Json -Depth 4), (New-Object Text.UTF8Encoding($false)))
$shaPath = "$output.sha256"
[IO.File]::WriteAllText($shaPath, "$hash  $([IO.Path]::GetFileName($output))`n", (New-Object Text.UTF8Encoding($false)))
if (-not $KeepStage) {
    Remove-Item -LiteralPath $stage -Recurse -Force
}
Write-Host ''
Write-Host "Installer: $output"
Write-Host ("Size:      {0:N0} bytes ({1:N1} MiB)" -f $size, ($size / 1MB))
Write-Host "SHA-256:   $hash"
Write-Host "Manifest:  $manifestPath"
