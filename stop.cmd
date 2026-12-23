@echo off
cd /d "%~dp0"
docker compose -p knowflow-agent-dev stop
pause
