# SolarSimServer.exe — self-contained Windows dedicated server

The Windows EXE is a console launcher that embeds the existing SolarSimServer.jar
and a minimal Windows Java 21 runtime. No external Java installation or
additional download is needed. The server itself remains written in Java;
this launcher is not a Go rewrite of the game.

On first launch it extracts its bundled Java runtime to a version-specific
directory under %LOCALAPPDATA%\SolarSimCiv\DedicatedServer, and reuses it
on later starts. Extraction happens in a temporary directory before activation.

Example commands:

    .\SolarSimServer.exe 47620 --game --name "My Galaxy" --data .\galaxy-data
    .\SolarSimServer.exe --config .\settings.yml

The current working directory is preserved: local settings.yml and relative
--data paths, saves and logs do not live inside the Java runtime cache. The
EXE forwards all arguments and standard input/output to SolarSimServer.jar,
including administrator console commands.

CI downloads the already-tested server JAR from the Linux relay job, generates
a Windows jlink runtime, bundles both as payload.zip and compiles this launcher
using Go. The payload is produced only during CI and is not checked into Git.
Windows CI also launches a dedicated galaxy and checks SSCIVR1 LIST.

The same Windows CI job also downloads SolarSimRelay.exe from the Linux Go
build and smoke-tests it directly on Windows. That relay executable is already
fully native and standalone, so bundling Java in it would be unnecessary.

The EXE is not yet Authenticode signed. Windows may show an unknown publisher
warning. On Linux and other operating systems use SolarSimServer.jar.
