# Signs Windows files as "Not a Glitch Studios" with the self-signed code-signing certificate in the
# WINDOWS_SIGNING_PFX_BASE64 / WINDOWS_SIGNING_PFX_PASSWORD secrets (set up by the workflow's signing step).
# Self-signed: Windows still calls the publisher unverified unless the certificate is trusted, but the files
# carry the Not a Glitch Studios name and a timestamp, and any change to them breaks the signature.
# Usage: sign-windows.ps1 <file> [<file> ...]   (Inno Setup calls it with one quoted file: SignTool=nag)
param([Parameter(Mandatory = $true, ValueFromRemainingArguments = $true)][string[]]$Paths)
$ErrorActionPreference = 'Stop'

if (-not $env:SIGNTOOL -or -not $env:SIGN_PFX -or -not (Test-Path -LiteralPath $env:SIGN_PFX)) {
  Write-Warning "Windows code signing is not set up (no WINDOWS_SIGNING_PFX_BASE64 secret); leaving unsigned: $($Paths -join ', ')"
  exit 0
}
$timestampServers = @('http://timestamp.digicert.com', 'http://timestamp.sectigo.com', 'http://timestamp.globalsign.com/tsa/r6advanced1')

foreach ($path in $Paths) {
  $file = Get-Item -LiteralPath $path.Trim('"')
  if ($file.IsReadOnly) { $file.IsReadOnly = $false }   # jpackage marks its launchers read-only
  $signed = $false
  foreach ($ts in $timestampServers) {
    & $env:SIGNTOOL sign /f $env:SIGN_PFX /p $env:SIGN_PFX_PASSWORD /fd SHA256 /tr $ts /td SHA256 /d ($env:SIGN_NAME ? $env:SIGN_NAME : 'SolarSim Civ') $file.FullName
    if ($LASTEXITCODE -eq 0) { $signed = $true; break }
    Write-Warning "Signing $($file.Name) with timestamp server $ts failed; trying the next one"
    Start-Sleep -Seconds 5
  }
  if (-not $signed) { throw "Could not sign $($file.FullName)" }
  $signer = (Get-AuthenticodeSignature -LiteralPath $file.FullName).SignerCertificate
  if (-not $signer -or $signer.Subject -notmatch 'CN=Not a Glitch Studios') { throw "$($file.Name) has no Not a Glitch Studios signature after signing" }
  Write-Host "Signed $($file.Name) as $($signer.Subject)"
}
