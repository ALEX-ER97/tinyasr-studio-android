@echo off
setlocal enabledelayedexpansion
title TinyASR Studio - Launcher
cd /d "%~dp0"

set "PORT=8765"
set "URL=http://127.0.0.1:%PORT%/"
set "PID_FILE=%~dp0.server.pid"

:: Prefer bundled portable Python inside tools\python\, else fallback to system Python
set "PY_EXE="
if exist "%~dp0tools\python\python.exe" (
    set "PY_EXE=%~dp0tools\python\python.exe"
    echo [INFO] Using portable Python: tools\python\python.exe
) else (
    where python >nul 2>&1
    if not errorlevel 1 (
        set "PY_EXE=python"
    ) else (
        echo [ERROR] Python not found in tools\python\ or PATH. Please install Python 3.
        pause
        exit /b 1
    )
)

:: Check if server is already listening on port 8765
set "ALREADY_RUNNING="
for /f "tokens=5" %%a in ('netstat -ano ^| findstr ":%PORT% " ^| findstr "LISTENING"') do (
    set "ALREADY_RUNNING=%%a"
)

if defined ALREADY_RUNNING (
    echo [INFO] TinyASR Studio is already running on port %PORT% (PID: !ALREADY_RUNNING!).
    echo [INFO] Opening browser: %URL%
    start "" "%URL%"
    timeout /t 2 >nul
    exit /b 0
)

echo ============================================================
echo   Starting TinyASR Studio (Hindi + English)
echo   URL : %URL%
echo   Stop: Run stopkill.bat to terminate the server
echo ============================================================

:: Launch server.py in its own minimized window and record PID via PowerShell
for /f "usebackq delims=" %%p in (`powershell -NoProfile -Command "$p = Start-Process -FilePath '%PY_EXE%' -ArgumentList '\"%~dp0server.py\" --no-browser' -WorkingDirectory '%~dp0' -WindowStyle Minimized -PassThru; $p.Id"`) do (
    echo %%p> "%PID_FILE%"
    set "SERVER_PID=%%p"
)

if not defined SERVER_PID (
    echo [ERROR] Failed to start server.py.
    pause
    exit /b 1
)

echo [OK] Server started (PID: %SERVER_PID%). Waiting for port %PORT%...

:: Wait briefly until server listens (max ~6 seconds)
set /a TRIES=0
:wait_loop
set /a TRIES+=1
netstat -ano | findstr ":%PORT% " | findstr "LISTENING" >nul 2>&1
if not errorlevel 1 goto ready
if %TRIES% GEQ 12 goto ready
timeout /t 1 /nobreak >nul
goto wait_loop

:ready
echo [OK] Opening %URL%
start "" "%URL%"
timeout /t 2 >nul
exit /b 0
