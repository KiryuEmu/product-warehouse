# Product Warehouse - start local infrastructure (PostgreSQL 16 + Redis 7).
# Usage:
#   powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\start-infra.ps1
# The script is ASCII-only so it runs on Windows PowerShell 5.1 without BOM issues.
$ErrorActionPreference = 'Continue'
$projectDir = Split-Path -Parent $PSScriptRoot

function Update-SessionPath {
    $machinePath = [Environment]::GetEnvironmentVariable('Path', 'Machine')
    $userPath = [Environment]::GetEnvironmentVariable('Path', 'User')
    $env:Path = "$machinePath;$userPath"
}
Update-SessionPath

if (-not (Get-Command docker -ErrorAction SilentlyContinue)) {
    Write-Host 'ERROR: docker CLI was not found on PATH.' -ForegroundColor Red
    exit 1
}

function Test-DockerReady {
    $null = & docker info --format '{{.ServerVersion}}' 2>$null
    return ($LASTEXITCODE -eq 0)
}

if (-not (Test-DockerReady)) {
    # On this Windows host Docker runs inside the UbuntuDev WSL distro. WSL may stop an idle
    # distro, so hold it open with a hidden "sleep infinity" session when that distro exists.
    $wsl = Get-Command wsl.exe -ErrorAction SilentlyContinue
    if ($wsl) {
        $distros = (& wsl.exe -l -q 2>$null | Out-String)
        if ($distros -match 'UbuntuDev') {
            $probe = (& wsl.exe -d UbuntuDev -u root -- bash -c "pgrep -f '^sleep infinity$' >/dev/null && echo KEEPALIVE_UP || echo KEEPALIVE_DOWN" 2>$null | Out-String)
            if ($probe -notmatch 'KEEPALIVE_UP') {
                Write-Host '[infra] Starting WSL (UbuntuDev) keep-alive session...'
                Start-Process -FilePath 'wsl.exe' -ArgumentList '-d', 'UbuntuDev', '-u', 'root', '--', 'sleep', 'infinity' -WindowStyle Hidden | Out-Null
                Start-Sleep -Seconds 2
            }
        }
    }

    Write-Host '[infra] Waiting for the Docker daemon...'
    $deadline = (Get-Date).AddSeconds(90)
    while ((Get-Date) -lt $deadline) {
        if (Test-DockerReady) { break }
        Start-Sleep -Seconds 2
    }
    if (-not (Test-DockerReady)) {
        Write-Host 'ERROR: Docker daemon did not become ready within 90 seconds.' -ForegroundColor Red
        Write-Host 'Start Docker Desktop, or run: wsl -d UbuntuDev -u root -- systemctl restart docker'
        exit 1
    }
}

$envFile = Join-Path $projectDir '.env'
$envExample = Join-Path $projectDir '.env.example'
if (-not (Test-Path -LiteralPath $envFile) -and (Test-Path -LiteralPath $envExample)) {
    Copy-Item -LiteralPath $envExample -Destination $envFile
    Write-Host '[infra] Created .env from .env.example (development defaults).'
}

Push-Location $projectDir
try {
    & docker compose up -d --wait postgres redis
    $rc = $LASTEXITCODE
    & docker compose ps
} finally {
    Pop-Location
}

if ($rc -ne 0) {
    Write-Host 'ERROR: docker compose up failed.' -ForegroundColor Red
    exit $rc
}

Write-Host ''
Write-Host 'PostgreSQL: 127.0.0.1:15432  db=management_system  user=pw_admin  (password in .env)'
Write-Host 'Redis:      127.0.0.1:16379  (password in .env)'
Write-Host 'Next:       .\scripts\dev-backend.ps1   and   .\scripts\dev-frontend.ps1'
exit 0
