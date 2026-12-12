param(
    [switch]$SkipBuild
)
$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest

$project = Split-Path -Parent $MyInvocation.MyCommand.Path
Set-Location -LiteralPath $project
$isXr = Test-Path -LiteralPath (Join-Path $project 'xr-native')

# Variant-to-release naming is deliberately explicit, including the unsuffixed
# normal Android standalone and the three OVR distributions.
$variants = if ($isXr) {
    @(
        @{ Flavor='standalone'; Suffix='-OVR' },
        @{ Flavor='androidXr'; Suffix='-OVR-gplay' },
        @{ Flavor='quest'; Suffix='-OVR-meta' }
    )
} else {
    @(
        @{ Flavor='standalone'; Suffix='' },
        @{ Flavor='play'; Suffix='-gplay' }
    )
}

if (-not $SkipBuild) {
    & (Join-Path $project 'gradlew.bat') 'assembleAllRelease' '--no-daemon' '--console=plain'
    if ($LASTEXITCODE -ne 0) { throw "Gradle build failed (exit $LASTEXITCODE)." }
}

# Use Android's signature verifier, not the APK's filename, to determine
# whether the final copied file is installable.
$sdk = if ($env:ANDROID_HOME) { $env:ANDROID_HOME } elseif ($env:ANDROID_SDK_ROOT) { $env:ANDROID_SDK_ROOT } else { 'E:\Android\SDK' }
$signer = Get-ChildItem -LiteralPath (Join-Path $sdk 'build-tools') -Filter 'apksigner.bat' -Recurse -File -ErrorAction SilentlyContinue |
    Sort-Object { [version]$_.Directory.Name } -Descending | Select-Object -First 1

function Test-SignedApk([string]$apk) {
    if (-not $signer) { return $false }
    # Java may print harmless native-access warnings on stderr; only exit status matters.
    $previousPreference = $ErrorActionPreference
    try {
        $ErrorActionPreference = 'Continue'
        $null = & $signer.FullName verify $apk 2>$null
        return ($LASTEXITCODE -eq 0)
    } finally { $ErrorActionPreference = $previousPreference }
}

function Read-ApkVersion([string]$apk) {
    $aapt = Get-ChildItem -LiteralPath (Join-Path $sdk 'build-tools') -Filter 'aapt.exe' -Recurse -File -ErrorAction SilentlyContinue |
        Sort-Object { [version]$_.Directory.Name } -Descending | Select-Object -First 1
    if (-not $aapt) { return $null }
    $badging = (& $aapt.FullName dump badging $apk 2>$null | Select-Object -First 2) -join ' '
    if ($badging -match "versionCode='(\d+)'.*versionName='([^']+)'") {
        return @{ Code = $Matches[1]; Version = ($Matches[2] -split '-')[0] }
    }
    return $null
}

foreach ($variant in $variants) {
    $flavor = $variant.Flavor
    $folder = Join-Path $project "app\build\outputs\apk\$flavor\release"
    $metadataPath = Join-Path $folder 'output-metadata.json'
    if (-not (Test-Path -LiteralPath $metadataPath)) { throw "Missing Gradle metadata: $metadataPath" }

    $metadata = Get-Content -LiteralPath $metadataPath -Raw | ConvertFrom-Json
    foreach ($entry in $metadata.elements) {
        $version = ([string]$entry.versionName -split '-')[0]
        $code = [string]$entry.versionCode
        if ($version -notmatch '^\d+\.\d+\.\d+$' -or $code -notmatch '^\d+$') {
            throw "Invalid version name or code in $metadataPath"
        }

        # Gradle's normal output plus Android Studio's alternate
        # app/<flavor>/release/<name>.apk export location.
        $expected = Join-Path $folder $entry.outputFile
        $signedNames = @(
            (Join-Path $folder "app-$flavor-release.apk"),
            (Join-Path $project "app\$flavor\release\app-$flavor-release.apk")
        )
        $source = $null
        foreach ($candidate in $signedNames) {
            if (-not (Test-Path -LiteralPath $candidate)) { continue }
            if (-not (Test-SignedApk $candidate)) { continue }
            $actual = Read-ApkVersion $candidate
            if ($actual -and $actual.Code -eq $code -and $actual.Version -eq $version) {
                $source = $candidate
                break
            }
            Write-Warning "Skipping signed $flavor APK because its version differs from current Gradle metadata: $candidate"
        }
        if (-not $source) {
            if (-not (Test-Path -LiteralPath $expected)) { throw "Missing APK: $expected" }
            $source = $expected
        }

        $destDir = Join-Path $project "dist\$flavor"
        New-Item -ItemType Directory -Force -Path $destDir | Out-Null
        $name = "SolarSimCiv-v$version-$code$($variant.Suffix).apk"
        $destination = Join-Path $destDir $name
        $signed = Test-SignedApk $source
        if ((Test-Path -LiteralPath $destination) -and -not $signed -and (Test-SignedApk $destination)) {
            Write-Warning "Keeping previously signed $destination; unsigned rebuild will not overwrite it."
            continue
        }
        Copy-Item -LiteralPath $source -Destination $destination -Force
        $status = if ($signed) { 'SIGNED (verified)' } else { 'UNSIGNED' }
        Write-Host ("{0}: {1} ({2:N2} MiB, {3})" -f $flavor,$destination,
            ((Get-Item -LiteralPath $destination).Length / 1MB),$status)
        if (-not $signed) { Write-Warning "$name is unsigned and cannot be installed until signed." }
    }
}
