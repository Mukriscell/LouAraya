@echo off
setlocal
set "PATH=%ProgramFiles%\PowerShell\7;%PATH%"
where pwsh.exe >nul 2>nul
if errorlevel 1 (
    echo Instala PowerShell 7 o pide al encargado del laboratorio que lo habilite.
    pause
    exit /b 1
)
pwsh.exe -NoLogo -NoProfile -File "%~dp001_Proyecto\scripts\start-control3-lab.ps1"
set "RESULT=%ERRORLEVEL%"
if not "%RESULT%"=="0" pause
exit /b %RESULT%
