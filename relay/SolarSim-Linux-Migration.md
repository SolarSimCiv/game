# SolarSim Civ — Migrate the legacy Linux relay to Java

This guide is **only for an existing installation** of the original `SolarSimRelay-Linux` executable. For a clean VPS without the legacy service, use the [fresh-install guide](SolarSim-Linux-Fresh-Install.md).

**Read before running:** Migration disconnects active players. The installer expects the legacy service at `/etc/systemd/system/solarsim-relay.service` and program files under `/opt/solarsim`. Confirm both locations before making changes. The Java server uses a different management panel and does **not** import native relay credentials or active rooms.

## Automated migration (recommended)

Install prerequisites on Ubuntu/Debian:

```bash
sudo apt update
sudo apt install -y openjdk-21-jre-headless curl unzip
curl -fL https://solarsim.fun/cdn/latest/migrate-linux.sh -o migrate-linux.sh
bash migrate-linux.sh dedicated
```

Dedicated is now the default, hosting one persistent galaxy (up to 256 players) alongside the relay. Use `relay` for relay-only hosting. Configuration is stored in `/opt/solarsim-java/settings.yml`; see [server configuration](SolarSim-Server-Configuration.md). Review the downloaded script before running it. It downloads the latest release JAR and helper and asks for confirmation before invoking sudo.

## If OpenJDK 21 is unavailable in APT

If APT reports that `openjdk-21-jre-headless` has no installation candidate, install Eclipse Temurin 21 instead. On supported Ubuntu/Debian releases:

```bash
sudo apt update
sudo apt install -y curl wget gpg ca-certificates unzip
sudo mkdir -p /etc/apt/keyrings
wget -qO- https://packages.adoptium.net/artifactory/api/gpg/key/public | sudo gpg --dearmor -o /etc/apt/keyrings/adoptium.gpg
echo "deb [signed-by=/etc/apt/keyrings/adoptium.gpg] https://packages.adoptium.net/artifactory/deb $(. /etc/os-release; echo "$VERSION_CODENAME") main" | sudo tee /etc/apt/sources.list.d/adoptium.list
sudo apt update
sudo apt install -y temurin-21-jre
java -version
```

If the keyring already exists, verify it before reusing it. If the repository does not support your distribution codename or architecture, check `cat /etc/os-release` and `uname -m` and consult [Adoptium installation instructions](https://adoptium.net/installation/linux/). Do not substitute a different distribution codename blindly. For manual Java source compilation, use the JDK package `temurin-21-jdk` instead.

Once Java 21 is available, resume the automated installation or migration above.

## Manual download

```bash
curl -fL https://solarsim.fun/cdn/latest/SolarSimServer.jar -o SolarSimServer.jar
curl -fL https://solarsim.fun/cdn/latest/solarsim-install.sh -o solarsim-install.sh
```


## Replace the legacy Linux relay with the JAR

The accompanying `solarsim-install.sh` supports the documented legacy layout (`/opt/solarsim`, `/etc/systemd/system/solarsim-relay.service`). It retains the original executable and copies its directory and unit into `/var/backups/solarsim-migration`. Schedule downtime: existing relay sessions will disconnect; native relay panel credentials and live rooms are not imported into Java. Inspect `sudo systemctl cat solarsim-relay` first; custom units, drop-ins, external configuration and nonstandard paths require manual review and backup. Keep the original hostname and TCP 47620 unchanged.

Use the script and matching `SolarSimServer.jar` downloaded above. Install Java 21 and unzip (on distributions where the packages are available):

```bash
sudo apt update
sudo apt install openjdk-21-jre-headless unzip
java -version
sudo systemctl cat solarsim-relay
sudo ss -ltnp | grep -E ':47620|:47621'
```

For relay-only replacement:

```bash
sudo bash solarsim-install.sh migrate SolarSimServer.jar relay
```

Or for a dedicated galaxy (choose one, not both):

```bash
sudo bash solarsim-install.sh migrate SolarSimServer.jar dedicated
```

The replacement runs as `solarsim-java` with the same service name and TCP 47620. Its data is stored in `/opt/solarsim-java/data`. For a new dedicated game, optionally set `SOLARSIM_SERVER_PASSWORD` in `/etc/solarsim-java.env` before launch; restrict this file to root with mode 0600. Existing saved game settings may take precedence. The Java panel is local-only: remove public TCP 47621 access from cloud and host firewalls and use an SSH tunnel as described above. Do not change DNS unless the host itself changes.

Verify:

```bash
sudo systemctl status solarsim-relay
sudo journalctl -u solarsim-relay -n 100 --no-pager
sudo ss -ltnp | grep -E ':47620|:47621'
```

From another network, connect using `srv.solarsim.fun` in a matching game client and test hosting and joining. For dedicated mode, also test saving and restarting. A running service alone does not prove protocol compatibility.

If migration fails, restore the original unit and its prior enabled/running state:

```bash
sudo bash solarsim-install.sh rollback
```

The original `/opt/solarsim` directory is deliberately left intact. If it was independently modified, inspect and restore the backup at `/var/backups/solarsim-migration/legacy-opt` before restarting. Restore any prior firewall rules only if necessary and safe. Java data remains separate.

## Other installer commands and updates

Use the [Linux update script](SolarSim-Linux-Update.md) to download and verify a new release, preserve the world and settings, and restart safely:

```bash
curl -fL https://solarsim.fun/cdn/latest/update-linux.sh -o update-linux.sh
bash update-linux.sh --check
bash update-linux.sh
```

You can also update an already-downloaded JAR or uninstall the managed service:

```bash
sudo bash solarsim-install.sh update SolarSimServer.jar
sudo bash solarsim-install.sh uninstall
```

Updates preserve the service mode and back up the previous JAR and data under `/var/backups/solarsim-update.*`. If an update fails, stop the service, restore the matching JAR and data from that backup (retain a copy of the failed version's data), then restart. Uninstall removes the managed service but retains files and data; manually inspect before deleting or reinstalling. The script assumes default port 47620 and a systemd Linux host. It does not modify firewall rules, DNS, or the legacy binary. It has been syntax-checked with Bash but has not been tested against a live server; review before running as root.
