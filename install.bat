@echo off
setlocal
cd /d "%~dp0"
echo ============================================================
echo  Nova Client - namestitev v .minecraft\mods
echo  (Nova + Fabric API + izbrani FPS moduli)
echo  Po namestitvi v uradnem launcherju zazeni Fabric 26.2 profil.
echo ============================================================
call gradlew.bat installClient --console=plain
pause
