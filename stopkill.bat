@echo off
setlocal enabledelayedexpansion
title TinyASR Studio - Stop ^& Kill
cd /d "%~dp0"

set "PORT=8765"
set "PID_FILE=%~dp0.server.pid"
set "KILLED=0"

echo ============================================================
echo   Stopping TinyASR Studio Server (Port %PORT%)
echo ============================================================

:: 1. Kill PID saved in .server.pid (if present)
if exist "%PID_FILE%" (
    set /p SAVED_PID=<"%PID_FILE%"
    if defined SAVED_PID (
        tasklist /FI "PID eq !SAVED_PID!" 2>nul | find "!SAVED_PID!" >nul 2>&1
        if not errorlevel 1 (
            echo [INFO] Terminating saved server PID: !SAVED_PID! ...
            taskkill /F /T /PID !SAVED_PID! >nul 2>&1
            set "KILLED=1"
        )
    )
    del /q "%PID_FILE%" >nul 2>&1
)

:: 2. Find and kill any process still listening on port 8765
for /f "tokens=5" %%a in ('netstat -ano ^| findstr ":%PORT% " ^| findstr "LISTENING"') do (
    set "LPID=%%a"
    if not "!LPID!"=="0" (
        echo [INFO] Killing process on port %PORT% (PID: !LPID!) ...
        taskkill /F /T /PID !LPID! >nul 2>&1
        set "KILLED=1"
    )
)

:: 3. Safety net: kill any stray python process running this folder's server.py
set "APP_DIR=%~dp0"
for /f "usebackq delims=" %%p in (`powershell -NoProfile -Command "$d='%APP_DIR%'.TrimEnd('\'); Get-CimInstance Win32_Process -Filter \"Name='python.exe' OR Name='python3.exe'\" | Where-Object { $_.CommandLine -like '*server.py*' -and $_.CommandLine -match [regex]::Escape($d) } | Select-Object -ExpandProperty ProcessId"`) do (
    echo [INFO] Killing stray server.py process (PID: %%p) ...
    taskkill /F /T /PID %%p >nul 2>&1
    set "KILLED=1"
)

if "%KILLED%"=="1" (
    echo [OK] TinyASR Studio server stopped cleanly.
) else (
    echo [INFO] No running TinyASR Studio server found on port %PORT%.
)

echo.
timeout /t 2 >nul
exit /b 0
