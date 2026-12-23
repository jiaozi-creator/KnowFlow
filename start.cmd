@echo off
setlocal
cd /d "%~dp0"
docker compose version >nul 2>&1 || goto help
docker info >nul 2>&1 || goto help
docker compose -p knowflow-agent-dev up -d --build || goto error
echo Waiting for backend...
powershell -NoProfile -Command "for($i=0;$i -lt 90;$i++){try{$r=Invoke-RestMethod http://127.0.0.1:3000/actuator/health -TimeoutSec 3;if($r.status -eq 'UP'){exit 0}}catch{};Start-Sleep 2};exit 1"
if errorlevel 1 goto error
start "" http://127.0.0.1:3000
exit /b 0
:help
echo Start Docker Desktop with Linux containers and Compose V2 first.
pause
exit /b 1
:error
echo Check ports or run docker compose -p knowflow-agent-dev logs --tail 80
pause
exit /b 1
