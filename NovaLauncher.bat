@echo off
setlocal
set "JAR=%~dp0launcher\NovaLauncher.jar"
set "JAVA=%~dp0dist\NovaClient\runtime\bin\javaw.exe"
if not exist "%JAVA%" if defined JAVA_HOME if exist "%JAVA_HOME%\bin\javaw.exe" set "JAVA=%JAVA_HOME%\bin\javaw.exe"
if not exist "%JAVA%" if exist "%USERPROFILE%\.jdks\temurin-25\bin\javaw.exe" set "JAVA=%USERPROFILE%\.jdks\temurin-25\bin\javaw.exe"
if not exist "%JAVA%" set "JAVA=javaw.exe"
if not exist "%JAR%" (
  call "%~dp0launcher\build.bat"
)
start "" "%JAVA%" -jar "%JAR%"
