#requires -Version 5.1
<#
.SYNOPSIS
  Builds and tests the migration tool, then publishes the runnable jar under dist\.

.PARAMETER Maven
  Path to mvn.cmd. Defaults to mvn.cmd on PATH.

.PARAMETER Offline
  Resolve dependencies from the local Maven repository only (useful on the offline installation host).

.PARAMETER SkipTests
  Build without running the JUnit tests.
#>
[CmdletBinding()]
param(
    [string]$Maven = 'mvn.cmd',
    [switch]$Offline,
    [switch]$SkipTests
)

$ErrorActionPreference = 'Stop'

if (-not $env:JAVA_HOME -and (Test-Path -LiteralPath 'E:\JDK\Java 21\bin\java.exe')) {
    $env:JAVA_HOME = 'E:\JDK\Java 21'
}
if (-not $env:JAVA_HOME) {
    Write-Error 'JAVA_HOME is not set. Point it at a JDK 21 installation.'
    exit 2
}

# The target machines can be memory constrained; keep the forked Maven JVM small unless the caller chose otherwise.
if (-not $env:MAVEN_OPTS) {
    $env:MAVEN_OPTS = '-Xmx192m -XX:MaxMetaspaceSize=144m -XX:ReservedCodeCacheSize=32m -XX:CompressedClassSpaceSize=32m -XX:+UseSerialGC'
}

$mvnArgs = @('-B')
if ($Offline) { $mvnArgs += '-o' }
if (-not $Offline) { $mvnArgs += 'clean' }
$mvnArgs += 'package'
if ($SkipTests) { $mvnArgs += '-DskipTests' }

Push-Location $PSScriptRoot
try {
    # maven-clean-plugin is not part of every offline repository; remove the build directory directly instead.
    if ($Offline -and (Test-Path -LiteralPath (Join-Path $PSScriptRoot 'target'))) {
        Remove-Item -LiteralPath (Join-Path $PSScriptRoot 'target') -Recurse -Force
    }
    & $Maven @mvnArgs
    $code = $LASTEXITCODE
    if ($code -ne 0) {
        Write-Error "Maven build failed with exit code $code"
        exit $code
    }

    $built = Join-Path $PSScriptRoot 'target\product-warehouse-migration-tool.jar'
    if (-not (Test-Path -LiteralPath $built)) {
        Write-Error "Expected jar not found: $built"
        exit 2
    }
    $dist = Join-Path $PSScriptRoot 'dist'
    New-Item -ItemType Directory -Force -Path $dist | Out-Null
    $published = Join-Path $dist 'product-warehouse-migration.jar'
    Copy-Item -LiteralPath $built -Destination $published -Force
    $hash = (Get-FileHash -LiteralPath $published -Algorithm SHA256).Hash.ToLowerInvariant()
    Set-Content -LiteralPath ($published + '.sha256') -Value ("{0}  product-warehouse-migration.jar" -f $hash) -Encoding ASCII
    Write-Host "Published $published"
    Write-Host "SHA256 $hash"
} finally {
    Pop-Location
}
