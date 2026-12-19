@echo off
setlocal
cd /d "%~dp0"
set "ISCC="
if defined INNO_SETUP_HOME if exist "%INNO_SETUP_HOME%\ISCC.exe" set "ISCC=%INNO_SETUP_HOME%\ISCC.exe"
if not defined ISCC if exist "%ProgramFiles(x86)%\Inno Setup 7\ISCC.exe" set "ISCC=%ProgramFiles(x86)%\Inno Setup 7\ISCC.exe"
if not defined ISCC if exist "%ProgramFiles%\Inno Setup 7\ISCC.exe" set "ISCC=%ProgramFiles%\Inno Setup 7\ISCC.exe"
if not defined ISCC if exist "%LOCALAPPDATA%\Programs\Inno Setup 7\ISCC.exe" set "ISCC=%LOCALAPPDATA%\Programs\Inno Setup 7\ISCC.exe"
if not defined ISCC for /f "delims=" %%i in ('where ISCC.exe 2^>nul') do set "ISCC=%%i"
if not defined ISCC (
  echo Inno Setup 7 not found. Install it from https://jrsoftware.org/isinfo.php or set INNO_SETUP_HOME.
  exit /b 1
)
if not exist "dist\NovaClient\NovaLauncher.jar" (
  echo dist\NovaClient not found - building portable package first...
  call "%~dp0make-friend.bat"
  if errorlevel 1 exit /b 1
)
"%ISCC%" "installer\NovaClient.iss"
if errorlevel 1 exit /b 1
echo Built dist\NovaClient-Setup-0.1.0-alpha.exe
