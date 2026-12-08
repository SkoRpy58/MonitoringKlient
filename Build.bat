@echo off
cd /d "E:\Work\MonitoringKlient"
echo Building Main.java...
javac -encoding UTF-8 Main.java
if %errorlevel% neq 0 (
    echo BUILD FAILED!
    pause
    exit /b 1
)
echo BUILD SUCCESSFUL!
pause
