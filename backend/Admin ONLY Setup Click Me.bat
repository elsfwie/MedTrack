@echo off
setlocal
title MedTrack Backend Setup
cd /d "%~dp0"

echo.
echo Welcome %USERNAME%
echo.

where python >nul 2>nul
if errorlevel 1 (
    echo Python not found on this PC. Install Python first, then run this again.
    pause
    exit /b 1
)

if exist ".venv\Scripts\python.exe" (
    echo venv already there. Skipping.
) else (
    echo Making venv...
    python -m venv .venv
    if errorlevel 1 (
        echo Failed to make venv.
        pause
        exit /b 1
    )
)

set "NEEDS_INSTALL=1"
".venv\Scripts\python.exe" -c "import fastapi, uvicorn, sqlalchemy, psycopg, pydantic, dotenv, requests, jose" >nul 2>nul
if not errorlevel 1 set "NEEDS_INSTALL=0"

if "%NEEDS_INSTALL%"=="1" (
    echo Installing requirements...
    ".venv\Scripts\python.exe" -m pip install -q -r requirements.txt
    if errorlevel 1 (
        echo Install failed. Check your internet.
        pause
        exit /b 1
    )
) else (
    echo Requirements already installed. Skipping.
)

rem ---- .env: copy template if missing, then fill in secrets ----
if not exist ".env" (
    copy /y ".env.example" ".env" >nul
    echo Made .env from template.
)

findstr /c:"password=<your-db-password>" ".env" >nul 2>nul
if errorlevel 1 goto skippass
echo.
echo DB password is still the placeholder. Ask your team lead for the Supabase password.
:askpass
set "DBPASS="
set /p "DBPASS=Paste it here: "
if not defined DBPASS goto askpass
powershell -NoProfile -Command "(Get-Content -LiteralPath '.env') | ForEach-Object { $_.Replace('password=<your-db-password>', 'password=' + $env:DBPASS) } | Set-Content -LiteralPath '.env' -Encoding ASCII"
set "DBPASS="
echo Password saved.
:skippass

findstr /c:"supabase_service_role=<your-service-role-key>" ".env" >nul 2>nul
if errorlevel 1 goto skipkey2
echo.
echo Supabase service role key is still the placeholder. Ask your team lead (Supabase dashboard - Settings - API - service_role).
:askkey
set "SVCKEY="
set /p "SVCKEY=Paste it here: "
if not defined SVCKEY goto askkey
powershell -NoProfile -Command "(Get-Content -LiteralPath '.env') | ForEach-Object { $_.Replace('supabase_service_role=<your-service-role-key>', 'supabase_service_role=' + $env:SVCKEY) } | Set-Content -LiteralPath '.env' -Encoding ASCII"
set "SVCKEY="
echo Service role key saved.
:skipkey2

echo.
call .venv\Scripts\activate.bat
choice /c YN /m "Start backend server now? "

if errorlevel 2 goto shell

rem ---- kill old servers first so only 1 runs (reload workers dont say uvicorn, catch those too) ----
echo.
echo Stopping old backend servers...
powershell -NoProfile -Command "$all = Get-CimInstance Win32_Process; $srv = @($all | Where-Object { $_.ProcessId -ne $PID -and $_.CommandLine -match 'uvicorn app.main' }); $ids = @($srv.ProcessId); $live = @($all.ProcessId); $workers = @($all | Where-Object { $_.Name -eq 'python.exe' -and $_.CommandLine -match 'multiprocessing-fork' -and ($ids -contains $_.ParentProcessId -or $live -notcontains $_.ParentProcessId) }); $kill = $srv + $workers; $kill | ForEach-Object { Stop-Process -Id $_.ProcessId -Force -ErrorAction SilentlyContinue }; Write-Host ('Stopped ' + $kill.Count + ' old process(es).')"
timeout /t 1 /nobreak >nul

echo.
echo Server on http://127.0.0.1:8000   docs at http://127.0.0.1:8000/docs
echo App default is http://localhost:8000 (phone on USB: press Run, the build links it).
echo Emulator without adb reverse: set backendBaseUrl=http://10.0.2.2:8000 in local.properties
echo Phone on the same Wi-Fi (use the address of your Wi-Fi adapter):
for /f "tokens=2 delims=:" %%a in ('ipconfig ^| findstr /c:"IPv4"') do (
    set "ip=%%a"
    call echo    http://%%ip: =%%:8000
)
echo Press Ctrl+C to stop it.
echo.
uvicorn app.main:app --host 0.0.0.0 --port 8000 --reload

:shell
echo.
echo venv is on. Run uvicorn again if you need it. Type exit to close.
echo.
cmd /k
endlocal
