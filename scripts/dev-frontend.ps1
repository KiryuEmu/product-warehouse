# Product Warehouse - run the Vite dev server (http://localhost:5173) with /api proxy.
# Usage:
#   powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\dev-frontend.ps1
$ErrorActionPreference = 'Stop'
$projectDir = Split-Path -Parent $PSScriptRoot
$frontendDir = Join-Path $projectDir 'frontend'

function Update-SessionPath {
    $machinePath = [Environment]::GetEnvironmentVariable('Path', 'Machine')
    $userPath = [Environment]::GetEnvironmentVariable('Path', 'User')
    $env:Path = "$machinePath;$userPath"
}
Update-SessionPath

$pnpmCmd = Get-Command pnpm.cmd -ErrorAction SilentlyContinue
if (-not $pnpmCmd) { $pnpmCmd = Get-Command pnpm -ErrorAction SilentlyContinue }
if (-not $pnpmCmd) {
    Write-Host 'ERROR: pnpm not found. Install Node.js >= 20.19 and run: npm install -g pnpm@12.30.1' -ForegroundColor Red
    exit 1
}
if (-not (Get-Command node -ErrorAction SilentlyContinue)) {
    Write-Host 'ERROR: Node.js not found on PATH.' -ForegroundColor Red
    exit 1
}

Push-Location $frontendDir
try {
    if (-not (Test-Path -LiteralPath 'node_modules')) {
        Write-Host '[frontend] Installing dependencies (pnpm install --frozen-lockfile)...'
        & $pnpmCmd.Source 'install' '--frozen-lockfile'
        if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
    }
    Write-Host '[frontend] Starting Vite dev server at http://localhost:5173  (Ctrl+C to stop)'
    & $pnpmCmd.Source 'dev'
    $rc = $LASTEXITCODE
} finally {
    Pop-Location
}
exit $rc
