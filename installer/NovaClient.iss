; Nova Client — Inno Setup 7 installer script
; Builds dist\NovaClient-Setup-0.1.0-alpha.exe from the portable dist\NovaClient folder.
; Build with: make-installer.bat  (requires Inno Setup 7 / ISCC.exe)

#define MyAppName "Nova Client"
#define MyAppVersion "0.1.0-alpha"
#define MyAppNumericVersion "0.1.0.0"
#define MyAppPublisher "ProredniEnder"
#define MyAppURL "https://github.com/ProredniEnder/NovaClient"

[Setup]
AppId={{6D1F8E2A-4B7C-4F3E-9A51-2C8D7E6F1B90}
AppName={#MyAppName}
AppVersion={#MyAppVersion}
AppVerName={#MyAppName} {#MyAppVersion}
AppPublisher={#MyAppPublisher}
AppPublisherURL={#MyAppURL}
AppSupportURL={#MyAppURL}
AppUpdatesURL={#MyAppURL}/releases
DefaultDirName={localappdata}\Programs\Nova Client
DefaultGroupName=Nova Client
DisableProgramGroupPage=yes
PrivilegesRequired=lowest
OutputDir=..\dist
OutputBaseFilename=NovaClient-Setup-{#MyAppVersion}
SetupIconFile=..\launcher\resources\assets\nova-client.ico
UninstallDisplayIcon={app}\nova-client.ico
UninstallDisplayName={#MyAppName} {#MyAppVersion}
Compression=lzma2/max
SolidCompression=yes
WizardStyle=modern
ArchitecturesAllowed=x64compatible
ArchitecturesInstallIn64BitMode=x64compatible
MinVersion=10.0
VersionInfoVersion={#MyAppNumericVersion}
VersionInfoProductVersion={#MyAppNumericVersion}
VersionInfoProductName={#MyAppName}
VersionInfoDescription={#MyAppName} Setup
VersionInfoCompany={#MyAppPublisher}

[Languages]
Name: "english"; MessagesFile: "compiler:Default.isl"

[Tasks]
Name: "desktopicon"; Description: "Create a &Desktop shortcut for Nova Client"; GroupDescription: "Additional shortcuts:"; Flags: checkedonce
Name: "startmenu"; Description: "Create &Start Menu shortcuts (Nova Client, Run Setup Wizard)"; GroupDescription: "Additional shortcuts:"; Flags: checkedonce

[Files]
Source: "..\dist\NovaClient\*"; DestDir: "{app}"; Flags: ignoreversion recursesubdirs createallsubdirs

[Icons]
Name: "{autoprograms}\Nova Client\Nova Client"; Filename: "{app}\runtime\bin\javaw.exe"; Parameters: "-jar ""{app}\NovaLauncher.jar"""; WorkingDir: "{app}"; IconFilename: "{app}\nova-client.ico"; Tasks: startmenu
Name: "{autoprograms}\Nova Client\Run Setup Wizard"; Filename: "{app}\runtime\bin\javaw.exe"; Parameters: "-Dnova.setup=true -jar ""{app}\NovaLauncher.jar"""; WorkingDir: "{app}"; IconFilename: "{app}\nova-client.ico"; Tasks: startmenu
Name: "{autodesktop}\Nova Client"; Filename: "{app}\runtime\bin\javaw.exe"; Parameters: "-jar ""{app}\NovaLauncher.jar"""; WorkingDir: "{app}"; IconFilename: "{app}\nova-client.ico"; Tasks: desktopicon

[Run]
Filename: "{app}\runtime\bin\javaw.exe"; Parameters: "-jar ""{app}\NovaLauncher.jar"""; WorkingDir: "{app}"; Description: "Launch Nova Client Launcher"; Flags: nowait postinstall skipifsilent
