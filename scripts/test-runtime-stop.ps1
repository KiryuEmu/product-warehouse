#requires -Version 5.1
# Integration tests for the pre-overlay stop helper. They use a disposable
# installation-shaped folder and a same-user Node listener; no installed
# Product Warehouse instance or Docker volume is touched.
[CmdletBinding()]
param([string]$NodeExe = '')
$ErrorActionPreference = 'Stop'
if (-not $NodeExe) { $NodeExe = (Get-Command node.exe -ErrorAction Stop).Source }
$helper = Join-Path $PSScriptRoot '..\installer\runtime\stop-installed.ps1'
$root = Join-Path ([IO.Path]::GetTempPath()) ('pw-stop-test-' + [guid]::NewGuid().ToString('N'))
$script:passed = 0
$script:dummy = $null

function Assert-StopTest {
    param([bool]$Condition, [string]$Name)
    if (-not $Condition) { throw "FAILED: $Name" }
    $script:passed++
    Write-Host "PASS $Name"
}
function Get-FreePort {
    $listener = New-Object Net.Sockets.TcpListener([Net.IPAddress]::Loopback, 0)
    $listener.Start()
    try { return ([Net.IPEndPoint]$listener.LocalEndpoint).Port } finally { $listener.Stop() }
}
function Wait-TestHttp {
    param([int]$Port)
    for ($i = 0; $i -lt 40; $i++) {
        try { $null = Invoke-WebRequest -Uri "http://127.0.0.1:$Port/" -UseBasicParsing -TimeoutSec 1; return } catch { Start-Sleep -Milliseconds 200 }
    }
    throw "Fixture HTTP endpoint did not start on port $Port."
}
function Invoke-StopHelper {
    $output = & "$env:WINDIR\System32\WindowsPowerShell\v1.0\powershell.exe" -NoLogo -NoProfile -ExecutionPolicy Bypass -File $helper -InstallRoot $root 2>&1
    $exitCode = $LASTEXITCODE
    Write-Host ($output -join [Environment]::NewLine)
    return $exitCode
}
function Start-DummyNode {
    param([string]$Mode, [int]$Port)
    $process = Start-Process -FilePath $NodeExe -ArgumentList @(('"{0}"' -f $serverJs), $Mode, [string]$Port) -WindowStyle Hidden -PassThru
    $script:dummy = $process
    Wait-TestHttp $Port
    return $process
}

try {
    New-Item -ItemType Directory -Path (Join-Path $root 'logs'), (Join-Path $root 'data\run') -Force | Out-Null
    $backendPort = Get-FreePort
    $frontendPort = Get-FreePort
    $serverJs = Join-Path $root 'fixture-server.js'
    $js = @'
const http = require('http');
const mode = process.argv[2];
const port = Number(process.argv[3]);
http.createServer((req, res) => {
  if (mode === 'product') {
    res.writeHead(200, { 'Content-Type': 'text/html; charset=utf-8' });
    res.end('<div id="app"></div><script type="module" src="/assets/index-test.js"></script>');
  } else {
    res.writeHead(200, { 'Content-Type': 'text/plain' });
    res.end('unrelated service');
  }
}).listen(port, '127.0.0.1');
setInterval(() => {}, 1000);
'@
    [IO.File]::WriteAllText($serverJs, $js, (New-Object Text.UTF8Encoding($false)))
    [IO.File]::WriteAllText((Join-Path $root '.env'), "SERVER_PORT=$backendPort`nFRONTEND_PORT=$frontendPort`n", (New-Object Text.UTF8Encoding($false)))

    $dummy = Start-DummyNode 'product' $frontendPort
    $code = Invoke-StopHelper
    Assert-StopTest ($code -eq 0) 'helper exits 0 after stopping the verified product frontend listener'
    Assert-StopTest (-not (Get-Process -Id $dummy.Id -ErrorAction SilentlyContinue)) 'verified product listener is actually terminated even without a PID file'
    $log = Get-Content -LiteralPath (Join-Path $root 'logs\pre-upgrade-stop.log') -Raw -Encoding UTF8
    Assert-StopTest ($log -match 'verified frontend listener' -and $log -match 'upgrade can proceed safely') 'stop log records ownership evidence and completed stop'

    $unrelated = Start-DummyNode 'unrelated' $frontendPort
    $code = Invoke-StopHelper
    Assert-StopTest ($code -eq 0 -and (Get-Process -Id $unrelated.Id -ErrorAction SilentlyContinue)) 'unrelated service on the configured port is never killed'
    Stop-Process -Id $unrelated.Id -Force
    $script:dummy = $null

    $code = Invoke-StopHelper
    Assert-StopTest ($code -eq 0) 'helper is a successful no-op when no product service is running'
    Write-Host "Runtime stop tests passed: $script:passed"
} finally {
    if ($script:dummy -and (Get-Process -Id $script:dummy.Id -ErrorAction SilentlyContinue)) { Stop-Process -Id $script:dummy.Id -Force -ErrorAction SilentlyContinue }
    if (Test-Path -LiteralPath $root) {
        $resolved = [IO.Path]::GetFullPath($root)
        if ($resolved.StartsWith([IO.Path]::GetFullPath([IO.Path]::GetTempPath()), [StringComparison]::OrdinalIgnoreCase)) { Remove-Item -LiteralPath $resolved -Recurse -Force -ErrorAction SilentlyContinue }
    }
}
