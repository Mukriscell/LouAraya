[CmdletBinding()]
param(
    [uri]$EurekaUrl = 'http://127.0.0.1:8761/',
    [uri]$GatewayUrl = 'http://127.0.0.1:8080/',
    [string]$DemoPassword = 'LouDemo2026!'
)

$ErrorActionPreference = 'Stop'
$registry = [uri]::new($EurekaUrl, 'eureka/apps')
$apps = (Invoke-RestMethod $registry -Headers @{ Accept = 'application/json' } -TimeoutSec 10).applications.application
foreach ($service in 'IDENTITY', 'TALLER', 'FERIAS', 'PRONOSTICO') {
    $registered = $apps | Where-Object name -eq "LOUARAYA-$service"
    if ('UP' -notin $registered.instance.status) {
        throw "Eureka no tiene una instancia UP de $service."
    }
    Write-Output "Eureka: $service UP"
}

$login = [uri]::new($GatewayUrl, 'identity/auth/login')
$snapshotUrl = [uri]::new($GatewayUrl, 'taller/snapshot')
$credentials = @{ alias = 'cliente.demo'; password = $DemoPassword } | ConvertTo-Json -Compress
$session = Invoke-RestMethod $login -Method Post -ContentType 'application/json' -Body $credentials -TimeoutSec 15
$headers = @{ Authorization = "Bearer $($session.token)" }

try {
    $snapshot = Invoke-RestMethod $snapshotUrl -Headers $headers -TimeoutSec 15
    if (-not $session.token -or $snapshot.profile.id -ne $session.profile.id -or -not $snapshot.products -or -not $snapshot.events) {
        throw 'La sesión, el catálogo o la agenda no se obtuvieron a través del Gateway.'
    }
    Write-Output "Gateway → Identidad → sesión de prueba."
    Write-Output "Gateway → Taller → Identidad y Ferias: $($snapshot.products.Count) productos, $($snapshot.events.Count) ferias."

    $fair = $snapshot.events | Select-Object -First 1
    $lat = [string]::Format([Globalization.CultureInfo]::InvariantCulture, '{0}', $fair.latitude)
    $lon = [string]::Format([Globalization.CultureInfo]::InvariantCulture, '{0}', $fair.longitude)
    $date = Get-Date -Format 'yyyy-MM-dd'
    $forecast = [uri]::new($GatewayUrl, "taller/v1/forecast?latitude=$lat&longitude=$lon&start_date=$date&end_date=$date")
    $weather = Invoke-RestMethod $forecast -Headers $headers -TimeoutSec 15
    if ($date -notin $weather.daily.time) { throw 'No se recibió el pronóstico para la fecha solicitada.' }
    Write-Output "Gateway → Taller → Pronóstico → Open-Meteo: datos recibidos para $date."
} finally {
    if ($session.token) {
        $logout = [uri]::new($GatewayUrl, 'identity/auth/logout')
        Invoke-RestMethod $logout -Method Post -Headers $headers -TimeoutSec 10 | Out-Null
    }
}
