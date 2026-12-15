<#
Regenerate the Windows launcher's bio-world art with the game's own
BodyRenderer instead of maintaining a separately illustrated planet.
Run from any directory on a Windows development machine with JDK 25 installed.
#>
[CmdletBinding()]
param([switch]$SkipCompile)

$ErrorActionPreference = "Stop"
$repo = (Resolve-Path (Join-Path $PSScriptRoot "..")).Path
Push-Location $repo
try {
    if (-not $SkipCompile) {
        & (Join-Path $repo "gradlew.bat") ":desktop:classes" "--console=plain"
        if ($LASTEXITCODE -ne 0) { throw "Desktop game build failed." }
    }

    $classes = Join-Path $repo "desktop\build\classes\java\main"
    $resources = Join-Path $repo "desktop\build\resources\main"
    $result = Join-Path $repo "launcher\src\main\resources\launcher-bio-world.png"
    & java -cp "$classes;$resources" "net.notaglitch.SolarSim.LauncherPlanetAsset" $result
    if ($LASTEXITCODE -ne 0) { throw "Launcher planet render failed." }
    if (-not (Test-Path $result) -or (Get-Item $result).Length -lt 8192) {
        throw "Planet image missing or unexpectedly small."
    }
    Write-Host "Game-generated launcher planet: $result"
}
finally { Pop-Location }
