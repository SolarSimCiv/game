# SolarSim Civ dedicated-server panel — Alpha 0.8.8c6.2

The server panel at https://solarsim.fun/server-panel lets the owner of a dedicated SolarSim Civ server manage its running game through their **Not a Glitch account**. Registration is optional. The server runs normally without an account link.

## Linux CLI

The official installer and verified updater install these commands system-wide:

```bash
sudo solarsim auth
sudo solarsim update --check
sudo solarsim update
solarsim status
```

`solarsim auth` runs the Java server's registration routine as the `solarsim-java` service account, so its credential file is accessible only to the running server. A successful link requires a service restart; the CLI asks before restarting. Re-running `solarsim auth` is the supported retry/re-link command.

`solarsim update` reuses the SHA-256-verified Linux updater and managed installation, checks the **server** release channel, backs up the existing installation, preserves configuration and worlds, and rolls back when service startup fails. If the JAR is already current but CLI tools are missing, it can install the verified CLI alone, without restarting the game. Interactive updates offer account registration when unlinked; the `--yes` option never pauses for account input.

For an existing installation without the global CLI, bootstrap once using the versioned updater from https://solarsim.fun/cdn/server/latest/update-linux.sh. The Linux distribution includes `solarsim`, `update-linux.sh`, `solarsim-install.sh`, `auto-update-on-start.sh`, and `install-linux.sh`.

## Register a server

1. Sign into https://solarsim.fun/server-panel using Not a Glitch OAuth.
2. Generate a registration code (valid for 10 minutes, single use).
3. On Linux run `sudo solarsim auth`, enter the code, and restart when prompted.
4. On other systems use `java -jar SolarSimServer.jar auth --config /path/to/settings.yml` and restart the server.
5. Your server appears in the panel after the next outbound heartbeat. Its registration persists across updates.

The server's private credential is stored in its configured data directory as `.server-panel.properties`, separate from `settings.yml`. Do not publish or copy this file to a different server. Unlink on the website to revoke its credential.

## What can be controlled

The page shows connectivity, player count, game mode, capacity and reported version. Its remote game command allowlist is `status`, `players`, `pause`, `resume`, `save`, and `speed 0` through `speed 6`. No arbitrary console, filesystem, or shell execution is available from the website.

The Java dedicated server makes outbound HTTPS requests; the website does not open connections to its IP or admin port. Keep the existing local-only management port private. Remote administration works only while the dedicated server is online.

## Security and recovery

OAuth controls the browser account. The site issues a high-entropy, single-use registration code, exchanges it for a per-server random credential, and stores only a hash of that credential. The owner can revoke it through the website. Registration codes expire; generate a fresh one if the flow times out. Offline servers remain playable and save their galaxies normally.
