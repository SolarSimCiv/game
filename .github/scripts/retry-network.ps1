if ($args.Count -eq 0) { throw "A command is required" }
$Command = $args[0]
$Arguments = @($args | Select-Object -Skip 1)
$ErrorActionPreference = 'Continue'
$PSNativeCommandUseErrorActionPreference = $false
$delays = @(30,60,120)
for ($attempt=0; $attempt -le $delays.Count; $attempt++) {
    $log = [IO.Path]::GetTempFileName()
    try {
        $global:LASTEXITCODE = 1
        & $Command @Arguments 2>&1 | Tee-Object -FilePath $log | ForEach-Object { Write-Host $_ }
        $code = $global:LASTEXITCODE
        if ($code -eq 0) { exit 0 }
        $output = Get-Content $log -Raw
        $transient = $output -match '(?i)(status code (429|500|502|503|504)\b|HTTP[^\r\n]{0,20}\b(429|500|502|503|504)\b|Too Many Requests|Connection reset|Connection timed out|Read timed out|Temporary failure in name resolution|Could not resolve host|TLS handshake timeout|i/o timeout|unexpected EOF|network is unreachable|connection refused)'
        $permanent = $output -match '(?im)(^.*\.java:\d+: error:|^.*\.kt:\d+:.*error:|^.*\btests? completed, \d+ failed|^.*\bThere were failing tests|^.*\bCMake Error|^.*\bKeystore was tampered|^.*\bpassword was incorrect)'
        if (!$transient -or $permanent -or $attempt -eq $delays.Count) { exit $code }
        Write-Host "::warning::Transient network failure; retrying in $($delays[$attempt]) seconds"
        Start-Sleep -Seconds $delays[$attempt]
    } finally { Remove-Item $log -ErrorAction SilentlyContinue }
}
