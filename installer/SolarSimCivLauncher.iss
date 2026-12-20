; SolarSim Civ CDN-first launcher. The game itself is downloaded on first launch.
#define MyAppName "SolarSim Civ Launcher"
#define MyAppPublisher "Not a Glitch Studios"
#ifndef SolarSimVersion
  #define SolarSimVersion "1.0.1"
#endif
#ifndef SolarSimArch
  #define SolarSimArch "x64"
#endif

[Setup]
AppId={{64377487-B71D-477D-B83A-A3F7C014C6CE}
AppName={#MyAppName}
AppVersion={#SolarSimVersion}
AppVerName=SolarSim Civ Launcher {#SolarSimVersion}
AppPublisher={#MyAppPublisher}
AppPublisherURL=https://notaglitch.net/
AppSupportURL=https://solarsim.fun/
AppUpdatesURL=https://solarsim.fun/
DefaultDirName={localappdata}\Programs\SolarSim Civ Launcher
DefaultGroupName=SolarSim Civ
UninstallDisplayIcon={app}\SolarSimCivLauncher.exe
OutputDir=..\launcher\build\distributions
OutputBaseFilename=SolarSimCiv-Launcher-Setup-{#SolarSimArch}-{#SolarSimVersion}
Compression=lzma2

; Signed as Not a Glitch Studios when CI passes /DSignInstaller and /Snag=... (the workflow's signing step)
#ifdef SignInstaller
SignTool=nag
SignedUninstaller=yes
#endif
SolidCompression=yes
SetupIconFile=assets\solarsim-launcher-icon.ico
WizardImageFile=assets\wizard-large.png
WizardSmallImageFile=assets\wizard-launcher-square.png
WizardStyle=modern
LicenseFile=SolarSimCiv-Terms.txt
PrivilegesRequired=lowest
#if SolarSimArch == "arm64"
ArchitecturesAllowed=arm64
ArchitecturesInstallIn64BitMode=arm64
#else
ArchitecturesAllowed=x64compatible
ArchitecturesInstallIn64BitMode=x64compatible
#endif
MinVersion=10.0
CloseApplications=yes
RestartApplications=no
ShowLanguageDialog=no
VersionInfoCompany={#MyAppPublisher}
VersionInfoDescription=SolarSim Civ CDN Game Launcher
VersionInfoProductName=SolarSim Civ Launcher
VersionInfoVersion=0.8.8.81

[Languages]
Name: "english"; MessagesFile: "compiler:Default.isl"

[Tasks]
Name: "desktopicon"; Description: "Create a desktop shortcut"; GroupDescription: "Additional shortcuts:"; Flags: unchecked

[Files]
Source: "..\launcher\build\jpackage\SolarSimCivLauncher\*"; DestDir: "{app}"; Flags: ignoreversion recursesubdirs createallsubdirs
Source: "assets\solarsim-launcher-icon.ico"; DestDir: "{app}"; Flags: ignoreversion

[Icons]
Name: "{group}\SolarSim Civ Launcher"; Filename: "{app}\SolarSimCivLauncher.exe"; WorkingDir: "{app}"; IconFilename: "{app}\solarsim-launcher-icon.ico"
Name: "{autodesktop}\SolarSim Civ Launcher"; Filename: "{app}\SolarSimCivLauncher.exe"; WorkingDir: "{app}"; IconFilename: "{app}\solarsim-launcher-icon.ico"; Tasks: desktopicon

[Run]
Filename: "{app}\SolarSimCivLauncher.exe"; Description: "Launch SolarSim Civ Launcher"; Flags: postinstall nowait skipifsilent runasoriginaluser

Filename: "{app}\SolarSimCivLauncher.exe"; Flags: nowait skipifnotsilent runasoriginaluser; Check: IsLauncherUpdate

[Code]
function IsLauncherUpdate: Boolean;
begin
  Result := WizardSilent and (ExpandConstant('{param:SOLARSIMUPDATE|0}') = '1');
end;

function PrepareToInstall(var NeedsRestart: Boolean): String;
begin
  Result := '';
  if IsLauncherUpdate then
    if not (FileExists(ExpandConstant('{app}\unins000.exe')) and
            FileExists(ExpandConstant('{app}\SolarSimCivLauncher.exe'))) then
      Result := 'Existing launcher installation not found.';
end;

[UninstallDelete]
; Managed game data is intentionally NOT deleted: user saves and installations remain.
