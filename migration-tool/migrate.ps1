#requires -Version 5.1
<#
.SYNOPSIS
  Windows wrapper for the Product Warehouse PostgreSQL -> MySQL migration tool.

.DESCRIPTION
  All arguments are passed through unchanged to the Java CLI. Run `.\migrate.ps1 --help`
  for the full option list. Passwords should be supplied through --*-password-file or
  environment variables, never on the command line of a shared machine.

.EXAMPLE
  .\migrate.ps1 --source-env 'E:\ProductWarehouse\.env' --target-env 'E:\ProductWarehouse\.env.v025' `
      --target-db product_warehouse --backup-dir 'D:\backup\pw-migration-run1'
#>
[CmdletBinding()]
param(
    [Parameter(ValueFromRemainingArguments = $true)]
    [string[]]$ToolArgs
)

$ErrorActionPreference = 'Stop'

$candidates = @(
    (Join-Path $PSScriptRoot 'dist\product-warehouse-migration.jar'),
    (Join-Path $PSScriptRoot 'target\product-warehouse-migration-tool.jar')
)
$jar = $candidates | Where-Object { Test-Path -LiteralPath $_ } | Select-Object -First 1
if (-not $jar) {
    Write-Error "Migration jar not found. Run .\build.ps1 first, or restore migration-tool\dist\product-warehouse-migration.jar."
    exit 2
}

$java = $null
if ($env:JAVA_HOME) {
    $candidate = Join-Path $env:JAVA_HOME 'bin\java.exe'
    if (Test-Path -LiteralPath $candidate) { $java = $candidate }
}
if (-not $java) {
    $cmd = Get-Command java.exe -ErrorAction SilentlyContinue | Select-Object -First 1
    if ($cmd) { $java = $cmd.Source }
}
if (-not $java) {
    Write-Error 'Java 21 not found. Set JAVA_HOME to a JDK 21 installation.'
    exit 2
}

$jvm = @('-Duser.language=en', '-Duser.country=US', '-Dfile.encoding=UTF-8', '-jar', $jar)
& $java @jvm @ToolArgs
exit $LASTEXITCODE
