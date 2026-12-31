#requires -Version 5.1
$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'runtime-config.ps1')

$script:passed = 0
function Assert-True {
    param([bool]$Condition, [string]$Message)
    if (-not $Condition) { throw "ASSERT: $Message" }
    $script:passed++
}
function Assert-Equal {
    param($Actual, $Expected, [string]$Message)
    if ([string]$Actual -ne [string]$Expected) { throw "ASSERT: $Message (expected '$Expected', actual '$Actual')" }
    $script:passed++
}
function Get-FreeTestPort {
    param([int]$Start = 47000, [int[]]$Exclude = @())
    for ($port = $Start; $port -lt 60000; $port++) {
        if ($Exclude -contains $port) { continue }
        if (Test-RuntimePortAvailable -Port $port) { return $port }
    }
    throw 'No free test port was found.'
}

$root = Join-Path ([IO.Path]::GetTempPath()) ('pw-runtime-config-test-' + [guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $root -Force | Out-Null
$listeners = New-Object 'System.Collections.Generic.List[System.Net.Sockets.TcpListener]'
function Open-HoldPort {
    param([int]$Port)
    $listener = New-Object System.Net.Sockets.TcpListener([Net.IPAddress]::Loopback, $Port)
    $listener.Start()
    $listeners.Add($listener)
    return $listener
}
try {
    # Port parsing and socket availability.
    Assert-Equal (ConvertTo-RuntimePortValue -Value ' 54321 ' -Default 1) 54321 'Trimmed valid port'
    Assert-Equal (ConvertTo-RuntimePortValue -Value 'not-a-port' -Default 8080) 8080 'Invalid port falls back'
    Assert-Equal (ConvertTo-RuntimePortValue -Value '70000' -Default 8080) 8080 'Out-of-range port falls back'
    Assert-True (-not (Test-RuntimePortAvailable -Port 0)) 'Port zero is not assignable'
    $busyPort = Get-FreeTestPort -Start 48000
    $hold = Open-HoldPort -Port $busyPort
    Assert-True (-not (Test-RuntimePortAvailable -Port $busyPort)) 'A live listener is occupied'
    $freeA = Get-FreeTestPort -Start 49000 -Exclude @($busyPort)
    $freeB = Get-FreeTestPort -Start ($freeA + 1) -Exclude @($busyPort, $freeA)
    $chosen = Select-RuntimeAvailablePort -Preferred $busyPort -Reserved @($freeA)
    Assert-True ($chosen -ne $busyPort -and $chosen -ne $freeA) 'Selection skips occupied and reserved ports'
    Assert-True (Test-RuntimePortAvailable -Port $chosen) 'Selected port is available'

    # Planning: keep free ports, move busy ports, avoid later preferred ports,
    # and keep a port already published by this project's own container.
    $plan = Resolve-RuntimePortPlan -Preferred @{ postgres = $freeA; redis = $freeB; backend = $busyPort; frontend = $freeA } -Defaults @{ postgres = 1; redis = 2; backend = 3; frontend = 4 }
    Assert-Equal $plan.postgres $freeA 'Free preferred PostgreSQL port retained'
    Assert-Equal $plan.redis $freeB 'Free preferred Redis port retained'
    Assert-True ($plan.backend -ne $busyPort -and $plan.frontend -ne $freeA) ("Busy and duplicate ports replaced: backend=$($plan.backend) busy=$busyPort frontend=$($plan.frontend) freeA=$freeA")
    Assert-True (@($plan.Values | Sort-Object -Unique).Count -eq 4) 'All planned ports are unique'
    $ownedPlan = Resolve-RuntimePortPlan -Preferred @{ postgres = $freeA; redis = $freeB; backend = $busyPort; frontend = $chosen } -Defaults @{ postgres = 1; redis = 2; backend = 3; frontend = 4 } -Owned @($busyPort)
    Assert-Equal $ownedPlan.backend $busyPort 'Owned Docker backend port is reusable'
    Assert-Equal $ownedPlan.frontend $chosen 'Other free preferred port retained alongside owned port'

    # JDBC rewriting is local-only and keeps database paths/query strings.
    Assert-Equal (Update-RuntimeLoopbackJdbcPort -Url 'jdbc:postgresql://127.0.0.1:25432/product_warehouse?currentSchema=public' -Port 27432) 'jdbc:postgresql://127.0.0.1:27432/product_warehouse?currentSchema=public' 'Loopback JDBC port rewritten'
    Assert-Equal (Update-RuntimeLoopbackJdbcPort -Url 'jdbc:postgresql://localhost/product_warehouse' -Port 27432) 'jdbc:postgresql://localhost:27432/product_warehouse' 'Missing local JDBC port added'
    Assert-Equal (Update-RuntimeLoopbackJdbcPort -Url 'jdbc:postgresql://db.internal:5432/prod' -Port 27432) 'jdbc:postgresql://db.internal:5432/prod' 'External JDBC URL untouched'
    Assert-Equal (Update-RuntimeCorsOrigins -Current 'http://127.0.0.1:5173/,http://localhost:5173,https://console.example.com' -FrontendPort 5273) 'http://127.0.0.1:5273,http://localhost:5273,https://console.example.com' 'Loopback CORS origins rewritten, external retained'

    # End-to-end .env update: occupied backend moves, JDBC and proxy follow it,
    # while unrelated secrets/comments/external config stay byte-for-byte intact.
    $envFile = Join-Path $root '.env'
    $pgPort = Get-FreeTestPort -Start ($chosen + 1) -Exclude @($busyPort, $freeA, $freeB, $chosen)
    $redisPort = Get-FreeTestPort -Start ($pgPort + 1) -Exclude @($busyPort, $freeA, $freeB, $chosen, $pgPort)
    $frontendPort = Get-FreeTestPort -Start ($redisPort + 1) -Exclude @($busyPort, $freeA, $freeB, $chosen, $pgPort, $redisPort)
    $seed = @(
        '# Keep this comment exactly.'
        'POSTGRES_PASSWORD=keep-pg-secret'
        "REDIS_PASSWORD='keep-redis-secret'"
        'APP_JWT_SECRET=keep-jwt-secret'
        'APP_WECHAT_CREDENTIAL_KEY=keep-wechat-secret'
        "POSTGRES_PORT=$pgPort"
        "REDIS_PORT=$redisPort"
        "SERVER_PORT=$busyPort"
        "DEV_FRONTEND_PORT=$frontendPort"
        'DB_URL=jdbc:postgresql://127.0.0.1:25432/product_warehouse'
        "APP_CORS_ALLOWED_ORIGINS=http://127.0.0.1:$frontendPort,http://localhost:$frontendPort,https://console.example.com"
        'VITE_PROXY_TARGET=http://127.0.0.1:8080'
        'UNRELATED=leave-me-alone'
    ) -join "`n"
    [IO.File]::WriteAllText($envFile, $seed + "`n", (New-Object Text.UTF8Encoding($true)))
    $keys = @{ postgres = 'POSTGRES_PORT'; redis = 'REDIS_PORT'; backend = 'SERVER_PORT'; frontend = 'DEV_FRONTEND_PORT' }
    $defaults = @{ postgres = 15432; redis = 16379; backend = 8080; frontend = 5173 }
    $result = Update-RuntimeEnvironment -Path $envFile -PortKeys $keys -Defaults $defaults -Owned @($pgPort, $redisPort) -SyncDatabaseUrl -SyncCors -SyncViteProxyTarget
    Assert-True $result.Changed 'Occupied backend changes environment'
    Assert-Equal $result.PreviousPorts.backend $busyPort 'Previous backend port reported'
    Assert-Equal $result.Ports.postgres $pgPort 'Owned PostgreSQL port retained'
    Assert-Equal $result.Ports.redis $redisPort 'Owned Redis port retained'
    Assert-Equal $result.Ports.frontend $frontendPort 'Free frontend port retained'
    Assert-True ($result.Ports.backend -ne $busyPort) 'Backend moved to a different port'
    Assert-True ($result.Ports.backend -ne $result.Ports.frontend) 'Backend and frontend remain distinct'
    $updated = Get-RuntimeEnvMap -Path $envFile
    Assert-Equal $updated.SERVER_PORT $result.Ports.backend 'New backend port persisted'
    Assert-Equal $updated.DB_URL ("jdbc:postgresql://127.0.0.1:" + $result.Ports.postgres + "/product_warehouse") 'JDBC URL follows selected PostgreSQL port'
    Assert-Equal $updated.VITE_PROXY_TARGET ("http://127.0.0.1:" + $result.Ports.backend) 'Vite proxy follows backend port'
    Assert-Equal $updated.POSTGRES_PASSWORD 'keep-pg-secret' 'PostgreSQL secret preserved'
    Assert-Equal $updated.REDIS_PASSWORD 'keep-redis-secret' 'Redis secret preserved'
    Assert-Equal $updated.APP_JWT_SECRET 'keep-jwt-secret' 'JWT secret preserved'
    Assert-Equal $updated.APP_WECHAT_CREDENTIAL_KEY 'keep-wechat-secret' 'WeChat key preserved'
    Assert-Equal $updated.UNRELATED 'leave-me-alone' 'Unrelated setting preserved'
    $raw = [IO.File]::ReadAllText($envFile, [Text.Encoding]::UTF8)
    Assert-True ($raw.StartsWith('# Keep this comment exactly.')) 'Leading comment preserved'
    Assert-True ($raw.Contains("REDIS_PASSWORD='keep-redis-secret'")) 'Quoted secret formatting preserved'
    $bytes = [IO.File]::ReadAllBytes($envFile)
    Assert-True (-not ($bytes.Length -ge 3 -and $bytes[0] -eq 0xEF -and $bytes[1] -eq 0xBB -and $bytes[2] -eq 0xBF)) 'Atomic env rewrite uses UTF-8 without BOM'

    # A second run is a no-op. Then an external process taking that selected
    # port must cause another move, with the dependent URL/proxy following.
    $again = Update-RuntimeEnvironment -Path $envFile -PortKeys $keys -Defaults $defaults -Owned @($pgPort, $redisPort, $result.Ports.backend) -SyncDatabaseUrl -SyncCors -SyncViteProxyTarget
    Assert-True (-not $again.Changed) 'Second reconciliation is idempotent'
    $holdNew = Open-HoldPort -Port ([int]$result.Ports.backend)
    $third = Update-RuntimeEnvironment -Path $envFile -PortKeys $keys -Defaults $defaults -Owned @($pgPort, $redisPort) -SyncDatabaseUrl -SyncCors -SyncViteProxyTarget
    Assert-True $third.Changed 'Newly occupied selected backend is replaced on next start'
    Assert-True ($third.Ports.backend -ne $result.Ports.backend -and $third.Ports.backend -ne $busyPort) 'Third plan chooses another free port'
    $latest = Get-RuntimeEnvMap -Path $envFile
    Assert-Equal $latest.DB_URL ("jdbc:postgresql://127.0.0.1:" + $third.Ports.postgres + "/product_warehouse") 'JDBC keeps current PostgreSQL port across second reconciliation'
    Assert-Equal $latest.APP_JWT_SECRET 'keep-jwt-secret' 'Secrets survive repeated reconciliation'

    # PostgreSQL/frontend conflicts move too; JDBC and loopback CORS must follow.
    $busyPg = Get-FreeTestPort -Start ($third.Ports.backend + 50) -Exclude @($busyPort, $third.Ports.backend)
    $busyFe = Get-FreeTestPort -Start ($busyPg + 1) -Exclude @($busyPort, $busyPg, $third.Ports.backend)
    $holdPg = Open-HoldPort -Port $busyPg
    $holdFe = Open-HoldPort -Port $busyFe
    $freeRedis = Get-FreeTestPort -Start ($busyFe + 1) -Exclude @($busyPort, $busyPg, $busyFe, $third.Ports.backend)
    $freeBackend = Get-FreeTestPort -Start ($freeRedis + 1) -Exclude @($busyPort, $busyPg, $busyFe, $third.Ports.backend, $freeRedis)
    $conflictEnv = Join-Path $root 'conflict.env'
    $conflictSeed = @(
        'APP_JWT_SECRET=still-secret'
        "POSTGRES_PORT=$busyPg"
        "REDIS_PORT=$freeRedis"
        "SERVER_PORT=$freeBackend"
        "DEV_FRONTEND_PORT=$busyFe"
        "DB_URL=jdbc:postgresql://127.0.0.1:$busyPg/product_warehouse"
        "APP_CORS_ALLOWED_ORIGINS=http://127.0.0.1:$busyFe/,http://localhost:$busyFe,https://console.example.com"
        'VITE_PROXY_TARGET=http://127.0.0.1:8080'
    ) -join "`n"
    [IO.File]::WriteAllText($conflictEnv, $conflictSeed + "`n", (New-Object Text.UTF8Encoding($false)))
    $conflicts = Update-RuntimeEnvironment -Path $conflictEnv -PortKeys $keys -Defaults $defaults -Owned @($freeRedis) -SyncDatabaseUrl -SyncCors -SyncViteProxyTarget
    Assert-True $conflicts.Changed 'Busy PostgreSQL and frontend ports trigger reconciliation'
    Assert-True ($conflicts.Ports.postgres -ne $busyPg) 'Busy PostgreSQL port is replaced'
    Assert-True ($conflicts.Ports.frontend -ne $busyFe) 'Busy frontend port is replaced'
    $conflictMap = Get-RuntimeEnvMap -Path $conflictEnv
    Assert-Equal $conflictMap.POSTGRES_PORT $conflicts.Ports.postgres 'New PostgreSQL port persisted'
    Assert-Equal $conflictMap.DB_URL ("jdbc:postgresql://127.0.0.1:" + $conflicts.Ports.postgres + "/product_warehouse") 'JDBC follows moved PostgreSQL port'
    Assert-Equal $conflictMap.APP_CORS_ALLOWED_ORIGINS ("http://127.0.0.1:" + $conflicts.Ports.frontend + ",http://localhost:" + $conflicts.Ports.frontend + ",https://console.example.com") 'Loopback CORS follows moved frontend port'
    Assert-Equal $conflictMap.VITE_PROXY_TARGET ("http://127.0.0.1:" + $conflicts.Ports.backend) 'Proxy target updated with selected backend port'
    Assert-Equal $conflictMap.APP_JWT_SECRET 'still-secret' 'Secret preserved during database/frontend move'

    # A brand-new development checkout gets random, consistent credentials;
    # running initialization again must never rotate an existing .env.
    $templatePath = Join-Path $root '.env.example'
    $templateSeed = @(
        '# first boot template'
        'POSTGRES_DB=management_system'
        'POSTGRES_USER=pw_admin'
        'POSTGRES_PASSWORD=pw_dev_password'
        'REDIS_PASSWORD=pw_dev_password'
        'DB_URL=jdbc:postgresql://127.0.0.1:15432/management_system'
        'DB_PASSWORD=pw_dev_password'
        'APP_JWT_SECRET=dev-only-placeholder'
        'APP_WECHAT_CREDENTIAL_KEY=dev-only-placeholder'
        'APP_SEED_DEMO=true'
    ) -join "`n"
    [IO.File]::WriteAllText($templatePath, $templateSeed + "`n", (New-Object Text.UTF8Encoding($false)))
    $freshEnv = Join-Path $root 'fresh.env'
    $created = Initialize-RuntimeEnvironmentFile -Path $freshEnv -TemplatePath $templatePath
    Assert-True $created 'First run creates a private development environment'
    $freshMap = Get-RuntimeEnvMap -Path $freshEnv
    Assert-True ($freshMap.POSTGRES_PASSWORD -match '^[0-9a-f]{48}$') 'PostgreSQL password is 192-bit random hex'
    Assert-True ($freshMap.REDIS_PASSWORD -match '^[0-9a-f]{48}$') 'Redis password is random hex'
    Assert-True ($freshMap.APP_JWT_SECRET -match '^[0-9a-f]{96}$') 'JWT secret is random hex'
    Assert-True ($freshMap.APP_WECHAT_CREDENTIAL_KEY -match '^[0-9a-f]{64}$') 'WeChat credential key is random hex'
    Assert-Equal $freshMap.DB_PASSWORD $freshMap.POSTGRES_PASSWORD 'JDBC password matches the generated PostgreSQL password'
    Assert-Equal $freshMap.DB_URL 'jdbc:postgresql://127.0.0.1:15432/management_system' 'Template database URL retained'
    Assert-Equal $freshMap.APP_SEED_DEMO 'true' 'Unrelated template setting retained'
    $freshRaw = [IO.File]::ReadAllText($freshEnv, [Text.Encoding]::UTF8)
    Assert-True ($freshRaw.StartsWith('# first boot template')) 'Template comments retained'
    $freshBytes = [IO.File]::ReadAllBytes($freshEnv)
    Assert-True (-not ($freshBytes.Length -ge 3 -and $freshBytes[0] -eq 0xEF -and $freshBytes[1] -eq 0xBB -and $freshBytes[2] -eq 0xBF)) 'Generated env uses UTF-8 without BOM'
    $freshHash = (Get-FileHash -LiteralPath $freshEnv -Algorithm SHA256).Hash
    Assert-True (-not (Initialize-RuntimeEnvironmentFile -Path $freshEnv -TemplatePath $templatePath)) 'Existing environment is not recreated'
    Assert-Equal (Get-FileHash -LiteralPath $freshEnv -Algorithm SHA256).Hash $freshHash 'Existing secrets are never rotated'
    $secondFreshEnv = Join-Path $root 'fresh-second.env'
    Assert-True (Initialize-RuntimeEnvironmentFile -Path $secondFreshEnv -TemplatePath $templatePath) 'Second fresh checkout creates its own environment'
    $secondFreshMap = Get-RuntimeEnvMap -Path $secondFreshEnv
    Assert-True ($secondFreshMap.POSTGRES_PASSWORD -ne $freshMap.POSTGRES_PASSWORD -and $secondFreshMap.REDIS_PASSWORD -ne $freshMap.REDIS_PASSWORD -and $secondFreshMap.APP_JWT_SECRET -ne $freshMap.APP_JWT_SECRET -and $secondFreshMap.APP_WECHAT_CREDENTIAL_KEY -ne $freshMap.APP_WECHAT_CREDENTIAL_KEY) 'Random credentials differ across fresh environments'

    # Resolve list of host ports only for the requested Compose project/services.
    $fake = Join-Path $root 'fake-docker.ps1'
    $fakeCode = @'
param([string]$Verb,[Parameter(ValueFromRemainingArguments=$true)]$Rest)
if ($Verb -eq 'ps') { 'cid-owned-pg'; 'cid-owned-redis'; 'cid-other'; exit 0 }
if ($Verb -eq 'inspect') {
  switch ($Rest[0]) {
    'cid-owned-pg' { '{"Config":{"Labels":{"com.docker.compose.project":"demo","com.docker.compose.service":"postgres"}},"NetworkSettings":{"Ports":{"5432/tcp":[{"HostPort":"15432"}]}}}'; exit 0 }
    'cid-owned-redis' { '{"Config":{"Labels":{"com.docker.compose.project":"demo","com.docker.compose.service":"redis"}},"NetworkSettings":{"Ports":{"6379/tcp":[{"HostPort":"16379"}]}}}'; exit 0 }
    default { '{"Config":{"Labels":{"com.docker.compose.project":"other","com.docker.compose.service":"postgres"}},"NetworkSettings":{"Ports":{"5432/tcp":[{"HostPort":"15432"}]}}}'; exit 0 }
  }
}
exit 1
'@
    [IO.File]::WriteAllText($fake, $fakeCode, (New-Object Text.UTF8Encoding($false)))
    $owned = @(Get-RuntimeOwnedPublishedPorts -DockerPath $fake -ProjectName 'demo' -Services @('postgres', 'redis'))
    Assert-Equal ($owned -join ',') '15432,16379' 'Only matching project/services ports returned'
    $pgOnly = @(Get-RuntimeOwnedPublishedPorts -DockerPath $fake -ProjectName 'demo' -Services @('postgres'))
    Assert-Equal ($pgOnly -join ',') '15432' 'Service filter applied'
    Assert-Equal (@(Get-RuntimeOwnedPublishedPorts -DockerPath (Join-Path $root 'missing.exe') -ProjectName 'demo').Count) 0 'Missing Docker CLI is safe'

    Write-Output ("PASS: {0} assertions" -f $script:passed)
    exit 0
} finally {
    foreach ($listener in $listeners) { try { $listener.Stop() } catch { } }
    Remove-Item -LiteralPath $root -Recurse -Force -ErrorAction SilentlyContinue
}
