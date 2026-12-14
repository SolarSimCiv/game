; SolarSim Civ — branded Windows installer.
; Compile after :desktop:packageWindows from the repository root with:
; ISCC.exe /DSolarSimVersion=0.8.8c3 installer\SolarSimCiv.iss
; The jpackage app-image is the single source of files for both the ZIP and installer.
#define MyAppName "SolarSim Civ"
#define MyAppPublisher "Not a Glitch Studios"
#ifndef SolarSimVersion
  #define SolarSimVersion "0.8.8c3"
#endif

[Setup]
AppId={{9E2FCBAC-C5A4-46FD-99F1-F32EB10E8F41}
AppName={#MyAppName}
AppVersion={#SolarSimVersion}
AppVerName={#MyAppName} Alpha {#SolarSimVersion}
AppPublisher={#MyAppPublisher}
AppPublisherURL=https://notaglitch.net/
AppSupportURL=https://solarsim.fun/
AppUpdatesURL=https://solarsim.fun/
AppCopyright=Copyright (c) 2026 Not a Glitch Studios
DefaultDirName={autopf}\SolarSim Civ
DefaultGroupName=SolarSim Civ
DisableProgramGroupPage=no
DisableDirPage=no
AllowNoIcons=yes
UsePreviousAppDir=yes
UninstallDisplayIcon={app}\SolarSimCiv.exe
UninstallDisplayName={#MyAppName}
OutputDir=..\desktop\build\distributions
OutputBaseFilename=SolarSimCiv-Windows-Setup-x64-{#SolarSimVersion}
Compression=lzma2
SolidCompression=yes
SetupIconFile=..\desktop\build\jpackage-work\app.ico
WizardImageFile=assets\wizard-large.png
WizardSmallImageFile=assets\wizard-small.png
WizardStyle=modern
LicenseFile=SolarSimCiv-Terms.txt
PrivilegesRequired=admin
ArchitecturesAllowed=x64compatible
ArchitecturesInstallIn64BitMode=x64compatible
MinVersion=10.0
CloseApplications=yes
RestartApplications=no
ShowLanguageDialog=no
VersionInfoCompany={#MyAppPublisher}
VersionInfoDescription=SolarSim Civ Windows Installer
VersionInfoProductName={#MyAppName}
VersionInfoProductVersion=0.8.8.3
VersionInfoVersion=0.8.8.3
ChangesEnvironment=no

[Languages]
Name: "english"; MessagesFile: "compiler:Default.isl"

[Tasks]
Name: "desktopicon"; Description: "Create a desktop shortcut"; GroupDescription: "Additional shortcuts:"; Flags: unchecked

[Files]
; Includes SolarSimCiv.exe, bundled Java runtime, app jars and all Discord DLLs.
Source: "..\desktop\build\jpackage\SolarSimCiv\*"; DestDir: "{app}"; Flags: ignoreversion recursesubdirs createallsubdirs

[Icons]
Name: "{group}\SolarSim Civ"; Filename: "{app}\SolarSimCiv.exe"; WorkingDir: "{app}"
Name: "{group}\SolarSim Civ Website"; Filename: "https://solarsim.fun/"
Name: "{autodesktop}\SolarSim Civ"; Filename: "{app}\SolarSimCiv.exe"; WorkingDir: "{app}"; Tasks: desktopicon

[Run]
Filename: "{app}\SolarSimCiv.exe"; Description: "Launch SolarSim Civ"; Flags: postinstall nowait skipifsilent runasoriginaluser
