# Starts the finished exe, waits for its window, and checks that it and the app it unpacks are signed.
param([switch]$Unsigned)
$ErrorActionPreference = 'Stop'
$exe = Join-Path $PSScriptRoot 'out/SolarSim People.exe'
$start = Get-Date
$null = Start-Process -FilePath $exe -PassThru
$app = $null
foreach ($i in 1..240) {
  Start-Sleep -Milliseconds 250
  $app = Get-Process 'SolarSim People' -ErrorAction SilentlyContinue | Where-Object { $_.StartTime -ge $start -and $_.MainWindowHandle -ne 0 -and $_.MainWindowTitle -eq 'SolarSim People' } | Select-Object -First 1
  if ($app) { break }
}
if (-not $app) { throw 'No window within a minute' }
Write-Host "Window after $([math]::Round(((Get-Date) - $start).TotalSeconds, 1)) s"
Start-Sleep 3
$app.Refresh()
if ($app.HasExited -or -not $app.Responding) { throw 'It stopped or hangs' }
$inner = $app.Path
$null = $app.CloseMainWindow()
if (-not $app.WaitForExit(15000)) { throw 'It did not close' }
if ($Unsigned) { return }
foreach ($file in $exe, $inner) {
  $s = Get-AuthenticodeSignature -LiteralPath $file
  if (-not $s.SignerCertificate -or $s.SignerCertificate.Subject -notmatch 'CN=Not a Glitch Studios' -or $s.Status -in 'HashMismatch', 'NotSigned') { throw "$file is not signed properly: $($s.Status)" }
  if (-not $s.TimeStamperCertificate) { throw "$file has no timestamp" }
  Write-Host "$(Split-Path $file -Leaf): $($s.SignerCertificate.Subject), $($s.Status), stamped by $($s.TimeStamperCertificate.Subject)"
}
