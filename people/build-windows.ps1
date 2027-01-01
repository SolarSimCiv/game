# Builds people/out/People Creator.exe. Needs JDK 25 on the PATH; signs when SIGN_PFX is set up (see .github/scripts/sign-windows.ps1).
param([ValidateSet('x64', 'arm64')][string]$Arch = 'x64', [int]$Taps = 6000)
$ErrorActionPreference = 'Stop'
$here = $PSScriptRoot; $repo = Split-Path $here; $b = Join-Path $here 'build'; $out = Join-Path $here 'out'
$sign = Join-Path $repo '.github/scripts/sign-windows.ps1'
function Invoke-Tool { $exe, $rest = $args; & $exe @rest; if ($LASTEXITCODE) { throw "$exe failed with $LASTEXITCODE" } }
foreach ($d in $b, $out) { if (Test-Path $d) { Remove-Item $d -Recurse -Force } }
New-Item -ItemType Directory -Force "$b/app", "$b/test", "$b/in", "$b/shots", $out | Out-Null

# of the game, only the drawing classes that the art calls are compiled in
$src = (Get-ChildItem "$here/art", "$here/shared", "$here/desktop" -Recurse -Filter *.java).FullName
Invoke-Tool javac --release 17 -nowarn -encoding UTF-8 '-implicit:class' -d "$b/app" -sourcepath "$repo/desktop/src/main/java" $src
$extra = Get-ChildItem "$b/app/net/notaglitch/SolarSim" -Filter *.class | Where-Object Name -NotMatch '^(People(Art|Creator)|ModPeople|NamePrompt|CreatorDesktop)(\$.*)?\.class$'
if ($extra) { throw "Game classes got in: $($extra.Name -join ', ')" }
Copy-Item "$here/icons/icon*.png" "$b/app"
Invoke-Tool javac --release 17 -nowarn -encoding UTF-8 -d "$b/test" -cp "$b/app" (Get-ChildItem "$here/test" -Recurse -Filter *.java).FullName
Invoke-Tool java '-Djava.awt.headless=true' -cp "$b/test;$b/app" net.notaglitch.SolarSim.CreatorTry "$b/shots" $Taps

Invoke-Tool jar --create --file "$b/in/people.jar" --main-class net.notaglitch.SolarSim.CreatorDesktop -C "$b/app" .
Invoke-Tool jpackage --type app-image --name 'People Creator' --input "$b/in" --main-jar people.jar --main-class net.notaglitch.SolarSim.CreatorDesktop `
  --icon "$here/icons/icon.ico" --app-version 1.3.0 --vendor 'Not a Glitch Studios' --add-modules 'java.base,java.desktop' `
  --jlink-options '--strip-debug --no-header-files --no-man-pages --compress zip-0 --strip-native-commands' --java-options '-Xmx512m' --dest "$b/image"
$env:SIGN_NAME = 'People Creator'
& $sign "$b/image/People Creator/People Creator.exe" # before it is packed away
Invoke-Tool jar --create --no-manifest --file "$b/app.zip" -C "$b/image" .

$net = "$env:WINDIR\Microsoft.NET"
$csc = "$net\FrameworkArm64\v4.0.30319\csc.exe", "$net\Framework64\v4.0.30319\csc.exe" | Where-Object { Test-Path $_ } | Select-Object -First 1
$platform = if ($Arch -eq 'arm64') { 'anycpu' } else { 'x64' }
$exe = Join-Path $out 'People Creator.exe'
Invoke-Tool $csc -nologo '-target:winexe' "-platform:$platform" "-win32icon:$here\icons\icon.ico" "-resource:$b\app.zip,app.zip" '-r:System.IO.Compression.dll' '-r:System.IO.Compression.FileSystem.dll' '-r:System.Windows.Forms.dll' "-out:$exe" "$here\desktop\Single.cs"
& $sign $exe
Get-Item $exe | Select-Object Name, Length
