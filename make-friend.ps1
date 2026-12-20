# Builds a portable, zero-dependency Nova Client package for a friend:
#   dist\NovaClient\          (folder to copy / share)
#   dist\NovaClient-Friend.zip (same folder zipped for sending)
# Contains NovaLauncher.jar, the built Nova Client mod jar, a trimmed Java 25 runtime
# and "Start Nova.bat". On first start the launcher auto-installs Fabric 26.2,
# Fabric API, the 9 curated performance mods and (if selected) the optional Kangetsu
# Lyrics Spotify mod from its official CurseForge page (never bundled here).
# No Java/Gradle/Fabric installer needed.
$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $MyInvocation.MyCommand.Path
$distRoot = Join-Path $root "dist"
$dist = Join-Path $distRoot "NovaClient"
$zip = Join-Path $distRoot "NovaClient-Friend.zip"

Write-Host "[1/5] Building Nova Client mod jar..."
& (Join-Path $root "gradlew.bat") -p $root build --console=plain
if ($LASTEXITCODE -ne 0) { throw "Gradle build failed ($LASTEXITCODE)" }

Write-Host "[2/5] Building Nova Launcher..."
cmd /c "`"$root\launcher\build.bat`""
if ($LASTEXITCODE -ne 0) { throw "Launcher build failed ($LASTEXITCODE)" }

Write-Host "[3/5] Locating JDK 25 and copying files..."
$jdk = $null
foreach ($c in @($env:JAVA_HOME, (Join-Path $env:USERPROFILE ".jdks\temurin-25"))) {
    if ($c -and (Test-Path (Join-Path $c "bin\jlink.exe"))) { $jdk = $c; break }
}
if (-not $jdk) {
    $jl = Get-Command jlink.exe -ErrorAction SilentlyContinue
    if ($jl) { $jdk = Split-Path -Parent (Split-Path -Parent $jl.Source) }
}
if (-not $jdk) { throw "JDK with jlink.exe not found (install Temurin 25 or set JAVA_HOME)." }

if (Test-Path $dist) { Remove-Item $dist -Recurse -Force }
New-Item -ItemType Directory -Force $dist | Out-Null
Copy-Item (Join-Path $root "launcher\NovaLauncher.jar") $dist
$nova = Get-ChildItem (Join-Path $root "build\libs") -Filter "nova-client-*.jar" |
    Where-Object { $_.Name -notmatch "sources|javadoc" } |
    Sort-Object LastWriteTime -Descending | Select-Object -First 1
if (-not $nova) { throw "Built Nova jar not found in build\libs" }
Copy-Item $nova.FullName $dist
Copy-Item (Join-Path $root "launcher\resources\assets\nova-client.ico") (Join-Path $dist "nova-client.ico")
Write-Host "      Nova jar: $($nova.Name) ($([Math]::Round($nova.Length/1MB,2)) MB)"

Write-Host "[4/5] Creating bundled Java runtime with jlink..."
$runtime = Join-Path $dist "runtime"
& (Join-Path $jdk "bin\jlink.exe") --add-modules java.base,java.desktop,java.logging,java.net.http,java.prefs,jdk.crypto.ec,jdk.unsupported --strip-debug --no-header-files --no-man-pages --compress=zip-6 --output $runtime
if ($LASTEXITCODE -ne 0) { throw "jlink failed ($LASTEXITCODE)" }

$bat = @"
@echo off
setlocal
set "DIR=%~dp0"
set "JAVA=%DIR%runtime\bin\javaw.exe"
if exist "%JAVA%" goto run
set "JAVA=javaw.exe"
:run
start "" "%JAVA%" -Dfile.encoding=UTF-8 -jar "%DIR%NovaLauncher.jar"
"@
Set-Content -Path (Join-Path $dist "Start Nova.bat") -Value $bat -Encoding ASCII

$readme = @"
NOVA CLIENT - PORTABLE SETUP
============================

Requirements:
- Windows 10/11 (64-bit)
- Official Minecraft Launcher installed and a Microsoft account that owns Minecraft: Java Edition
- Internet connection (the first run downloads Fabric, mods and libraries)

How to start:
1. Double-click "Start Nova.bat" in this folder.
2. The NOVA SETUP WIZARD opens. Choose:
   - PERFORMANCE MODE: Optimized (9 performance mods + FPS Boost) or Vanilla (no
     performance mods and no FPS Boost)
   - GAME INTERFACE: choose Nova or Vanilla separately for each screen:
     Main Menu, Multiplayer and Singleplayer
   - OPTIONAL MOD: Kangetsu Lyrics (third-party Spotify lyrics mod, default OFF).
     Turn it ON if you want it. Nova does not bundle or reupload it; when ON,
     the launcher downloads the official file from its CurseForge page and
     verifies its SHA-1 hash.
3. Click "Install & Continue". Setup automatically installs:
   - Fabric Loader for Minecraft 26.2 (profile fabric-loader-26.2)
   - Nova Client mod + Fabric API
   - in Optimized mode: Sodium, Lithium, FerriteCore, ImmediatelyFast, EntityCulling,
     MoreCulling, Cloth Config, Krypton, BadOptimizations + FPS Boost preset
   - if selected: Kangetsu Lyrics from the official CurseForge page (SHA-1 verified)
   - saves the chosen UI settings to config/nova/ui_choices.json
4. The launcher opens. Click "Launch" - it opens the official Minecraft Launcher and
   presses PLAY automatically. If a login screen appears, sign in once with your
   Microsoft account.
5. Open the ClickGUI with Right Shift and the HUD editor with Left Alt.

Nothing needs to be installed manually - a Java runtime (runtime\) is bundled in this
folder, so it also works on a computer without Java, Gradle or the Fabric installer.
You can change your choices at any time in the launcher: Settings -> Run Setup Wizard,
or toggle Kangetsu Lyrics directly in the Mods tab (Install / Remove).

To share it online, simply share the NovaClient-Friend.zip file.
"@
Set-Content -Path (Join-Path $dist "README.txt") -Value $readme -Encoding UTF8

Write-Host "[5/5] Creating zip..."
if (Test-Path $zip) { Remove-Item $zip -Force }
Compress-Archive -Path $dist -DestinationPath $zip -CompressionLevel Optimal
$size = (Get-ChildItem $dist -Recurse -File | Measure-Object Length -Sum).Sum
Write-Host ""
Write-Host ("Done: {0} ({1:N1} MB)" -f $dist, ($size / 1MB))
Write-Host ("Zip : {0} ({1:N1} MB)" -f $zip, ((Get-Item $zip).Length / 1MB))
