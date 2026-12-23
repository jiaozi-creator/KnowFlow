@echo off
setlocal
cd /d "%~dp0"
chcp 65001 >nul
set "OUT=%TEMP%\KnowFlow-%RANDOM%-%RANDOM%"
mkdir "%OUT%" || exit /b 1
java -m jdk.compiler/com.sun.tools.javac.Main -encoding UTF-8 -d "%OUT%" backend/src/main/java/com/knowflow/agent/ReviewEngine.java backend/src/main/java/com/knowflow/agent/Fusion.java backend/src/main/java/com/knowflow/agent/RuntimePolicy.java demo/Scenario.java demo/RankBench.java
if errorlevel 1 goto end
java -cp "%OUT%" Scenario
if errorlevel 1 goto end
java -cp "%OUT%" RankBench
:end
pause
