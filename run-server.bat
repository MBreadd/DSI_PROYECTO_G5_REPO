@echo off
cd /d "%~dp0"
if not exist "target\servicedesk-1.0.0.jar" (
    echo [ERROR] No se encuentra target\servicedesk-1.0.0.jar. Ejecuta primero: mvn clean package
    pause
    exit /b 1
)
java -jar target\servicedesk-1.0.0.jar --server %*
