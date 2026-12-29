#requires -Version 5.1
<#
重新编译项目根目录的一键启动器。
用法（在项目根目录）：powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\build-launcher.ps1

只需要 Windows 自带的 .NET Framework C# 编译器（csc.exe），无需 Visual Studio 或 .NET SDK。
#>
[CmdletBinding()]
param()

Set-StrictMode -Version 2.0
$ErrorActionPreference = 'Stop'
$projectDir = Split-Path -Parent $PSScriptRoot
$source = Join-Path (Join-Path $projectDir 'launcher') 'OneClickLauncher.cs'
$output = Join-Path $projectDir '一键启动.exe'

$cscCandidates = @(
    'C:\Windows\Microsoft.NET\Framework64\v4.0.30319\csc.exe',
    'C:\Windows\Microsoft.NET\Framework\v4.0.30319\csc.exe'
)
$csc = $null
foreach ($candidate in $cscCandidates) {
    if (Test-Path -LiteralPath $candidate) { $csc = $candidate; break }
}
if (-not $csc) {
    Write-Host 'ERROR: 未找到 .NET Framework csc.exe，无法编译启动器。' -ForegroundColor Red
    exit 1
}
if (-not (Test-Path -LiteralPath $source)) {
    Write-Host ('ERROR: 找不到启动器源码：' + $source) -ForegroundColor Red
    exit 1
}

Write-Host ('[launcher] 正在编译 ' + $output) -ForegroundColor Cyan
& $csc '/nologo' '/target:exe' '/optimize+' '/platform:anycpu' '/codepage:65001' ('/out:' + $output) $source
if ($LASTEXITCODE -ne 0 -or -not (Test-Path -LiteralPath $output)) {
    Write-Host ('[launcher] 编译失败，退出码 ' + $LASTEXITCODE) -ForegroundColor Red
    exit 1
}
$info = Get-Item -LiteralPath $output
Write-Host ('[launcher] 编译成功：' + $info.FullName + '（' + $info.Length + ' 字节）') -ForegroundColor Green
exit 0
