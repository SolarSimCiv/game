# SolarSim Civ Alpha 0.8.8c6.2 — server panel pairing

Server owners authenticate with their **Not a Glitch account** at
[solarsim.fun/server-panel](https://solarsim.fun/server-panel). They generate a
short-lived (10 minute), single-use registration code; that code is never
stored on disk. The server exchanges it over HTTPS for a unique, revocable
management token.

## Linux (systemd installer)

```sh
sudo solarsim auth
sudo solarsim update --check
sudo solarsim update
sudo solarsim status
```

The official Linux server tarball includes the portable `SolarSimServer.jar`,
`solarsim` CLI, installer and updater. Installation registers the CLI at
`/usr/local/bin/solarsim`. Updating preserves `settings.yml`, the galaxy
data directory, and saved registration, with the existing rollback backup.

The installer and updater offer to link an unlinked server when run
interactively. Choose No or type `skip` without affecting gameplay.
Run `sudo solarsim auth` to retry.

The systemd service runs as `solarsim-java`; the auth command invokes the
portable JAR as that user, avoiding a root-owned token that the server cannot
read. Registration is stored in `data/.server-panel.properties` with owner-only
permissions on POSIX systems.

## Windows, macOS, and other Java 17+ platforms

Run the same Java server as usual. To link it, from the directory containing
`settings.yml`:

```sh
java -jar SolarSimServer.jar auth
java -jar SolarSimServer.jar panel-status
```

For a custom settings file, append `--config /path/to/settings.yml`.
If running with an overridden game data directory, pass the same
`--data /path/to/data` during auth. Registration is stored in the configured
server data directory and is not shared with game clients. On Windows,
restrict the data directory to the account running the server.

**After linking a running server, restart its Java process once.** The server
then initiates its own outbound HTTPS heartbeat every six seconds. No public
admin port, inbound firewall rule, or Linux-only dependency is required.

The website checks Not a Glitch ownership before showing server information or
accepting commands. The browser never chooses an arbitrary host or port.
Supported remote game commands: start, stop, pause, resume, save, status,
players, and speed 0–6. Reset, filesystem access and arbitrary shell commands
are forbidden. Stop is **stop the hosted game and save**, not stop the Java
daemon. You can revoke a server's management credential at any time on the
website; this does not delete a world or stop the game.

## Updating

The `solarsim update` CLI uses the server-only
`https://solarsim.fun/cdn/server/latest/RELEASE` channel, downloads the
immutable release artifacts and checksum manifest, verifies every file,
backs up the existing installation and restarts the systemd service.

For a standalone Java installation on other operating systems, download the
new `SolarSimServer.jar` from the [official SolarSim CDN](https://solarsim.fun/cdn/releases/0.8.8c6.2/SolarSimServer.jar), verify its
published SHA-256 checksum, then restart the Java process after preserving
settings and world data. The `auth` subcommand works identically.
