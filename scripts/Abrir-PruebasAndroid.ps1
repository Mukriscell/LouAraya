$ErrorActionPreference = 'Stop'
$project = Split-Path -Parent $PSScriptRoot
$reports = Join-Path $project 'app/build/reports'
$junit = Join-Path $reports 'tests/testDebugUnitTest/index.html'
$jacoco = Join-Path $reports 'jacoco/reportControl3LogicCoverage'
$started = [DateTime]::UtcNow

Push-Location $project
try {
    & .\gradlew.bat ':app:testDebugUnitTest' '--rerun' ':app:reportControl3LogicCoverage' '-PlouArayaCoverage=true'
    $gradleExit = $LASTEXITCODE
} finally {
    Pop-Location
}

if ($gradleExit -ne 0) {
    $result = Get-Item -LiteralPath $junit -ErrorAction SilentlyContinue
    if ($result -and $result.LastWriteTimeUtc -ge $started) {
        Start-Process -FilePath $result.FullName
    }
    exit $gradleExit
}

Resolve-Path -LiteralPath $junit, (Join-Path $jacoco 'html/index.html') | Out-Null
[xml]$coverage = Get-Content -LiteralPath (Join-Path $jacoco 'reportControl3LogicCoverage.xml') -Raw
$lines = $coverage.SelectSingleNode('/report/counter[@type="LINE"]')
$total = [long]$lines.covered + [long]$lines.missed
if ($total -le 0) { throw 'JaCoCo no registró líneas para calcular la cobertura.' }

$culture = [Globalization.CultureInfo]::GetCultureInfo('es-CL')
$percent = ([long]$lines.covered / $total).ToString('P2', $culture)
$coveredText = ([long]$lines.covered).ToString('N0', $culture)
$totalText = $total.ToString('N0', $culture)
$summary = Join-Path $reports 'cobertura-lineas-android.html'
@"
<!doctype html>
<html lang="es">
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>Cobertura de líneas Android</title>
<style>
  body { font-family: system-ui, sans-serif; max-width: 42rem; margin: 3rem auto; padding: 0 1rem; }
  strong { font-size: 2rem; }
</style>
<main>
  <h1>Cobertura de líneas Android</h1>
  <p><strong>$percent</strong></p>
  <p>JaCoCo registró $coveredText de $totalText líneas cubiertas en la lógica evaluada.</p>
  <ul>
    <li><a href="tests/testDebugUnitTest/index.html">Resultados de las pruebas unitarias</a></li>
    <li><a href="jacoco/reportControl3LogicCoverage/html/index.html">Informe completo de JaCoCo</a></li>
  </ul>
</main>
</html>
"@ | Set-Content -LiteralPath $summary -Encoding utf8

Write-Output "Cobertura de líneas Android calculada por JaCoCo: $percent ($coveredText de $totalText)."
Start-Process -FilePath $junit
Start-Process -FilePath $summary
