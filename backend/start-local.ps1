[CmdletBinding()]
param([switch]$SkipBuild, [switch]$WithPush)

$ErrorActionPreference = 'Stop'
$backend = $PSScriptRoot
$envPath = Join-Path $backend '.env'
if (-not (Test-Path -LiteralPath $envPath)) {
    $random = [byte[]]::new(32)
    [System.Security.Cryptography.RandomNumberGenerator]::Fill($random)
    $password = [Convert]::ToHexString($random)
    Set-Content -LiteralPath $envPath -Value "LOUARAYA_DB_PASSWORD=$password" -Encoding ascii
}
$passwordLine = Get-Content -LiteralPath $envPath | Where-Object { $_ -like 'LOUARAYA_DB_PASSWORD=*' } | Select-Object -First 1
if ($passwordLine -notmatch '^LOUARAYA_DB_PASSWORD=([A-Za-z0-9_-]{16,})$') {
    throw 'Define LOUARAYA_DB_PASSWORD en backend/.env con al menos 16 letras, números, guiones o guiones bajos.'
}
$env:LOUARAYA_DB_PASSWORD = $Matches[1]
if (-not $env:LOUARAYA_DEMO_PASSWORD) { $env:LOUARAYA_DEMO_PASSWORD = 'LouDemo2026!' }
$env:LOUARAYA_BIND = '127.0.0.1'

$identityPort = if ($env:LOUARAYA_IDENTITY_PORT) { [int]$env:LOUARAYA_IDENTITY_PORT } else { 8081 }
$tallerPort = if ($env:LOUARAYA_TALLER_PORT) { [int]$env:LOUARAYA_TALLER_PORT } else { 8082 }
$feriasPort = if ($env:LOUARAYA_FERIAS_PORT) { [int]$env:LOUARAYA_FERIAS_PORT } else { 8083 }
$pronosticoPort = if ($env:LOUARAYA_PRONOSTICO_PORT) { [int]$env:LOUARAYA_PRONOSTICO_PORT } else { 8084 }
$discoveryPort = if ($env:LOUARAYA_EUREKA_PORT) { [int]$env:LOUARAYA_EUREKA_PORT } else { 8761 }
$gatewayPort = if ($env:LOUARAYA_GATEWAY_PORT) { [int]$env:LOUARAYA_GATEWAY_PORT } else { 8080 }
$services = [ordered]@{
    discovery = $discoveryPort
    identity = $identityPort
    ferias = $feriasPort
    pronostico = $pronosticoPort
    taller = $tallerPort
    gateway = $gatewayPort
}
$ports = @($services.Values)
if (@($ports | Sort-Object -Unique).Count -ne $ports.Count) { throw 'Usa puertos distintos para los servicios, Eureka y el Gateway.' }
foreach ($port in $ports) {
    if (Get-NetTCPConnection -LocalPort $port -State Listen -ErrorAction SilentlyContinue) {
        throw "El puerto $port ya está ocupado. Configura otro o detén la instancia anterior."
    }
}
$env:LOUARAYA_EUREKA_URL = "http://127.0.0.1:$discoveryPort/eureka/"
$env:LOUARAYA_EUREKA_USE_IP = 'false'
$env:LOUARAYA_GATEWAY_BIND = '127.0.0.1'

function Assert-NativeSuccess([string]$task) {
    if ($LASTEXITCODE -ne 0) { throw "$task falló (código $LASTEXITCODE)." }
}

$composeArgs = @('compose', '--project-directory', $backend)
if ($WithPush) {
    $composeArgs += @('--profile', 'push')
    $env:LOUARAYA_PUSH_ORIGIN = 'http://10.0.2.2:8090'
    $env:LOUARAYA_PUSH_TRANSPORT = 'http://127.0.0.1:8090'
}
docker @composeArgs up -d --wait
Assert-NativeSuccess 'Inicio de los contenedores locales'

$java = (Get-Command java -ErrorAction Stop).Source
if (-not $SkipBuild) {
    Push-Location $backend
    try {
        if (-not $env:MAVEN_OPTS) {
            $env:MAVEN_OPTS = '-Xmx256m -XX:MaxMetaspaceSize=160m -XX:ActiveProcessorCount=2'
        }
        & .\mvnw.cmd -B -ntp -DskipTests package
        Assert-NativeSuccess 'Compilación de Spring Boot'
    } finally {
        Pop-Location
    }
}

function Start-ServiceJar([string]$module, [int]$port) {
    $jar = Join-Path $backend "$module/target/$module-1.0.0.jar"
    if (-not (Test-Path -LiteralPath $jar)) { throw "Falta compilar $module." }
    if (Get-NetTCPConnection -LocalPort $port -State Listen -ErrorAction SilentlyContinue) {
        throw "El puerto $port ya está ocupado. Configura otro para $module o detén la instancia anterior."
    }
    $javaArgs = '-Xms24m -Xmx256m -XX:MaxMetaspaceSize=160m -XX:ActiveProcessorCount=2 -jar "' + $jar + '"'
    Start-Process -FilePath $java -ArgumentList $javaArgs -WorkingDirectory $backend -WindowStyle Hidden -PassThru `
        -RedirectStandardOutput (Join-Path $backend "$module.out.log") `
        -RedirectStandardError (Join-Path $backend "$module.err.log")
}

function Wait-Healthy([string]$url, [Diagnostics.Process]$process) {
    $deadline = [DateTime]::UtcNow.AddSeconds(90)
    while (-not $process.HasExited -and [DateTime]::UtcNow -lt $deadline) {
        try {
            if ((Invoke-RestMethod $url -TimeoutSec 3).status -eq 'UP') { return }
        } catch {
        }
        Start-Sleep -Milliseconds 500
    }
    throw "El servicio en $url no respondió. Revisa los archivos *.out.log y *.err.log."
}

$started = [ordered]@{}
try {
    $started.discovery = Start-ServiceJar 'discovery' $discoveryPort
    Wait-Healthy "http://127.0.0.1:$discoveryPort/actuator/health" $started.discovery
    foreach ($name in $services.Keys | Where-Object { $_ -ne 'discovery' }) {
        $started[$name] = Start-ServiceJar $name $services[$name]
    }
    foreach ($name in $services.Keys | Where-Object { $_ -ne 'discovery' }) {
        Wait-Healthy "http://127.0.0.1:$($services[$name])/actuator/health" $started[$name]
    }
    foreach ($route in @('identity', 'taller')) {
        Wait-Healthy "http://127.0.0.1:$gatewayPort/$route/actuator/health" $started.gateway
    }
} catch {
    $started.Values | Where-Object { -not $_.HasExited } | Stop-Process
    throw
}

Write-Output "Eureka: http://127.0.0.1:$discoveryPort/"
Write-Output "API Gateway: http://127.0.0.1:$gatewayPort/"
Write-Output "Procesos Java: $($started.Values.Id -join ', '). Los registros están en backend/*.log."
