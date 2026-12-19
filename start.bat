@echo off
setlocal
cd /d "%~dp0"
echo ============================================================
echo  Nova Client - dev zagon (gradlew runClient)
echo  Opomba: runClient uporablja offline dev racun, zato
echo  online serverji (DonutSMP, mcpvp) na njem ne delujejo.
echo  Za multiplayer z svojim racunom uporabi install.bat.
echo ============================================================
call gradlew.bat runClient --console=plain
if errorlevel 1 pause
