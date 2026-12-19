@echo off
setlocal
cd /d "%~dp0"
set "JDK="
if defined JAVA_HOME if exist "%JAVA_HOME%\bin\javac.exe" set "JDK=%JAVA_HOME%\bin"
if not defined JDK if exist "%USERPROFILE%\.jdks\temurin-25\bin\javac.exe" set "JDK=%USERPROFILE%\.jdks\temurin-25\bin"
if defined JDK (
  set "JAVAC=%JDK%\javac.exe"
  set "JAR=%JDK%\jar.exe"
) else (
  set "JAVAC=javac"
  set "JAR=jar"
)
if exist out rmdir /s /q out
mkdir out
copy /Y "..\src\main\resources\assets\nova\curated_mods.json" "resources\curated_mods.json" >nul
"%JAVAC%" --release 17 -encoding UTF-8 -d out -sourcepath src src\dev\nova\launcher\NovaLauncher.java
if errorlevel 1 (
  echo Build failed.
  exit /b 1
)
"%JAR%" --create --file NovaLauncher.jar --main-class dev.nova.launcher.NovaLauncher -C out . -C resources .
rmdir /s /q out
echo Built NovaLauncher.jar
