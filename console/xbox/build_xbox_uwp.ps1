param(
    [string]$Arch = "x64"
)
$ErrorActionPreference = "Stop"

$Root = (Resolve-Path (Join-Path $PSScriptRoot "..\..")).Path
$SrcC = Join-Path $Root "console\build\generated\teavm\c"
$HalInc = Join-Path $Root "console\hal\include"
$HalSrc = Join-Path $Root "console\hal\src"
$HalThird = Join-Path $Root "console\hal\third_party"
$XboxDir = Join-Path $Root "console\xbox"
$XboxSrc = Join-Path $XboxDir "src"
$AppAssets = Join-Path $Root "app\src\main\assets"
$Out = Join-Path $Root "console\build\xbox"
$Stage = Join-Path $Out "stage"
$Dist = Join-Path $Root "dist\xbox"

if (!(Test-Path "$SrcC\all.c")) {
    throw "TeaVM C output missing at $SrcC\all.c — run :console:overlayTeaVmRuntime first"
}

New-Item -ItemType Directory -Force -Path $Out, $Stage, "$Stage\Assets", "$Stage\assets", $Dist | Out-Null

# Locate VS2022 via vswhere.exe
$vswhere = "${env:ProgramFiles(x86)}\Microsoft Visual Studio\Installer\vswhere.exe"
if (!(Test-Path $vswhere)) { throw "vswhere.exe not found" }
$vsPath = & $vswhere -latest -products * -requires Microsoft.VisualStudio.Component.VC.Tools.x86.x64 -property installationPath
if (!$vsPath) { throw "Visual Studio C++ build tools not found" }
$vcvars = Join-Path $vsPath "VC\Auxiliary\Build\vcvars64.bat"
if (!(Test-Path $vcvars)) { throw "vcvars64.bat not found at $vcvars" }

# Locate latest Windows 10/11 SDK tools (fxc, makepri, makeappx, signtool)
$kitsBin = "${env:ProgramFiles(x86)}\Windows Kits\10\bin"
$sdkVer = Get-ChildItem $kitsBin -Directory | Where-Object { $_.Name -match '^10\.0\.' } | Sort-Object Name | Select-Object -Last 1
if (!$sdkVer) { throw "Windows 10/11 SDK not found under $kitsBin" }
$sdkTools = Join-Path $sdkVer.FullName "x64"
$fxc = Join-Path $sdkTools "fxc.exe"
$makepri = Join-Path $sdkTools "makepri.exe"
$makeappx = Join-Path $sdkTools "makeappx.exe"
$signtool = Join-Path $sdkTools "signtool.exe"
Write-Host "[Xbox UWP] VS: $vsPath | SDK: $($sdkVer.Name)"

# Compile HLSL shaders into C byte-array header (xbox_shaders.h)
$hlsl = Join-Path $XboxDir "shaders.hlsl"
$hdr = Join-Path $Out "xbox_shaders.h"
& $fxc /nologo /T vs_4_0 /E VSMain /Vn g_vs_main /Fh "$Out\vs_main.h" $hlsl
if ($LASTEXITCODE) { exit $LASTEXITCODE }
& $fxc /nologo /T ps_4_0 /E PSFlat /Vn g_ps_flat /Fh "$Out\ps_flat.h" $hlsl
if ($LASTEXITCODE) { exit $LASTEXITCODE }
& $fxc /nologo /T ps_4_0 /E PSTex /Vn g_ps_tex /Fh "$Out\ps_tex.h" $hlsl
if ($LASTEXITCODE) { exit $LASTEXITCODE }
& $fxc /nologo /T ps_4_0 /E PSFont /Vn g_ps_font /Fh "$Out\ps_font.h" $hlsl
if ($LASTEXITCODE) { exit $LASTEXITCODE }
@"
#pragma once
#include "vs_main.h"
#include "ps_flat.h"
#include "ps_tex.h"
#include "ps_font.h"
"@ | Set-Content -Path $hdr -Encoding ascii

# Build batch script executed inside vcvars64 environment
$bat = Join-Path $Out "compile_uwp.bat"
$allC = Join-Path $SrcC "all.c"
$vorbisC = Join-Path $HalThird "stb_vorbis.c"
$sdkLibUwp = "${env:ProgramFiles(x86)}\Windows Kits\10\Lib\$($sdkVer.Name)\um\x64"
$unionWinmd = "${env:ProgramFiles(x86)}\Windows Kits\10\UnionMetadata\$($sdkVer.Name)\Windows.winmd"
$vcWinmd = Join-Path $vsPath "VC\Tools\MSVC"
$msvcVer = (Get-ChildItem $vcWinmd -Directory | Sort-Object Name | Select-Object -Last 1).Name
$platformWinmd = Join-Path $vsPath "VC\Tools\MSVC\$msvcVer\lib\x86\store\references\platform.winmd"

@"
@echo off
setlocal enabledelayedexpansion
call "$vcvars"
if errorlevel 1 exit /b 1
cd /d "$Out"

set CINC=/I"$HalInc" /I"$Out"
set CDEFS=/DWINAPI_FAMILY=WINAPI_FAMILY_APP /D_CRT_SECURE_NO_WARNINGS /D_WINSOCK_DEPRECATED_NO_WARNINGS /DWIN32_LEAN_AND_MEAN /DNOMINMAX /DUNICODE /D_UNICODE

echo [Xbox UWP] Compiling TeaVM C (main renamed to teavm_main_entry)...
cl /nologo /c /O2 /MD /W0 /TC /std:c11 /Dmain=teavm_main_entry %CDEFS% %CINC% /FI"$HalInc\hb_hal.h" "$allC" /Fo"$Out\all.obj"
if errorlevel 1 exit /b 1

echo [Xbox UWP] Compiling shared HAL + stb_vorbis...
for %%f in (hb_input_queue.c hb_path.c hb_grad.c hb_draw.c hb_soft.c hb_font_stb.c hb_png_stb.c hb_http.c hb_gzip.c hb_modpow.c hb_sock.c) do (
    cl /nologo /c /O2 /MD /W2 /TC %CDEFS% %CINC% "$HalSrc\%%f" /Fo"$Out\%%~nf.obj"
    if errorlevel 1 exit /b 1
)
cl /nologo /c /O2 /MD /W0 /TC %CDEFS% /DSTB_VORBIS_NO_PUSHDATA_API "$vorbisC" /Fo"$Out\stb_vorbis.obj"
if errorlevel 1 exit /b 1

echo [Xbox UWP] Compiling Xbox UWP C++/CX (/ZW)...
for %%f in (xbox_platform.cpp xbox_gfx.cpp xbox_input.cpp xbox_audio.cpp xbox_http.cpp) do (
    cl /nologo /c /O2 /MD /EHsc /ZW /std:c++17 /W2 %CDEFS% %CINC% /FU"$platformWinmd" /FU"$unionWinmd" "$XboxSrc\%%f" /Fo"$Out\%%~nf.obj"
    if errorlevel 1 exit /b 1
)

echo [Xbox UWP] Linking SolarSimCiv.exe (UWP /APPCONTAINER)...
link /nologo /SUBSYSTEM:WINDOWS /APPCONTAINER /MACHINE:X64 /OUT:"$Stage\SolarSimCiv.exe" ^
    "$Out\all.obj" ^
    "$Out\hb_input_queue.obj" "$Out\hb_path.obj" "$Out\hb_grad.obj" "$Out\hb_draw.obj" "$Out\hb_soft.obj" "$Out\hb_font_stb.obj" "$Out\hb_png_stb.obj" "$Out\hb_http.obj" "$Out\hb_gzip.obj" "$Out\hb_modpow.obj" "$Out\hb_sock.obj" "$Out\stb_vorbis.obj" ^
    "$Out\xbox_platform.obj" "$Out\xbox_gfx.obj" "$Out\xbox_input.obj" "$Out\xbox_audio.obj" "$Out\xbox_http.obj" ^
    /LIBPATH:"$vsPath\VC\Tools\MSVC\$msvcVer\lib\x64\store" ^
    /LIBPATH:"$sdkLibUwp" ^
    vccorlib.lib WindowsApp.lib d3d11.lib dxgi.lib xaudio2.lib ws2_32.lib bcrypt.lib vcruntime.lib msvcrt.lib ucrt.lib
if errorlevel 1 exit /b 1
"@ -replace "`r?`n", "`r`n" | Set-Content -Path $bat -Encoding ascii

& $env:ComSpec /d /c $bat
if ($LASTEXITCODE) { exit $LASTEXITCODE }

# Generate UWP tiles & copy game assets
python (Join-Path $XboxDir "make_uwp_assets.py") "$Stage\Assets"
if ($LASTEXITCODE) { exit $LASTEXITCODE }

foreach ($rel in @("fonts", "prompts\xbox", "prompts\key")) {
    $src = Join-Path $AppAssets $rel
    if (Test-Path $src) {
        $dst = Join-Path "$Stage\assets" $rel
        New-Item -ItemType Directory -Force -Path $dst | Out-Null
        Copy-Item -Path "$src\*" -Destination $dst -Recurse -Force
    }
}
Copy-Item "$AppAssets\trader_lines.txt" "$Stage\assets\trader_lines.txt" -Force -ErrorAction SilentlyContinue
Copy-Item "$AppAssets\tech_icons.txt" "$Stage\assets\tech_icons.txt" -Force -ErrorAction SilentlyContinue
Get-ChildItem $AppAssets -Filter "*.ogg" | ForEach-Object { Copy-Item $_.FullName "$Stage\assets\$($_.Name)" -Force }

# Resolve signing certificate BEFORE writing AppxManifest.xml so Publisher matches exactly
$cer = Join-Path $Dist "SolarSimCiv-DevCert.cer"
$publisher = "CN=Not a Glitch Studios"
$signPfxPath = $null
$signPfxPass = $null
if ($env:SIGN_PFX -and (Test-Path $env:SIGN_PFX)) {
    $signPfxPath = $env:SIGN_PFX
    $signPfxPass = $env:SIGN_PFX_PASSWORD
    $ciCert = [System.Security.Cryptography.X509Certificates.X509Certificate2]::new($signPfxPath, $signPfxPass)
    $publisher = $ciCert.Subject
    [IO.File]::WriteAllBytes($cer, $ciCert.Export([System.Security.Cryptography.X509Certificates.X509ContentType]::Cert))
    Write-Host "[Xbox UWP] Using provided PFX (Publisher: $publisher)"
} else {
    $signPfxPath = Join-Path $Out "SolarSimCiv-DevCert.pfx"
    $signPfxPass = "solarsim-dev"
    $cert = Get-ChildItem Cert:\CurrentUser\My | Where-Object { $_.Subject -eq $publisher -and $_.HasPrivateKey } | Sort-Object NotAfter | Select-Object -Last 1
    if (!$cert) {
        $cert = New-SelfSignedCertificate -Type Custom -Subject $publisher -KeyUsage DigitalSignature `
            -FriendlyName "SolarSimCiv Xbox Dev Mode" -CertStoreLocation "Cert:\CurrentUser\My" `
            -TextExtension @("2.5.29.37={text}1.3.6.1.5.5.7.3.3", "2.5.29.19={text}")
    }
    $pw = ConvertTo-SecureString -String $signPfxPass -Force -AsPlainText
    Export-PfxCertificate -Cert $cert -FilePath $signPfxPath -Password $pw | Out-Null
    Export-Certificate -Cert $cert -FilePath $cer | Out-Null
}
$publisherXml = [System.Security.SecurityElement]::Escape($publisher)

# Windows only installs a package over an older one if its number is higher: 0.8.8c8.5 becomes 0.8.8.805
$appGradle = Get-Content (Join-Path $Root "app\build.gradle.kts") -Raw
if ($appGradle -notmatch 'versionName\s*=\s*"(\d+\.\d+\.\d+)(?:c(\d+)(?:\.(\d+))?)?"') { throw "No version like 0.9.0 or 0.8.8c8.5 in app\build.gradle.kts" }
$packageVersion = "$($Matches[1]).$([int]$Matches[2] * 100 + [int]$Matches[3])"
Write-Host "Package version $packageVersion"

# Write AppxManifest.xml targeting BOTH Xbox One/Series (Windows.Xbox) and Windows 11 desktop preview (Windows.Desktop)
$manifest = @"
<?xml version="1.0" encoding="utf-8"?>
<Package
  xmlns="http://schemas.microsoft.com/appx/manifest/foundation/windows10"
  xmlns:mp="http://schemas.microsoft.com/appx/2014/phone/manifest"
  xmlns:uap="http://schemas.microsoft.com/appx/manifest/uap/windows10"
  IgnorableNamespaces="uap mp">
  <Identity Name="NotAGlitchStudios.SolarSimCiv" Publisher="$publisherXml" Version="$packageVersion" ProcessorArchitecture="x64" />
  <Properties>
    <DisplayName>SolarSimCiv</DisplayName>
    <PublisherDisplayName>Not a Glitch Studios</PublisherDisplayName>
    <Logo>Assets\StoreLogo.png</Logo>
  </Properties>
  <Dependencies>
    <TargetDeviceFamily Name="Windows.Xbox" MinVersion="10.0.19041.0" MaxVersionTested="10.0.26100.0" />
    <TargetDeviceFamily Name="Windows.Desktop" MinVersion="10.0.19041.0" MaxVersionTested="10.0.26100.0" />
    <PackageDependency Name="Microsoft.VCLibs.140.00" MinVersion="14.0.30704.0" Publisher="CN=Microsoft Corporation, O=Microsoft Corporation, L=Redmond, S=Washington, C=US" />
  </Dependencies>
  <Resources>
    <Resource Language="en-US" />
  </Resources>
  <Applications>
    <Application Id="SolarSimCiv" Executable="SolarSimCiv.exe" EntryPoint="SolarSimCiv.App">
      <uap:VisualElements
        DisplayName="SolarSimCiv"
        Description="Solar system civilization simulator (Windows &amp; Xbox UWP)"
        BackgroundColor="#080C18"
        Square150x150Logo="Assets\Square150x150Logo.png"
        Square44x44Logo="Assets\Square44x44Logo.png">
        <uap:DefaultTile Wide310x150Logo="Assets\Wide310x150Logo.png" />
        <uap:SplashScreen Image="Assets\SplashScreen.png" BackgroundColor="#080C18" />
      </uap:VisualElements>
    </Application>
  </Applications>
  <Capabilities>
    <Capability Name="internetClient" />
    <Capability Name="privateNetworkClientServer" />
  </Capabilities>
</Package>
"@
$manifest | Set-Content -Path "$Stage\AppxManifest.xml" -Encoding utf8

# Generate resources.pri
$priconfig = Join-Path $Out "priconfig.xml"
& $makepri createconfig /cf $priconfig /dq en-US /o | Out-Null
& $makepri new /pr $Stage /cf $priconfig /of "$Stage\resources.pri" /o | Out-Null
if ($LASTEXITCODE) { exit $LASTEXITCODE }

# Pack MSIX
$msix = Join-Path $Dist "SolarSimCiv-Windows-Xbox-UWP-x64.msix"
if (Test-Path $msix) { Remove-Item $msix -Force }
& $makeappx pack /d $Stage /p $msix /o
if ($LASTEXITCODE) { exit $LASTEXITCODE }

# Sign MSIX with resolved certificate
& $signtool sign /fd SHA256 /f $signPfxPath /p $signPfxPass $msix
if ($LASTEXITCODE) { exit $LASTEXITCODE }

$sig = Get-AuthenticodeSignature $msix
Write-Host "[Xbox UWP] Signature status: $($sig.Status) | Signer: $($sig.SignerCertificate.Subject) | Thumbprint: $($sig.SignerCertificate.Thumbprint)"
if (!$sig.SignerCertificate) { throw "MSIX is missing a digital signature!" }
Get-Item $msix | Select-Object Name, Length
