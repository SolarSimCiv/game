param(
    [Parameter(Mandatory = $true)]
    [string]$WiiIp,
    [string]$DolPath = (Join-Path $PSScriptRoot "..\..\dist\wii\apps\solarsimciv\boot.dol")
)
$wiiload = "C:\devkitPro\tools\bin\wiiload.exe"
if (!(Test-Path $wiiload)) { throw "wiiload.exe not found at $wiiload" }
if (!(Test-Path $DolPath)) { throw "boot.dol not found at $DolPath (build Wii target first)" }
$env:WIILOAD = "tcp:$WiiIp"
Write-Host "Sending $DolPath to Wii at $WiiIp..."
& $wiiload $DolPath
