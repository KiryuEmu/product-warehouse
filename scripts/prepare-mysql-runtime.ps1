#requires -Version 5.1
<#
Prepare the official MySQL 8.4 LTS Windows runtime for the installer.

The archive is downloaded only when missing, checked against the published MD5,
extracted without executing anything, then trimmed to the files the private
loopback server actually uses. The result is cached locally and is not committed.
#>
param(
    [string]$Destination = (Join-Path (Split-Path -Parent $PSScriptRoot) '.cache\mysql-8.4.11-trim'),
    [string]$ArchivePath = (Join-Path $env:LOCALAPPDATA 'ProductWarehouseBuilder\mysql-8.4.11-winx64.zip'),
    [string]$Url = 'https://cdn.mysql.com/Downloads/MySQL-8.4/mysql-8.4.11-winx64.zip',
    [switch]$Force
)
$ErrorActionPreference = 'Stop'
$ProgressPreference = 'SilentlyContinue'
$version = '8.4.11'
$expectedMd5 = '2e833921898a9a030ea6bfe81bd811bc'
$dest = [IO.Path]::GetFullPath($Destination)
$archive = [IO.Path]::GetFullPath($ArchivePath)
$marker = Join-Path $dest '.product-warehouse-mysql-runtime'
if (-not $Force -and (Test-Path -LiteralPath $marker -PathType Leaf)) {
    $prepared = (Get-Content -LiteralPath $marker -ErrorAction SilentlyContinue | Select-Object -First 1)
    if ($prepared -eq $version -and (Test-Path -LiteralPath (Join-Path $dest 'bin\mysqld.exe') -PathType Leaf)) {
        Write-Host "MySQL $version runtime already prepared: $dest"
        exit 0
    }
}
if (-not (Test-Path -LiteralPath $archive -PathType Leaf)) {
    $archiveDirectory = Split-Path -Parent $archive
    if (-not (Test-Path -LiteralPath $archiveDirectory)) { New-Item -ItemType Directory -Path $archiveDirectory -Force | Out-Null }
    Write-Host "Downloading official MySQL $version ZIP..."
    try { [Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12 } catch { }
    $partial = "$archive.download"
    Invoke-WebRequest -Uri $Url -OutFile $partial -UseBasicParsing -TimeoutSec 600
    Move-Item -LiteralPath $partial -Destination $archive -Force
}
$hash = (Get-FileHash -LiteralPath $archive -Algorithm MD5).Hash.ToLowerInvariant()
if ($hash -ne $expectedMd5) { throw "MySQL archive MD5 mismatch: expected $expectedMd5, got $hash. Nothing was extracted." }
Write-Host "Verified MySQL $version archive MD5: $hash"

$extractRoot = Join-Path ([IO.Path]::GetTempPath()) ('pw-mysql-runtime-' + [Guid]::NewGuid().ToString('N'))
try {
    New-Item -ItemType Directory -Path $extractRoot -Force | Out-Null
    Write-Host 'Extracting official archive to a temporary directory...'
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    [IO.Compression.ZipFile]::ExtractToDirectory($archive, $extractRoot)
    $source = Join-Path $extractRoot "mysql-$version-winx64"
    if (-not (Test-Path -LiteralPath (Join-Path $source 'bin\mysqld.exe') -PathType Leaf)) { throw 'The official archive layout is unexpected.' }
    if (Test-Path -LiteralPath $dest) {
        $resolved = [IO.Path]::GetFullPath($dest)
        if ($resolved -eq [IO.Path]::GetPathRoot($resolved) -or $resolved.Length -lt 8) { throw 'Refusing to replace an unsafe destination.' }
        Remove-Item -LiteralPath $resolved -Recurse -Force
    }
    foreach ($dir in @($dest, (Join-Path $dest 'bin'), (Join-Path $dest 'lib\plugin'), (Join-Path $dest 'share\english'), (Join-Path $dest 'share\charsets'))) {
        New-Item -ItemType Directory -Path $dir -Force | Out-Null
    }
    # Server/client binaries and only the DLL/plugin/charset data they need.
    foreach ($name in @('mysql.exe', 'mysqladmin.exe', 'mysqld.exe', 'mysqldump.exe', 'libcrypto-3-x64.dll', 'libssl-3-x64.dll', 'libprotobuf.dll', 'libprotobuf-lite.dll', 'abseil_dll.dll', 'jemalloc.dll')) {
        Copy-Item -LiteralPath (Join-Path $source "bin\$name") -Destination (Join-Path $dest "bin\$name")
    }
    foreach ($name in @('component_keyring_file.dll', 'component_log_filter_dragnet.dll', 'component_log_sink_json.dll', 'component_validate_password.dll')) {
        Copy-Item -LiteralPath (Join-Path $source "lib\plugin\$name") -Destination (Join-Path $dest "lib\plugin\$name")
    }
    Copy-Item -Path (Join-Path $source 'share\charsets\*') -Destination (Join-Path $dest 'share\charsets') -Recurse -Force
    Copy-Item -LiteralPath (Join-Path $source 'share\english\errmsg.sys') -Destination (Join-Path $dest 'share\english\errmsg.sys')
    Copy-Item -LiteralPath (Join-Path $source 'LICENSE') -Destination (Join-Path $dest 'LICENSE')
    Copy-Item -LiteralPath (Join-Path $source 'README') -Destination (Join-Path $dest 'README')
    [IO.File]::WriteAllText($marker, "$version`n", (New-Object Text.UTF8Encoding($false)))
    $files = @(Get-ChildItem -LiteralPath $dest -Recurse -File)
    $bytes = ($files | Measure-Object Length -Sum).Sum
    Write-Host ("Prepared trimmed MySQL {0}: {1} files, {2:N1} MiB: {3}" -f $version, $files.Count, ($bytes / 1MB), $dest)
} finally {
    if (Test-Path -LiteralPath $extractRoot) { Remove-Item -LiteralPath $extractRoot -Recurse -Force -ErrorAction SilentlyContinue }
}
