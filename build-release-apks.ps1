param([switch]$SkipBuild)

$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest
$project = Split-Path -Parent $MyInvocation.MyCommand.Path
Set-Location -LiteralPath $project

# The Android Studio "combined" variant is the single entry point for every
# distribution, both Release and Debug. Gradle collects all APKs automatically.
if (-not $SkipBuild) {
    & (Join-Path $project 'gradlew.bat') ':app:assembleCombined' '--no-daemon' '--max-workers=1' '--console=plain'
    if ($LASTEXITCODE -ne 0) { throw "Combined APK build failed (exit $LASTEXITCODE)." }
}

$folder = Join-Path $project 'dist\combined'
if (-not (Test-Path -LiteralPath $folder)) {
    throw "No combined APKs found in $folder. Run the script without -SkipBuild first."
}
$expectedCount = if (Test-Path -LiteralPath (Join-Path $project 'xr-native')) { 6 } else { 4 }
$apks = @(Get-ChildItem -LiteralPath $folder -Filter 'SolarSimCiv-v*.apk' -File |
    Sort-Object Name)
if ($apks.Count -lt $expectedCount) {
    throw "Expected at least $expectedCount APKs in $folder; found $($apks.Count)."
}
Write-Host "Combined APKs in $folder"
$apks | ForEach-Object { Write-Host ("  {0} ({1:N2} MiB)" -f $_.Name, ($_.Length / 1MB)) }
Write-Host "Release variants require configured release signing; Debug variants use Android's debug signing."
