#requires -Version 5.1
# Product Warehouse v0.25.0 native runtime preflight.
# Replaces the former WSL 2 / Docker Desktop bootstrap. The installed edition
# now bundles everything it needs; no optional Windows feature, service,
# administrator prompt, download, Docker CLI or reboot is required.
[CmdletBinding()]
param(
    [switch]$EnsureReady,
    [switch]$AcceptDockerLicense,
    [switch]$Quiet,
    [string]$LogPath = '',
    [string]$InstallRoot = ''
)
$ErrorActionPreference = 'Stop'
$root = if ($InstallRoot) { [IO.Path]::GetFullPath($InstallRoot) } else { [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..')) }
if (-not $LogPath) { $LogPath = Join-Path $root 'logs\setup-runtime.log' }
$logDir = Split-Path -Parent $LogPath
if (-not (Test-Path -LiteralPath $logDir)) { New-Item -ItemType Directory -Path $logDir -Force | Out-Null }
function Write-SetupLog {
    param([string]$Message, [string]$Level = 'INFO')
    $line = '{0} [{1}] {2}' -f (Get-Date -Format 'yyyy-MM-dd HH:mm:ss'), $Level, $Message
    Add-Content -LiteralPath $LogPath -Value $line -Encoding UTF8
    if (-not $Quiet) { Write-Host $line }
}
try {
    $required = @(
        'runtime\mysql\bin\mysqld.exe',
        'runtime\mysql\bin\mysql.exe',
        'runtime\mysql\bin\mysqladmin.exe',
        'runtime\jre\bin\java.exe',
        'runtime\node\node.exe',
        'server\frontend-server.mjs'
    )
    foreach ($relative in $required) {
        $path = Join-Path $root $relative
        if (-not (Test-Path -LiteralPath $path -PathType Leaf)) { throw "Bundled runtime file is missing: $relative" }
    }
    $versionFile = Join-Path $root 'VERSION'
    $version = if (Test-Path -LiteralPath $versionFile) { (Get-Content -LiteralPath $versionFile | Select-Object -First 1).Trim() } else { 'unknown' }
    Write-SetupLog ("Native runtime files verified for v{0}: bundled JRE, Node.js and official portable MySQL 8.4 are present." -f $version)
    Write-SetupLog 'No Windows optional features, WSL 2, Docker Desktop, Docker CLI, Redis, administrator rights, downloads or reboot are required.'
    Write-SetupLog 'The first launch initializes the private MySQL data directory, creates random credentials and starts all services automatically.'
    exit 0
} catch {
    Write-SetupLog ('Native runtime verification failed: ' + $_.Exception.Message) 'ERROR'
    exit 1
}
