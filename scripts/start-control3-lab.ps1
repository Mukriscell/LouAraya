[CmdletBinding()]
param()

$ErrorActionPreference = 'Stop'
$project = Split-Path -Parent $PSScriptRoot
$package = Split-Path -Parent $project
$backend = Join-Path $project 'backend'
$private = Join-Path $project 'output/control3/private'
$tls = Join-Path $private 'emulator-tls'
$apk = Join-Path $package '02_APK/LouAraya Android.apk'
$services = [ordered]@{ discovery = 8761; identity = 8081; taller = 8082; ferias = 8083; pronostico = 8084; gateway = 8080 }

function Wait-Until([scriptblock]$Check, [int]$Seconds, [string]$Failure) {
    $limit = [DateTime]::UtcNow.AddSeconds($Seconds)
    do {
        if (& $Check) { return }
        Start-Sleep -Seconds 2
    } while ([DateTime]::UtcNow -lt $limit)
    throw $Failure
}

function Find-Python {
    $python = Get-Command python.exe -ErrorAction SilentlyContinue
    $launcher = Get-Command py.exe -ErrorAction SilentlyContinue
    $candidates = @($env:LOUARAYA_PYTHON, $python.Source, $launcher.Source) |
        Where-Object { $_ -and (Test-Path -LiteralPath $_ -PathType Leaf) -and $_ -notlike '*\Microsoft\WindowsApps\*' } |
        Select-Object -Unique
    foreach ($candidate in $candidates) {
        $prefix = @(if ([IO.Path]::GetFileName($candidate) -eq 'py.exe') { '-3' })
        & $candidate @prefix -c 'import sys; sys.exit(0 if sys.version_info >= (3, 9) else 1)' 2>$null | Out-Null
        if ($LASTEXITCODE -eq 0) { return @{ File = $candidate; Prefix = $prefix } }
    }
    throw 'Hace falta Python 3.9 o posterior. Instálalo con autorización del laboratorio y agrégalo a PATH.'
}

function Get-Health([int]$Port) {
    try {
        return (Invoke-RestMethod "http://127.0.0.1:$Port/actuator/health" -TimeoutSec 3).status -eq 'UP'
    } catch {
        return $false
    }
}

function Get-Devices {
    $output = & $adb devices
    if ($LASTEXITCODE -ne 0) { throw 'ADB no pudo enumerar los dispositivos.' }
    foreach ($line in $output) {
        if ($line -match '^(\S+)\s+(device|offline|unauthorized)\s*$') {
            [pscustomobject]@{ Serial = $Matches[1]; State = $Matches[2] }
        }
    }
}

function Select-Entry([string[]]$Entries, [string]$Prompt) {
    if ($Entries.Count -eq 1) { return $Entries[0] }
    for ($i = 0; $i -lt $Entries.Count; $i++) { Write-Host "[$($i + 1)] $($Entries[$i])" }
    $number = 0
    if (![int]::TryParse((Read-Host $Prompt), [ref]$number) -or $number -lt 1 -or $number -gt $Entries.Count) {
        throw 'La selección no es válida.'
    }
    return $Entries[$number - 1]
}

try {
    if (!(Test-Path -LiteralPath $apk -PathType Leaf)) {
        throw 'Extrae el RAR completo y abre INICIAR-LOUARAYA.bat desde la carpeta extraída.'
    }
    foreach ($name in $services.Keys) {
        if (!(Test-Path -LiteralPath (Join-Path $backend "$name/target/$name-1.0.0.jar") -PathType Leaf)) {
            throw "Falta el JAR de $name. Descarga y extrae el paquete completo."
        }
    }

    $docker = (Get-Command docker.exe -ErrorAction SilentlyContinue).Source
    if (!$docker) {
        $installedDocker = Join-Path $env:ProgramFiles 'Docker/Docker/resources/bin/docker.exe'
        if (Test-Path -LiteralPath $installedDocker) {
            $docker = $installedDocker
            $env:Path = "$(Split-Path -Parent $docker);$env:Path"
        } else { throw 'Docker Desktop debe estar instalado y permitido en este PC.' }
    }
    $javaFolders = @(
        $(if ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME 'bin' }),
        (Join-Path $env:ProgramFiles 'Android/Android Studio/jbr/bin')
    )
    foreach ($folder in $javaFolders) {
        if ($folder -and (Test-Path -LiteralPath (Join-Path $folder 'java.exe'))) {
            $env:Path = "$folder;$env:Path"
            break
        }
    }
    $java = (Get-Command java.exe -ErrorAction SilentlyContinue).Source
    if (!$java) { throw 'Hace falta Java 17 o posterior. Configura JAVA_HOME o instala Android Studio con su JDK.' }
    $javaInfo = (& $java -version 2>&1) -join ' '
    if ($javaInfo -notmatch 'version\s+"(\d+)' -or [int]$Matches[1] -lt 17) { throw 'Configura Java 17 o posterior.' }
    $python = Find-Python
    $pythonFile = $python.File
    $pythonPrefix = @($python.Prefix)

    $adb = (Get-Command adb.exe -ErrorAction SilentlyContinue).Source
    foreach ($root in @($env:ANDROID_HOME, $env:ANDROID_SDK_ROOT, (Join-Path $env:LOCALAPPDATA 'Android/Sdk'))) {
        if (!$root) { continue }
        $candidate = Join-Path $root 'platform-tools/adb.exe'
        if (Test-Path -LiteralPath $candidate -PathType Leaf) {
            $adb = $candidate
            break
        }
    }
    if (!$adb) { throw 'Instala Android SDK Platform-Tools o configura ANDROID_HOME.' }
    $sdk = Split-Path -Parent (Split-Path -Parent $adb)
    $emulator = Join-Path $sdk 'emulator/emulator.exe'

    $certificates = @('ca.pem', 'server.pem', 'server-key.pem')
    $missing = @($certificates | Where-Object { !(Test-Path -LiteralPath (Join-Path $tls $_) -PathType Leaf) })
    if ($missing.Count) {
        $archive = Join-Path $package '04_Archivos_privados.rar'
        $unrar = (Get-Command UnRAR.exe -ErrorAction SilentlyContinue).Source
        if (!$unrar) {
            $installedUnrar = Join-Path $env:ProgramFiles 'WinRAR/UnRAR.exe'
            if (Test-Path -LiteralPath $installedUnrar) { $unrar = $installedUnrar }
        }
        if (!$unrar -or !(Test-Path -LiteralPath $archive)) {
            throw "Extrae emulator-tls de 04_Archivos_privados.rar en `"$private`" y vuelve a ejecutar el BAT."
        }
        Write-Host 'Escribe la clave del archivo privado cuando WinRAR la solicite.'
        New-Item -ItemType Directory -Path $private -Force | Out-Null
        $entries = $missing | ForEach-Object { "emulator-tls\$_" }
        & $unrar x -cfg- -o- $archive @entries ($private + '\')
        if ($LASTEXITCODE -ne 0 -or ($certificates | Where-Object { !(Test-Path -LiteralPath (Join-Path $tls $_)) })) {
            throw 'WinRAR no pudo extraer los certificados. Comprueba la clave del RAR interno.'
        }
    }

    $runtime = Join-Path $project 'output/control3/arranque'
    New-Item -ItemType Directory -Path $runtime -Force | Out-Null
    $lock = [IO.File]::Open((Join-Path $runtime 'inicio.lock'), 'OpenOrCreate', 'ReadWrite', 'None')
    try {
        $listeners = @(Get-NetTCPConnection -State Listen -LocalPort @($services.Values) -ErrorAction SilentlyContinue)
        if ($listeners.Count) {
            foreach ($service in $services.GetEnumerator()) {
                $listener = $listeners | Where-Object LocalPort -eq $service.Value | Select-Object -First 1
                $owner = if ($listener) { Get-CimInstance Win32_Process -Filter "ProcessId=$($listener.OwningProcess)" }
                if (!$owner -or $owner.CommandLine -notlike "*$($service.Key)-1.0.0.jar*" -or !(Get-Health $service.Value)) {
                    throw 'Hay servicios incompletos o ajenos en los puertos de LouAraya. Detén el arranque anterior de LouAraya o pide revisar los puertos al encargado.'
                }
            }
            Write-Host 'Los cuatro microservicios, Eureka y el Gateway ya están activos.'
        } else {
            & $docker info --format '{{.ServerVersion}}' 2>$null | Out-Null
            if ($LASTEXITCODE -ne 0) {
                $desktop = Join-Path (Split-Path -Parent (Split-Path -Parent (Split-Path -Parent $docker))) 'Docker Desktop.exe'
                if (!(Test-Path -LiteralPath $desktop)) { $desktop = Join-Path $env:ProgramFiles 'Docker/Docker/Docker Desktop.exe' }
                if ((Test-Path -LiteralPath $desktop) -and !(Get-Process -Name 'Docker Desktop' -ErrorAction SilentlyContinue)) {
                    Start-Process -FilePath $desktop -WindowStyle Hidden
                }
                Write-Host 'Esperando a Docker Desktop…'
                Wait-Until {
                    & $docker info --format '{{.ServerVersion}}' 2>$null | Out-Null
                    $LASTEXITCODE -eq 0
                } 90 'Docker no está listo. Ábrelo y comprueba que use contenedores Linux.'
            }
            $pathBytes = [Text.Encoding]::UTF8.GetBytes($project.ToLowerInvariant())
            $projectKey = [Convert]::ToHexString([Security.Cryptography.SHA256]::HashData($pathBytes)).Substring(0, 12).ToLowerInvariant()
            $env:COMPOSE_PROJECT_NAME = "louaraya-control3-$projectKey"
            $env:LOUARAYA_IDENTITY_PORT = '8081'
            $env:LOUARAYA_TALLER_PORT = '8082'
            $env:LOUARAYA_FERIAS_PORT = '8083'
            $env:LOUARAYA_PRONOSTICO_PORT = '8084'
            $env:LOUARAYA_EUREKA_PORT = '8761'
            $env:LOUARAYA_GATEWAY_PORT = '8080'
            Write-Host 'Arrancando PostgreSQL, Eureka, Gateway y los cuatro microservicios…'
            & (Join-Path $backend 'start-local.ps1') -SkipBuild
        }

        $probe = 'import json,ssl,sys,urllib.request; c=ssl.create_default_context(cafile=sys.argv[1]); sys.exit(0 if all(json.load(urllib.request.urlopen(f"https://127.0.0.1:{p}/actuator/health",context=c,timeout=3))["status"]=="UP" for p in (8441,8442)) else 1)'
        $certificate = Join-Path $tls 'ca.pem'
        $bridgeReady = {
            & $pythonFile @pythonPrefix -c $probe $certificate 2>$null | Out-Null
            $LASTEXITCODE -eq 0
        }
        if (!(& $bridgeReady)) {
            if (Get-NetTCPConnection -State Listen -LocalPort 8441,8442 -ErrorAction SilentlyContinue) {
                throw 'El puente HTTPS no respondió y hay puertos 8441 o 8442 ocupados.'
            }
            $bridgeScript = Join-Path $PSScriptRoot 'control3_emulator_tls.py'
            $bridgeArgs = ($pythonPrefix + @('-u', ('"' + $bridgeScript + '"'), '--tls-directory', ('"' + $tls + '"'))) -join ' '
            Start-Process -FilePath $pythonFile -ArgumentList $bridgeArgs -WorkingDirectory $project -WindowStyle Hidden `
                -RedirectStandardOutput (Join-Path $runtime 'puente.out.log') -RedirectStandardError (Join-Path $runtime 'puente.err.log')
            Wait-Until $bridgeReady 25 "El puente HTTPS no inició. Revisa `"$runtime\puente.err.log`"."
        }
        Write-Host 'Puente HTTPS comprobado.'

        $attached = @(Get-Devices)
        if (!$attached.Count) {
            if (!(Test-Path -LiteralPath $emulator -PathType Leaf)) {
                throw 'Conecta un Android con depuración USB o configura un emulador en Android Studio.'
            }
            $avds = @(& $emulator -list-avds | Where-Object { $_ -match '^[\w.-]+$' })
            if (!$avds.Count) { throw 'Crea un emulador en Android Studio o conecta un teléfono por USB.' }
            $avd = Select-Entry $avds 'Elige el emulador'
            Write-Host "Abriendo el emulador $avd…"
            Start-Process -FilePath $emulator -ArgumentList @('-avd', $avd) -WindowStyle Normal
        } elseif ($attached.State -contains 'unauthorized') {
            Write-Host 'Desbloquea tu teléfono y acepta el permiso de depuración USB.'
        }
        Wait-Until { @(Get-Devices | Where-Object State -eq 'device').Count -gt 0 } 120 'ADB no encontró un dispositivo autorizado. Revisa el cable, el permiso de depuración o Device Manager.'
        $serial = Select-Entry @(Get-Devices | Where-Object State -eq 'device' | Select-Object -ExpandProperty Serial) 'Elige el Android'
        if ($serial -like 'emulator-*') {
            Wait-Until { ((& $adb -s $serial shell getprop sys.boot_completed 2>$null) -join '').Trim() -eq '1' } 120 'El emulador todavía no terminó de arrancar.'
        }
        foreach ($port in 8441,8442) {
            & $adb -s $serial reverse "tcp:$port" "tcp:$port"
            if ($LASTEXITCODE -ne 0) { throw "ADB no pudo habilitar el puerto $port para $serial." }
        }
        Write-Host "Instalando LouAraya en $serial…"
        & $adb -s $serial install -r $apk
        if ($LASTEXITCODE -ne 0) { throw 'ADB no pudo instalar el APK. Lee el error de instalación mostrado arriba.' }
        $launch = & $adb -s $serial shell am start -W -n 'cl.duoc.louaraya.control3/cl.duoc.louaraya.MainActivity'
        $launch | Write-Host
        if ($LASTEXITCODE -ne 0 -or ($launch -match 'Error|Exception')) { throw 'ADB no pudo abrir LouAraya.' }
        Write-Host 'LouAraya está abierta. Usuario de demostración: cliente.demo o admin.demo. Clave: LouDemo2026!'
    } finally {
        $lock.Dispose()
    }
} catch {
    Write-Host "Error de arranque. $($_.Exception.Message)" -ForegroundColor Red
    exit 1
}
