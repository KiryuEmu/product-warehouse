#requires -Version 5.1
<#
产品仓库 · 一键启动脚本（由项目根目录的 一键启动.exe 调用）

双击 exe 后依次完成：
  1. 启动 PostgreSQL / Redis（复用 scripts/start-infra.ps1，Docker Compose）
  2. 启动已构建的后端 jar（缺失时才用 Maven 打包，跳过测试）
  3. 启动 Vite 前端（node_modules 缺失时先 pnpm install）
  4. 健康检查通过后打开 http://127.0.0.1:5173/

命令行：
  一键启动.exe                 正常一键启动并打开浏览器
  一键启动.exe -NoBrowser      不打开浏览器
  一键启动.exe -Stop           只停止由本启动器启动的后端与前端（不停止数据库/Redis）

说明：
  - 重复运行会复用已就绪的同版本后端与前端，不会重复启动。
  - 后端与前端在后台运行；关闭黑框不会停止它们。
  - 日志位于 logs\one-click\，本脚本不打印 .env 中的密钥。
#>
[CmdletBinding()]
param(
    [switch]$NoBrowser,
    [switch]$Stop
)

Set-StrictMode -Version 2.0
$ErrorActionPreference = 'Stop'

$projectDir = Split-Path -Parent $PSScriptRoot
$backendDir = Join-Path $projectDir 'backend'
$frontendDir = Join-Path $projectDir 'frontend'
$logsDir = Join-Path $projectDir 'logs'
$runtimeDir = Join-Path $logsDir 'one-click'
$logFile = Join-Path $runtimeDir 'launcher.log'
$backendPidFile = Join-Path $runtimeDir 'backend.pid'
$frontendPidFile = Join-Path $runtimeDir 'frontend.pid'
$frontendPort = 5173
$frontendUrl = 'http://127.0.0.1:5173/'
$runtimeConfigScript = Join-Path $PSScriptRoot 'runtime-config.ps1'
if (-not (Test-Path -LiteralPath $runtimeConfigScript -PathType Leaf)) { throw ('找不到运行时自动配置模块：' + $runtimeConfigScript) }
. $runtimeConfigScript

function Initialize-RuntimeDirectory {
    if (-not (Test-Path -LiteralPath $logsDir)) {
        New-Item -ItemType Directory -Path $logsDir -Force | Out-Null
    }
    if (-not (Test-Path -LiteralPath $runtimeDir)) {
        New-Item -ItemType Directory -Path $runtimeDir -Force | Out-Null
    }
}

function Write-LauncherLog {
    param(
        [string]$Message,
        [ValidateSet('INFO', 'OK', 'WARN', 'ERROR', 'STEP')]
        [string]$Level = 'INFO'
    )
    $color = 'Gray'
    switch ($Level) {
        'OK'    { $color = 'Green' }
        'WARN'  { $color = 'Yellow' }
        'ERROR' { $color = 'Red' }
        'STEP'  { $color = 'Cyan' }
    }
    $line = '[' + (Get-Date -Format 'HH:mm:ss') + '] [' + $Level + '] ' + $Message
    Write-Host $line -ForegroundColor $color
    try {
        Add-Content -LiteralPath $logFile -Value $line -Encoding UTF8
    } catch {
        # Console output is still available when the log file cannot be written.
    }
}

function Update-SessionPath {
    $machinePath = [Environment]::GetEnvironmentVariable('Path', 'Machine')
    $userPath = [Environment]::GetEnvironmentVariable('Path', 'User')
    $env:Path = "$machinePath;$userPath"
    $plugins = [Environment]::GetEnvironmentVariable('DOCKER_CLI_PLUGINS_EXTRA_DIRS', 'User')
    if ($plugins) { $env:DOCKER_CLI_PLUGINS_EXTRA_DIRS = $plugins }
}

function Import-ProjectEnv {
    $envFile = Join-Path $projectDir '.env'
    $envExample = Join-Path $projectDir '.env.example'
    if (-not (Test-Path -LiteralPath $envFile) -and (Test-Path -LiteralPath $envExample)) {
        if (Initialize-RuntimeEnvironmentFile -Path $envFile -TemplatePath $envExample) {
            Write-LauncherLog '首次启动：已基于 .env.example 创建开发配置，并生成独立的 PostgreSQL、Redis、JWT 与微信凭据密钥。' 'INFO'
        }
    }
    if (-not (Test-Path -LiteralPath $envFile)) {
        Write-LauncherLog '未找到 .env，将使用 application.yml 默认值。' 'WARN'
        return
    }
    foreach ($raw in Get-Content -LiteralPath $envFile -Encoding UTF8) {
        $line = $raw.Trim()
        if (-not $line -or $line.StartsWith('#')) { continue }
        $idx = $line.IndexOf('=')
        if ($idx -lt 1) { continue }
        $name = $line.Substring(0, $idx).Trim()
        $value = $line.Substring($idx + 1)
        [Environment]::SetEnvironmentVariable($name, $value, 'Process')
    }
}

function Get-BackendVersionFromPom {
    $pomPath = Join-Path $backendDir 'pom.xml'
    if (-not (Test-Path -LiteralPath $pomPath)) {
        throw "找不到后端 pom.xml：$pomPath"
    }
    $text = Get-Content -LiteralPath $pomPath -Raw -Encoding UTF8
    $match = [regex]::Match($text, '(?s)<artifactId>\s*product-warehouse-backend\s*</artifactId>\s*<version>\s*([^<\s]+)\s*</version>')
    if (-not $match.Success) {
        throw '无法从 backend\pom.xml 读取项目版本号。'
    }
    return $match.Groups[1].Value
}

function Resolve-JavaPath {
    $candidates = New-Object System.Collections.Generic.List[string]
    if ($env:JAVA_HOME) {
        $candidates.Add((Join-Path $env:JAVA_HOME 'bin\java.exe'))
    }
    $candidates.Add('E:\JDK\Java 21\bin\java.exe')
    $javaCommand = Get-Command java.exe -ErrorAction SilentlyContinue
    if ($javaCommand) { $candidates.Add([string]$javaCommand.Source) }
    foreach ($candidate in $candidates) {
        if ($candidate -and (Test-Path -LiteralPath $candidate)) { return $candidate }
    }
    return $null
}

function Resolve-NodePath {
    $candidates = New-Object System.Collections.Generic.List[string]
    $nodeCommand = Get-Command node.exe -ErrorAction SilentlyContinue
    if ($nodeCommand) { $candidates.Add([string]$nodeCommand.Source) }
    $candidates.Add('D:\Program Files\nodejs\node.exe')
    $candidates.Add('C:\Program Files\nodejs\node.exe')
    foreach ($candidate in $candidates) {
        if ($candidate -and (Test-Path -LiteralPath $candidate)) { return $candidate }
    }
    return $null
}

function Resolve-MavenPath {
    $mvnCommand = Get-Command mvn.cmd -ErrorAction SilentlyContinue
    if ($mvnCommand) { return [string]$mvnCommand.Source }
    $candidates = @(
        'D:\dev-tools\apache-maven-3.9.16\bin\mvn.cmd',
        'D:\apache-maven-3.9.0-bin\apache-maven-3.9.0\bin\mvn.cmd'
    )
    foreach ($candidate in $candidates) {
        if (Test-Path -LiteralPath $candidate) { return $candidate }
    }
    return $null
}

function Resolve-PnpmPath {
    $pnpmCommand = Get-Command pnpm.cmd -ErrorAction SilentlyContinue
    if ($pnpmCommand) { return [string]$pnpmCommand.Source }
    $fallback = Join-Path $env:APPDATA 'npm\pnpm.cmd'
    if ($fallback -and (Test-Path -LiteralPath $fallback)) { return $fallback }
    return $null
}

function Show-LogTail {
    param([string]$Path, [int]$Lines = 25)
    if (Test-Path -LiteralPath $Path) {
        Write-Host ('--- ' + (Split-Path -Leaf $Path) + '（最后 ' + $Lines + ' 行）---') -ForegroundColor DarkYellow
        try {
            Get-Content -LiteralPath $Path -Tail $Lines -Encoding UTF8 -ErrorAction Stop | ForEach-Object {
                Write-Host ('  ' + $_) -ForegroundColor DarkGray
            }
        } catch {
            Write-Host '  （日志无法读取）' -ForegroundColor DarkGray
        }
    }
}

function Test-LoopbackPortOpen {
    param([int]$Port)
    $client = $null
    try {
        $client = New-Object System.Net.Sockets.TcpClient
        $async = $client.BeginConnect('127.0.0.1', $Port, $null, $null)
        if (-not $async.AsyncWaitHandle.WaitOne(500)) { return $false }
        $client.EndConnect($async)
        return $true
    } catch {
        return $false
    } finally {
        if ($client) { $client.Close() }
    }
}

function Get-PortOwnerLabel {
    param([int]$Port)
    try {
        $connection = Get-NetTCPConnection -State Listen -LocalPort $Port -ErrorAction Stop | Select-Object -First 1
        if ($connection) {
            $owner = Get-Process -Id $connection.OwningProcess -ErrorAction SilentlyContinue
            if ($owner) {
                return ('PID ' + $owner.Id + '，进程 ' + $owner.ProcessName)
            }
        }
    } catch { }
    return ''
}

function Invoke-HttpProbe {
    param([string]$Url, [int]$TimeoutSec = 3)
    $response = $null
    try {
        # Read raw bytes instead of Invoke-WebRequest.Content. Windows PowerShell 5.1
        # can expose actuator JSON as byte[] ("123 34 ...") and can decode Vite's
        # text/html (without charset) as Latin-1, which breaks the UTF-8 title check.
        $request = [System.Net.HttpWebRequest][System.Net.WebRequest]::Create($Url)
        $request.Method = 'GET'
        $request.Timeout = $TimeoutSec * 1000
        $request.ReadWriteTimeout = $TimeoutSec * 1000
        $request.AllowAutoRedirect = $true
        $request.Proxy = $null
        $response = [System.Net.HttpWebResponse]$request.GetResponse()
        $stream = $response.GetResponseStream()
        $memory = New-Object System.IO.MemoryStream
        try {
            $stream.CopyTo($memory)
            $bytes = $memory.ToArray()
        } finally {
            $memory.Dispose()
            $stream.Dispose()
        }
        return [pscustomobject]@{
            Ok = $true
            StatusCode = [int]$response.StatusCode
            Content = [System.Text.Encoding]::UTF8.GetString($bytes)
        }
    } catch {
        return [pscustomobject]@{ Ok = $false; StatusCode = 0; Content = '' }
    } finally {
        if ($response) { $response.Close() }
    }
}

function Get-BackendProbe {
    param([int]$Port, [string]$ExpectedVersion)
    if (-not (Test-LoopbackPortOpen -Port $Port)) {
        return [pscustomobject]@{ State = 'Stopped'; Version = ''; Detail = '' }
    }
    $base = 'http://127.0.0.1:' + $Port
    $health = Invoke-HttpProbe -Url ($base + '/actuator/health') -TimeoutSec 2
    if (-not $health.Ok -or $health.StatusCode -ne 200) {
        return [pscustomobject]@{ State = 'Occupied'; Version = ''; Detail = '健康检查无响应' }
    }
    try {
        $healthJson = $health.Content | ConvertFrom-Json
        if ([string]$healthJson.status -ne 'UP') {
            return [pscustomobject]@{ State = 'Occupied'; Version = ''; Detail = '健康状态不是 UP' }
        }
    } catch {
        return [pscustomobject]@{ State = 'Occupied'; Version = ''; Detail = '健康检查返回不是预期的 JSON' }
    }
    $info = Invoke-HttpProbe -Url ($base + '/actuator/info') -TimeoutSec 3
    $version = ''
    if ($info.Ok -and $info.StatusCode -eq 200) {
        try {
            $infoJson = $info.Content | ConvertFrom-Json
            if ($infoJson.PSObject.Properties['app']) {
                $app = $infoJson.app
                if ($app -and $app.PSObject.Properties['version']) {
                    $version = [string]$app.version
                }
            }
        } catch { }
    }
    if ($version -eq $ExpectedVersion) {
        return [pscustomobject]@{ State = 'Ready'; Version = $version; Detail = '' }
    }
    if ($version) {
        return [pscustomobject]@{ State = 'VersionMismatch'; Version = $version; Detail = '' }
    }
    return [pscustomobject]@{ State = 'Occupied'; Version = ''; Detail = '该端口上的服务不是可识别的 Product Warehouse 后端' }
}

function Get-FrontendProbe {
    if (-not (Test-LoopbackPortOpen -Port $frontendPort)) {
        return [pscustomobject]@{ State = 'Stopped'; Detail = '' }
    }
    $response = Invoke-HttpProbe -Url $frontendUrl -TimeoutSec 3
    if ($response.Ok -and $response.StatusCode -eq 200 -and $response.Content -match '<title>\s*产品仓库\s*</title>') {
        return [pscustomobject]@{ State = 'Ready'; Detail = '' }
    }
    return [pscustomobject]@{ State = 'Occupied'; Detail = '端口已被其他程序占用，或未返回产品仓库页面' }
}

function Save-PidFile {
    param([string]$Path, [int]$ProcessId)
    Set-Content -LiteralPath $Path -Value ([string]$ProcessId) -Encoding ASCII
}

function Stop-ProcessTree {
    param([int]$ProcessId)
    $process = Get-Process -Id $ProcessId -ErrorAction SilentlyContinue
    if ($process) {
        & taskkill.exe /PID $ProcessId /T /F 2>$null | Out-Null
        Start-Sleep -Milliseconds 400
    }
}

function Stop-RecordedService {
    param([string]$Name, [string]$PidFile, [string]$ExpectedPattern)
    if (-not (Test-Path -LiteralPath $PidFile)) {
        Write-LauncherLog ($Name + ' 没有由本启动器记录的运行进程。') 'INFO'
        return 0
    }
    $rawPid = ''
    try { $rawPid = (Get-Content -LiteralPath $PidFile -Raw -ErrorAction Stop).Trim() } catch { }
    if ($rawPid -notmatch '^\d+$') {
        Remove-Item -LiteralPath $PidFile -Force -ErrorAction SilentlyContinue
        Write-LauncherLog ($Name + ' 的 PID 记录无效，已清理该记录。') 'WARN'
        return 0
    }
    $servicePid = [int]$rawPid
    $process = Get-Process -Id $servicePid -ErrorAction SilentlyContinue
    if (-not $process) {
        Remove-Item -LiteralPath $PidFile -Force -ErrorAction SilentlyContinue
        Write-LauncherLog ($Name + ' 已经停止（清理了过期 PID 记录）。') 'INFO'
        return 0
    }
    $commandLine = ''
    try {
        $cim = Get-CimInstance Win32_Process -Filter ('ProcessId = ' + $servicePid) -ErrorAction Stop
        if ($cim) { $commandLine = [string]$cim.CommandLine }
    } catch { }
    if (-not $commandLine -or $commandLine -notmatch $ExpectedPattern) {
        Remove-Item -LiteralPath $PidFile -Force -ErrorAction SilentlyContinue
        Write-LauncherLog ($Name + ' 的 PID ' + $servicePid + ' 已不属于本项目进程，为避免误停已跳过并清理记录。') 'WARN'
        return 0
    }
    Write-LauncherLog ('正在停止 ' + $Name + '（PID ' + $servicePid + '）...') 'STEP'
    Stop-ProcessTree -ProcessId $servicePid
    $still = Get-Process -Id $servicePid -ErrorAction SilentlyContinue
    Remove-Item -LiteralPath $PidFile -Force -ErrorAction SilentlyContinue
    if ($still) {
        Write-LauncherLog ($Name + ' 未能在预期时间内停止，请手动结束 PID ' + $servicePid + '。') 'ERROR'
        return 1
    }
    Write-LauncherLog ($Name + ' 已停止。') 'OK'
    return 0
}

function Invoke-StopMode {
    Write-LauncherLog '===== 产品仓库 · 停止一键启动的服务 =====' 'STEP'
    Import-ProjectEnv
    $errors = 0
    $errors += Stop-RecordedService -Name '后端' -PidFile $backendPidFile -ExpectedPattern 'product-warehouse-backend-'
    $errors += Stop-RecordedService -Name '前端' -PidFile $frontendPidFile -ExpectedPattern 'node_modules[\\/]vite[\\/]bin[\\/]vite\.js'
    $stoppedBackendPort = ConvertTo-RuntimePortValue -Value $env:SERVER_PORT -Default 8080
    $stoppedFrontendPort = ConvertTo-RuntimePortValue -Value $env:DEV_FRONTEND_PORT -Default 5173
    $backendStill = Test-LoopbackPortOpen -Port $stoppedBackendPort
    $frontendStill = Test-LoopbackPortOpen -Port $stoppedFrontendPort
    if ($backendStill -or $frontendStill) {
        Write-LauncherLog ('端口 ' + $stoppedBackendPort + ' 或 ' + $stoppedFrontendPort + ' 仍有服务在监听；本命令只停止由一键启动器启动并记录了 PID 的进程，其它服务不会被结束。') 'WARN'
    }
    if ($errors -gt 0) {
        Write-LauncherLog '停止过程中有服务未能结束，请查看上方信息。' 'ERROR'
        return 1
    }
    Write-LauncherLog '停止完成（PostgreSQL / Redis 保持运行）。' 'OK'
    return 0
}

function Ensure-BackendJar {
    param([string]$ExpectedVersion, [string]$MavenPath)
    $jarPath = Join-Path (Join-Path $backendDir 'target') ('product-warehouse-backend-' + $ExpectedVersion + '.jar')
    if (Test-Path -LiteralPath $jarPath) { return $jarPath }

    Write-LauncherLog ('未找到后端运行包 ' + $jarPath + '，开始构建（跳过测试）。首次可能需要几十秒...') 'WARN'
    if (-not $MavenPath) {
        throw '未找到已构建的后端 jar，也未找到 Maven（mvn.cmd）。请安装 Maven 或在 backend 目录执行 mvn clean package。'
    }
    $buildLog = Join-Path $runtimeDir 'backend-build.log'
    $previous = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    Push-Location $backendDir
    try {
        & $MavenPath '-q' '-DskipTests' 'package' *> $buildLog
        $rc = $LASTEXITCODE
    } finally {
        Pop-Location
        $ErrorActionPreference = $previous
    }
    if ($rc -ne 0 -or -not (Test-Path -LiteralPath $jarPath)) {
        Show-LogTail -Path $buildLog -Lines 30
        throw ('后端构建失败（退出码 ' + $rc + '）。请查看 logs\one-click\backend-build.log。')
    }
    Write-LauncherLog ('后端构建完成：' + (Split-Path -Leaf $jarPath)) 'OK'
    return $jarPath
}

function Start-BackendProcess {
    param([string]$JavaPath, [string]$JarPath)
    $outLog = Join-Path $runtimeDir 'backend.out.log'
    $errLog = Join-Path $runtimeDir 'backend.err.log'
    Remove-Item -LiteralPath $outLog, $errLog -Force -ErrorAction SilentlyContinue
    $javaArgs = @(
        '-Dstdout.encoding=UTF-8',
        '-Dstderr.encoding=UTF-8',
        '-jar',
        ('"' + $JarPath + '"'),
        '--spring.output.ansi.enabled=never'
    )
    $process = Start-Process -FilePath $JavaPath -ArgumentList $javaArgs -WorkingDirectory $backendDir -WindowStyle Hidden -RedirectStandardOutput $outLog -RedirectStandardError $errLog -PassThru -ErrorAction Stop
    Save-PidFile -Path $backendPidFile -ProcessId $process.Id
    Write-LauncherLog ('后端进程已启动（PID ' + $process.Id + '，日志 logs\one-click\backend.out.log）。') 'INFO'
    return $process
}

function Ensure-FrontendDependencies {
    $nodeModules = Join-Path $frontendDir 'node_modules'
    $viteEntry = Join-Path (Join-Path (Join-Path $nodeModules 'vite') 'bin') 'vite.js'
    if (Test-Path -LiteralPath $nodeModules) {
        if (-not (Test-Path -LiteralPath $viteEntry)) {
            throw 'frontend\node_modules 存在但缺少 vite，请删除该目录后重新启动（将自动 pnpm install）。'
        }
        return
    }
    Write-LauncherLog '前端依赖尚未安装，正在执行 pnpm install --frozen-lockfile...' 'WARN'
    $pnpmPath = Resolve-PnpmPath
    if (-not $pnpmPath) {
        throw '未找到 pnpm.cmd。请先安装 Node.js 20.19+ 并执行 npm install -g pnpm@12.30.1。'
    }
    $installLog = Join-Path $runtimeDir 'frontend-install.log'
    $previous = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    Push-Location $frontendDir
    try {
        & $pnpmPath 'install' '--frozen-lockfile' *> $installLog
        $rc = $LASTEXITCODE
    } finally {
        Pop-Location
        $ErrorActionPreference = $previous
    }
    if ($rc -ne 0 -or -not (Test-Path -LiteralPath $viteEntry)) {
        Show-LogTail -Path $installLog -Lines 30
        throw ('前端依赖安装失败（退出码 ' + $rc + '）。请查看 logs\one-click\frontend-install.log。')
    }
    Write-LauncherLog '前端依赖安装完成。' 'OK'
}

function Start-FrontendProcess {
    param([string]$NodePath)
    Ensure-FrontendDependencies
    $viteEntry = Join-Path $frontendDir 'node_modules\vite\bin\vite.js'
    $outLog = Join-Path $runtimeDir 'frontend.out.log'
    $errLog = Join-Path $runtimeDir 'frontend.err.log'
    Remove-Item -LiteralPath $outLog, $errLog -Force -ErrorAction SilentlyContinue
    $nodeArgs = @(
        ('"' + $viteEntry + '"'),
        '--host', '127.0.0.1',
        '--port', [string]$frontendPort,
        '--strictPort'
    )
    $process = Start-Process -FilePath $NodePath -ArgumentList $nodeArgs -WorkingDirectory $frontendDir -WindowStyle Hidden -RedirectStandardOutput $outLog -RedirectStandardError $errLog -PassThru -ErrorAction Stop
    Save-PidFile -Path $frontendPidFile -ProcessId $process.Id
    Write-LauncherLog ('前端进程已启动（PID ' + $process.Id + '，日志 logs\one-click\frontend.out.log）。') 'INFO'
    return $process
}

function Wait-BackendReady {
    param([System.Diagnostics.Process]$Process, [int]$Port, [string]$ExpectedVersion, [int]$TimeoutSeconds)
    $deadline = (Get-Date).AddSeconds($TimeoutSeconds)
    while ((Get-Date) -lt $deadline) {
        $probe = Get-BackendProbe -Port $Port -ExpectedVersion $ExpectedVersion
        if ($probe.State -eq 'Ready') { return $probe }
        $Process.Refresh()
        if ($Process.HasExited) {
            return [pscustomobject]@{ State = 'Exited'; Version = ''; Detail = ('退出码 ' + $Process.ExitCode) }
        }
        Start-Sleep -Milliseconds 700
    }
    return [pscustomobject]@{ State = 'Timeout'; Version = ''; Detail = '等待超时' }
}

function Wait-FrontendReady {
    param([System.Diagnostics.Process]$Process, [int]$TimeoutSeconds)
    $deadline = (Get-Date).AddSeconds($TimeoutSeconds)
    while ((Get-Date) -lt $deadline) {
        $probe = Get-FrontendProbe
        if ($probe.State -eq 'Ready') { return $probe }
        $Process.Refresh()
        if ($Process.HasExited) {
            return [pscustomobject]@{ State = 'Exited'; Detail = ('退出码 ' + $Process.ExitCode) }
        }
        Start-Sleep -Milliseconds 500
    }
    return [pscustomobject]@{ State = 'Timeout'; Detail = '等待超时' }
}

function Invoke-Main {
    Write-LauncherLog '==============================================' 'STEP'
    Write-LauncherLog '产品仓库 · 一键启动' 'STEP'
    Initialize-RuntimeDirectory
    Update-SessionPath
    Import-ProjectEnv

    $backendPort = ConvertTo-RuntimePortValue -Value $env:SERVER_PORT -Default 8080
    $frontendPort = ConvertTo-RuntimePortValue -Value $env:DEV_FRONTEND_PORT -Default 5173
    $frontendUrl = 'http://127.0.0.1:' + $frontendPort + '/'
    $expectedVersion = Get-BackendVersionFromPom
    Write-LauncherLog ('项目版本 v' + $expectedVersion + ' · 项目目录：' + $projectDir) 'INFO'

    # 先探测已有服务：只有同版本健康后端与其对应的前端同时可用时才复用；
    # 其他占用不再要求用户手动改端口，而是保留已有配置并选择新端口。
    $backendProbe = Get-BackendProbe -Port $backendPort -ExpectedVersion $expectedVersion
    $frontendProbe = Get-FrontendProbe
    $reuseBackend = ($backendProbe.State -eq 'Ready')
    $reuseFrontend = ($reuseBackend -and $frontendProbe.State -eq 'Ready')
    if (-not $reuseBackend -and $backendProbe.State -ne 'Stopped') {
        Write-LauncherLog ('端口 ' + $backendPort + ' 上已有其他服务（' + $backendProbe.State + '），将自动选择空闲后端端口。') 'WARN'
    }
    if (-not $reuseFrontend -and $frontendProbe.State -eq 'Occupied') {
        Write-LauncherLog ('端口 ' + $frontendPort + ' 已有其他监听，将自动选择空闲前端端口。') 'WARN'
    }

    $dockerCommand = Resolve-RuntimeDockerCli
    if ($dockerCommand) {
        try {
            $dockerDesktopExe = Get-RuntimeDockerDesktopExecutable
            $dockerPlugin = Find-RuntimeDockerDesktopPlugin -DesktopPath $dockerDesktopExe -DockerCli $dockerCommand
            Set-RuntimeDockerCliEnvironment -DockerCli $dockerCommand -DockerDesktop $dockerDesktopExe -PluginDirectory $dockerPlugin | Out-Null
        }
        catch { }
    }
    $ownedPorts = @()
    if ($dockerCommand) {
        # docker-compose.yml fixes this project name. Own PostgreSQL/Redis
        # mappings are reusable and keep their volumes; everything else moves.
        $ownedPorts = @(Get-RuntimeOwnedPublishedPorts -DockerPath ([string]$dockerCommand) -ProjectName 'management-system' -Services @('postgres', 'redis'))
    }
    if ($reuseBackend) { $ownedPorts += $backendPort }
    if ($reuseFrontend) { $ownedPorts += $frontendPort }
    $config = Update-RuntimeEnvironment -Path (Join-Path $projectDir '.env') -Owned $ownedPorts -SyncDatabaseUrl -SyncCors -SyncViteProxyTarget -PortKeys @{
        postgres = 'POSTGRES_PORT'; redis = 'REDIS_PORT'; backend = 'SERVER_PORT'; frontend = 'DEV_FRONTEND_PORT'
    } -Defaults @{ postgres = 15432; redis = 16379; backend = 8080; frontend = 5173 }
    if ($config.Changed) {
        Import-ProjectEnv
        Write-LauncherLog ('自动配置已更新：PostgreSQL ' + $config.PreviousPorts.postgres + '→' + $config.Ports.postgres + '，Redis ' + $config.PreviousPorts.redis + '→' + $config.Ports.redis + '，后端 ' + $config.PreviousPorts.backend + '→' + $config.Ports.backend + '，前端 ' + $config.PreviousPorts.frontend + '→' + $config.Ports.frontend + '；原密钥与数据卷不变。') 'INFO'
    }
    $backendPort = [int]$config.Ports.backend
    $frontendPort = [int]$config.Ports.frontend
    $frontendUrl = 'http://127.0.0.1:' + $frontendPort + '/'
    $env:VITE_PROXY_TARGET = 'http://127.0.0.1:' + $backendPort
    if (-not $reuseBackend) { $backendProbe = Get-BackendProbe -Port $backendPort -ExpectedVersion $expectedVersion }
    if (-not $reuseFrontend) { $frontendProbe = Get-FrontendProbe }
    if ($backendProbe.State -eq 'Occupied' -or $backendProbe.State -eq 'VersionMismatch') {
        throw ('自动选择的端口 ' + $backendPort + ' 刚刚被其他服务占用，请重试启动。')
    }
    if ($frontendProbe.State -eq 'Occupied') {
        throw ('自动选择的端口 ' + $frontendPort + ' 刚刚被其他服务占用，请重试启动。')
    }

    $backendProcess = $null
    $frontendProcess = $null
    $backendStarted = $false
    $frontendStarted = $false
    $startedAt = Get-Date
    try {
        if ($backendProbe.State -eq 'Ready') {
            Write-LauncherLog ('复用已在运行的后端 v' + $expectedVersion + '：http://127.0.0.1:' + $backendPort) 'OK'
        } else {
            Write-LauncherLog '第 1/3 步：启动 PostgreSQL 与 Redis（Docker Compose）...' 'STEP'
            $infraScript = Join-Path $PSScriptRoot 'start-infra.ps1'
            if (-not (Test-Path -LiteralPath $infraScript)) {
                throw ('找不到基础服务脚本：' + $infraScript)
            }
            & powershell.exe -NoLogo -NoProfile -ExecutionPolicy Bypass -File $infraScript
            if ($LASTEXITCODE -ne 0) {
                throw ('数据库 / Redis 启动失败（退出码 ' + $LASTEXITCODE + '）。请检查 Docker 是否正在运行，以及 scripts\start-infra.ps1 的输出。')
            }
            Write-LauncherLog '基础服务已就绪。' 'OK'

            $javaPath = Resolve-JavaPath
            if (-not $javaPath) {
                throw '未找到 Java。请安装 JDK 21（当前项目需要 Java 21），或检查 JAVA_HOME / PATH。'
            }
            $mavenPath = Resolve-MavenPath
            $jarPath = Ensure-BackendJar -ExpectedVersion $expectedVersion -MavenPath $mavenPath
            Write-LauncherLog ('第 2/3 步：启动后端 ' + $javaPath) 'STEP'
            $backendProcess = Start-BackendProcess -JavaPath $javaPath -JarPath $jarPath
            $backendStarted = $true
            $result = Wait-BackendReady -Process $backendProcess -Port $backendPort -ExpectedVersion $expectedVersion -TimeoutSeconds 180
            if ($result.State -ne 'Ready') {
                Show-LogTail -Path (Join-Path $runtimeDir 'backend.out.log') -Lines 30
                Show-LogTail -Path (Join-Path $runtimeDir 'backend.err.log') -Lines 15
                throw ('后端未能在预期时间内就绪（' + $result.State + '，' + $result.Detail + '）。请查看 logs\one-click\backend.out.log。')
            }
            Write-LauncherLog ('后端已就绪：http://127.0.0.1:' + $backendPort + '（v' + $expectedVersion + '）') 'OK'
        }

        if ($frontendProbe.State -eq 'Ready') {
            Write-LauncherLog ('复用已在运行的前端：' + $frontendUrl) 'OK'
        } else {
            $nodePath = Resolve-NodePath
            if (-not $nodePath) {
                throw '未找到 Node.js。请安装 Node.js 20.19+ 并加入 PATH。'
            }
            $nodeVersionText = ''
            try { $nodeVersionText = (& $nodePath '--version' | Out-String).Trim() } catch { }
            if ($nodeVersionText -notmatch '^v(\d+)\.(\d+)') {
                throw ('无法识别 Node.js 版本：' + $nodeVersionText)
            }
            $nodeMajor = [int]$Matches[1]
            $nodeMinor = [int]$Matches[2]
            if ($nodeMajor -lt 20 -or ($nodeMajor -eq 20 -and $nodeMinor -lt 19)) {
                throw ('Node.js 版本过低：' + $nodeVersionText + '。前端需要 Node.js 20.19 及以上。')
            }
            Write-LauncherLog ('第 3/3 步：启动前端 Vite（Node ' + $nodeVersionText + '）...') 'STEP'
            $frontendProcess = Start-FrontendProcess -NodePath $nodePath
            $frontendStarted = $true
            $result = Wait-FrontendReady -Process $frontendProcess -TimeoutSeconds 90
            if ($result.State -ne 'Ready') {
                Show-LogTail -Path (Join-Path $runtimeDir 'frontend.out.log') -Lines 25
                Show-LogTail -Path (Join-Path $runtimeDir 'frontend.err.log') -Lines 25
                throw ('前端未能在预期时间内就绪（' + $result.State + '，' + $result.Detail + '）。请查看 logs\one-click\frontend.out.log。')
            }
            Write-LauncherLog ('前端已就绪：' + $frontendUrl) 'OK'
        }
    } catch {
        if ($frontendStarted -and $frontendProcess) {
            Write-LauncherLog '启动未完成，正在回收本次启动的前端进程...' 'WARN'
            Stop-ProcessTree -ProcessId $frontendProcess.Id
            Remove-Item -LiteralPath $frontendPidFile -Force -ErrorAction SilentlyContinue
        }
        if ($backendStarted -and $backendProcess) {
            Write-LauncherLog '启动未完成，正在回收本次启动的后端进程...' 'WARN'
            Stop-ProcessTree -ProcessId $backendProcess.Id
            Remove-Item -LiteralPath $backendPidFile -Force -ErrorAction SilentlyContinue
        }
        throw
    }

    $elapsed = [int]((Get-Date) - $startedAt).TotalSeconds
    Write-Host ''
    Write-LauncherLog ('启动成功（用时 ' + $elapsed + ' 秒）。') 'OK'
    Write-Host ('  系统地址：' + $frontendUrl) -ForegroundColor Green
    Write-Host ('  后端接口：http://127.0.0.1:' + $backendPort + '/api') -ForegroundColor Gray
    Write-Host '  开发账号：见 README.md 的演示账号表（默认开发数据）。' -ForegroundColor Gray
    Write-Host '  日志目录：logs\one-click\' -ForegroundColor Gray
    Write-Host '  停止服务：在本目录命令行执行  .\一键启动.exe -Stop' -ForegroundColor Gray
    Write-Host '  关闭此窗口不会停止后台服务。' -ForegroundColor Gray
    Write-Host ''

    if ($NoBrowser) {
        Write-LauncherLog '已指定 -NoBrowser，未打开浏览器。' 'INFO'
    } else {
        try {
            Start-Process -FilePath $frontendUrl
            Write-LauncherLog ('已请求默认浏览器打开：' + $frontendUrl) 'OK'
        } catch {
            Write-LauncherLog ('未能自动打开浏览器，请手动访问：' + $frontendUrl) 'WARN'
        }
    }
    return 0
}

Initialize-RuntimeDirectory
if ($Stop) {
    Update-SessionPath
    $code = Invoke-StopMode
    exit $code
}

try {
    $exitCode = Invoke-Main
    exit $exitCode
} catch {
    $message = $_.Exception.Message
    Write-LauncherLog ('启动失败：' + $message) 'ERROR'
    Write-Host ''
    Write-Host '排障建议：' -ForegroundColor Yellow
    Write-Host '  1. 先查看上方错误与 logs\one-click\ 下的日志。' -ForegroundColor DarkGray
    Write-Host '  2. 确认已安装 Java 21、Node.js 20.19+、pnpm、Docker；端口被占用时会自动切换到空闲端口。' -ForegroundColor DarkGray
    Write-Host '  3. 更多说明见 README.md 的「一键启动」章节。' -ForegroundColor DarkGray
    exit 1
}
