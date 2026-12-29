# Product Warehouse - run the Spring Boot backend on the host (port 8080).
# Usage:
#   powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\dev-backend.ps1
#   powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\dev-backend.ps1 -SkipInfra
[CmdletBinding()]
param([switch]$SkipInfra)

$ErrorActionPreference = 'Stop'
$projectDir = Split-Path -Parent $PSScriptRoot

function Update-SessionPath {
    $machinePath = [Environment]::GetEnvironmentVariable('Path', 'Machine')
    $userPath = [Environment]::GetEnvironmentVariable('Path', 'User')
    $env:Path = "$machinePath;$userPath"
}
Update-SessionPath

if (-not $SkipInfra) {
    & (Join-Path $PSScriptRoot 'start-infra.ps1')
    if (-not $?) { exit 1 }
}

$envFile = Join-Path $projectDir '.env'
$envExample = Join-Path $projectDir '.env.example'
if (-not (Test-Path -LiteralPath $envFile) -and (Test-Path -LiteralPath $envExample)) {
    Copy-Item -LiteralPath $envExample -Destination $envFile
}
if (Test-Path -LiteralPath $envFile) {
    foreach ($raw in Get-Content -LiteralPath $envFile -Encoding UTF8) {
        $line = $raw.Trim()
        if (-not $line -or $line.StartsWith('#')) { continue }
        $idx = $line.IndexOf('=')
        if ($idx -lt 1) { continue }
        $name = $line.Substring(0, $idx).Trim()
        $value = $line.Substring($idx + 1)
        Set-Item -Path ("Env:" + $name) -Value $value
    }
}

$mvnCmd = Get-Command mvn.cmd -ErrorAction SilentlyContinue
if (-not $mvnCmd) {
    $bundled = 'D:\dev-tools\apache-maven-3.9.16\bin\mvn.cmd'
    if (Test-Path -LiteralPath $bundled) {
        $mvnCmd = Get-Item -LiteralPath $bundled
    }
}
if (-not $mvnCmd) {
    Write-Host 'ERROR: Maven not found. Install Maven 3.9+ or add its bin directory to PATH.' -ForegroundColor Red
    exit 1
}
if (-not (Get-Command java -ErrorAction SilentlyContinue)) {
    Write-Host 'ERROR: Java 21 not found. Install JDK 21 and add its bin directory to PATH.' -ForegroundColor Red
    exit 1
}

Push-Location (Join-Path $projectDir 'backend')
try {
    Write-Host '[backend] mvn spring-boot:run  (Ctrl+C to stop)'
    & $mvnCmd.Source 'spring-boot:run'
    $rc = $LASTEXITCODE
} finally {
    Pop-Location
}
exit $rc
