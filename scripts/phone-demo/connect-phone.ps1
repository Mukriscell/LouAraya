[CmdletBinding()]
param(
    [Parameter(Mandatory)]
    [string] $PackageRoot,
    [ValidateRange(1, 65535)]
    [int] $IdentityHostPort = 18441,
    [ValidateRange(1, 65535)]
    [int] $TallerHostPort = 18442,
    [switch] $SkipInstall
)

$ErrorActionPreference = 'Stop'

function Find-Adb {
    $candidate = Join-Path $PackageRoot 'Herramientas\platform-tools\adb.exe'
    if (Test-Path -LiteralPath $candidate -PathType Leaf) { return $candidate }

    $sdkRoots = @($env:ANDROID_SDK_ROOT, $env:ANDROID_HOME)
    if ($env:LOCALAPPDATA) {
        $sdkRoots += Join-Path $env:LOCALAPPDATA 'Android\Sdk'
    }
    foreach ($sdkRoot in $sdkRoots) {
        if ($sdkRoot) {
            $candidate = Join-Path $sdkRoot 'platform-tools\adb.exe'
            if (Test-Path -LiteralPath $candidate -PathType Leaf) { return $candidate }
        }
    }

    $command = Get-Command adb.exe -CommandType Application -ErrorAction SilentlyContinue |
        Select-Object -First 1
    if ($command) { return $command.Source }

    throw 'No se encontro ADB. Descarga SDK Platform-Tools para Windows desde https://developer.android.com/tools/releases/platform-tools y extrae la carpeta platform-tools en Herramientas.'
}

function Invoke-Adb {
    param([string[]] $Arguments)

    $ErrorActionPreference = 'Continue'
    $lines = @(& $adb @Arguments 2>&1 | ForEach-Object { $_.ToString() })
    [pscustomobject]@{ ExitCode = $LASTEXITCODE; Text = ($lines -join "`n").Trim() }
}

function Get-ReadyUsbTargets {
    $startInfo = New-Object System.Diagnostics.ProcessStartInfo
    $startInfo.FileName = $adb
    $startInfo.Arguments = 'track-devices --proto-text'
    $startInfo.UseShellExecute = $false
    $startInfo.CreateNoWindow = $true
    $startInfo.RedirectStandardOutput = $true
    $startInfo.RedirectStandardError = $true
    $process = [System.Diagnostics.Process]::Start($startInfo)
    try {
        $snapshot = $process.StandardOutput.ReadToEndAsync()
        [void] $process.StandardError.ReadToEndAsync()
        if (-not $process.WaitForExit(1200)) { $process.Kill() }
        if (-not $snapshot.Wait(2000)) { return }

        $devices = [regex]::Matches($snapshot.Result, '(?ms)^device\s*\{\s*(?<body>.*?)^\s*\}')
        foreach ($device in $devices) {
            $body = $device.Groups['body'].Value
            if ($body -notmatch '(?m)^\s*connection_type:\s*USB\s*$' -or
                $body -notmatch '(?m)^\s*state:\s*DEVICE\s*$') { continue }

            $transport = [regex]::Match($body, '(?m)^\s*transport_id:\s*(\d+)\s*$').Groups[1].Value
            $serial = [regex]::Match($body, '(?m)^\s*serial:\s*"([^"\r\n]+)"').Groups[1].Value
            $model = [regex]::Match($body, '(?m)^\s*model:\s*"([^"\r\n]+)"').Groups[1].Value
            if ($transport -and $serial) {
                [pscustomobject]@{ Transport = $transport; Serial = $serial; Model = $model }
            }
        }
    }
    finally {
        $process.Dispose()
    }
}

function Select-UsbTarget {
    $probe = Invoke-Adb -Arguments @('-d', 'get-serialno')
    if ($probe.ExitCode -eq 0 -and $probe.Text -match '^[^\s]+$') {
        return [pscustomobject]@{ Arguments = @('-s', $probe.Text); Serial = $probe.Text }
    }

    if ($probe.Text -match 'more than one|multiple') {
        $phones = @(Get-ReadyUsbTargets | Sort-Object -Property Transport -Unique)
        if ($phones.Count -eq 0) {
            throw 'ADB encontro varios dispositivos USB. Desconecta los demas y vuelve a ejecutar Conectar telefono con tu Android desbloqueado y autorizado.'
        }

        $choice = 1
        if ($phones.Count -gt 1) {
            Write-Host 'Telefonos USB disponibles'
            for ($i = 0; $i -lt $phones.Count; $i++) {
                Write-Host ('  {0}. {1} ({2})' -f ($i + 1), $phones[$i].Serial, $phones[$i].Model)
            }
            $answer = Read-Host 'Numero de tu telefono'
            if (-not [int]::TryParse($answer, [ref] $choice) -or $choice -lt 1 -or $choice -gt $phones.Count) {
                throw 'Seleccion invalida. Vuelve a ejecutar Conectar telefono.'
            }
        }

        $selected = $phones[$choice - 1]
        return [pscustomobject]@{ Arguments = @('-t', $selected.Transport); Serial = $selected.Serial }
    }

    if ($probe.Text -match 'unauthorized|authorizing') {
        throw 'Desbloquea el telefono, acepta el aviso Permitir depuracion USB y ejecuta Conectar telefono otra vez.'
    }
    if ($probe.Text -match 'offline') {
        throw 'El telefono aparece desconectado en ADB. Vuelve a conectar el cable de datos, desbloquea el telefono y acepta la depuracion USB.'
    }

    throw "ADB no encontro un Android por USB. Usa un cable de datos, activa Depuracion USB, desbloquea el telefono y prueba otro puerto USB. Si Windows sigue sin verlo, revisa el controlador USB del fabricante. $($probe.Text)"
}

if ($IdentityHostPort -eq $TallerHostPort) { throw 'Identidad y Taller necesitan puertos distintos en el PC.' }
$adb = Find-Adb
$apk = Join-Path $PackageRoot '02_APK\LouAraya Android.apk'
if (-not $SkipInstall -and -not (Test-Path -LiteralPath $apk -PathType Leaf)) {
    throw 'No se encontro 02_APK\LouAraya Android.apk. Extrae el RAR completo en una carpeta.'
}

$server = Invoke-Adb -Arguments @('start-server')
if ($server.ExitCode -ne 0) { throw "No se pudo iniciar ADB en Windows. $($server.Text)" }

$target = Select-UsbTarget
$status = Invoke-Adb -Arguments ($target.Arguments + @('get-state'))
if ($status.ExitCode -ne 0 -or $status.Text -ne 'device') {
    throw "El Android USB seleccionado no esta listo. Desbloquealo y acepta el aviso de depuracion USB. $($status.Text)"
}

$before = Invoke-Adb -Arguments ($target.Arguments + @('reverse', '--list'))
if ($before.ExitCode -ne 0) { throw "No se pudieron consultar las conexiones USB. $($before.Text)" }
$previousIdentity = [regex]::Match($before.Text, '(?m)(?:^|\s)tcp:8441\s+(\S+)\s*$').Groups[1].Value

$identity = Invoke-Adb -Arguments ($target.Arguments + @('reverse', 'tcp:8441', "tcp:$IdentityHostPort"))
if ($identity.ExitCode -ne 0) { throw "No se pudo enlazar Identidad por USB. $($identity.Text)" }
$taller = Invoke-Adb -Arguments ($target.Arguments + @('reverse', 'tcp:8442', "tcp:$TallerHostPort"))
if ($taller.ExitCode -ne 0) {
    if ($previousIdentity) {
        Invoke-Adb -Arguments ($target.Arguments + @('reverse', 'tcp:8441', $previousIdentity)) | Out-Null
    } else {
        Invoke-Adb -Arguments ($target.Arguments + @('reverse', '--remove', 'tcp:8441')) | Out-Null
    }
    throw "No se pudo enlazar Taller por USB. $($taller.Text)"
}

if (-not $SkipInstall) {
    Write-Host 'Instalando el APK firmado en el telefono. Los datos se conservan si ya esta instalada la misma firma.'
    $installation = Invoke-Adb -Arguments ($target.Arguments + @('install', '-r', $apk))
    if ($installation.ExitCode -ne 0 -or $installation.Text -notmatch '(?m)^Success\s*$') {
        throw "Android no pudo instalar el APK firmado. Si hay una version incompatible, revisa primero sus datos. $($installation.Text)"
    }
}

$launch = Invoke-Adb -Arguments ($target.Arguments + @('shell', 'am', 'start', '-n', 'cl.duoc.louaraya.control3/cl.duoc.louaraya.MainActivity'))
if ($launch.ExitCode -ne 0 -or $launch.Text -match '(?im)^Error') {
    throw "El enlace USB quedo listo, pero Android no pudo abrir LouAraya. Comprueba que este instalada la version de 02_APK. $($launch.Text)"
}
Write-Host "LouAraya esta abierta en el telefono $($target.Serial). Manten el cable USB conectado."
