param(
    [string]$ExePath = "dist/SolarSimServer.exe"
)

$ErrorActionPreference = "Stop"
$exe = (Resolve-Path -LiteralPath $ExePath).Path
$testRoot = Join-Path ([IO.Path]::GetTempPath()) ("solarsim-server-win-ci-" + [guid]::NewGuid().ToString("N"))
New-Item -ItemType Directory -Path $testRoot -Force | Out-Null
$server = $null
$port = 47741

try {
    # First launch also exercises embedded runtime extraction and CLI forwarding.
    $missingConfig = Join-Path $testRoot "missing.yml"
    $errorLog = Join-Path $testRoot "missing-config.stderr.txt"
    $outputLog = Join-Path $testRoot "missing-config.stdout.txt"
    $failure = Start-Process -FilePath $exe -ArgumentList @("--config", $missingConfig) -Wait -PassThru -NoNewWindow -RedirectStandardError $errorLog -RedirectStandardOutput $outputLog
    $logText = (Get-Content $errorLog -Raw) + (Get-Content $outputLog -Raw)
    if ($failure.ExitCode -eq 0 -or !$logText.Contains("Configuration file not found")) {
        throw "EXE did not start Java and reject the nonexistent settings file as expected (exit $($failure.ExitCode)): $logText"
    }
    Write-Output "Verified self-contained runtime extraction and Java server entry point."

    # Second launch verifies cached runtime and actual SSCIVR1 LIST protocol.
    $dataPath = Join-Path $testRoot "data"
    $stdout = Join-Path $testRoot "server.stdout.txt"
    $stderr = Join-Path $testRoot "server.stderr.txt"
    $server = Start-Process -FilePath $exe -ArgumentList @("$port", "--no-browser", "--no-upnp", "--public-relay", "--game", "--name", "CIGalaxy", "--data", $dataPath) -PassThru -NoNewWindow -RedirectStandardOutput $stdout -RedirectStandardError $stderr
    $ready = $false
    for ($i = 0; $i -lt 120; $i++) {
        $client = $null
        $reader = $null
        try {
            $client = [System.Net.Sockets.TcpClient]::new()
            $client.ReceiveTimeout = 1500
            $client.SendTimeout = 1500
            $client.Connect("127.0.0.1", $port)
            $stream = $client.GetStream()
            $bytes = [Text.Encoding]::UTF8.GetBytes("SSCIVR1 LIST" + [char]10)
            $stream.Write($bytes, 0, $bytes.Length)
            $reader = [IO.StreamReader]::new($stream, [Text.Encoding]::UTF8)
            for ($j = 0; $j -lt 100; $j++) {
                $line = $reader.ReadLine()
                if ($null -eq $line -or $line -eq "END") { break }
                if ($line.Contains("|CIGalaxy|")) { $ready = $true; break }
            }
        } catch {
            # Server may still be starting its relay or game.
        } finally {
            if ($reader) { $reader.Dispose() }
            if ($client) { $client.Dispose() }
        }
        if ($ready) { break }
        if ($server.HasExited) {
            throw ("EXE stopped before listing a galaxy, exit $($server.ExitCode): " + (Get-Content $stdout -Raw) + (Get-Content $stderr -Raw))
        }
        Start-Sleep -Milliseconds 500
    }
    if (!$ready) {
        throw ("EXE did not list the dedicated CI galaxy: " + (Get-Content $stdout -Raw) + (Get-Content $stderr -Raw))
    }
    Write-Output "Verified SolarSimServer.exe dedicated game and SSCIVR1 LIST discovery."
} finally {
    if ($server -and !$server.HasExited) {
        & taskkill.exe /PID $server.Id /T /F 2>$null | Out-Null
    }
    if (Test-Path -LiteralPath $testRoot) {
        Remove-Item -LiteralPath $testRoot -Recurse -Force -ErrorAction SilentlyContinue
    }
}
