# SolarSim Civ — Linux relay and dedicated server deployment

## Choose your package

| Package | Purpose | Java required? |
|---|---|---|
| `SolarSimRelay-Linux` | Original standalone relay with installer and management panel | No |
| `SolarSimRelay.java` | Java relay for player-hosted multiplayer sessions | Yes |
| `SolarSimServer.jar` | Relay plus persistent dedicated galaxy hosting | Yes |

The original Linux executable and Java implementations have different administration panels. Do not treat them as interchangeable drop-in replacements. These instructions assume a new Ubuntu/Debian deployment with systemd and sudo access. Stop any foreground test instance before starting its service.

## 1. Original Linux relay

Upload `SolarSimRelay-Linux` to an x86-64 Linux server using SCP, SFTP or your provider's file manager. From the upload directory:

```bash
chmod +x SolarSimRelay-Linux
sudo ./SolarSimRelay-Linux install
```

The original relay installer creates and starts a service that starts automatically after reboot.

```bash
sudo systemctl status solarsim-relay
sudo journalctl -u solarsim-relay -f
```

- TCP 47620: multiplayer connections.
- TCP 47621: HTTPS management panel, protected by a password.

Retrieve the panel password:

```bash
sudo /opt/solarsim/SolarSimRelay password
```

Update by uploading the replacement executable and running its `install` command again. The original documentation states that the password is retained.

Uninstall:

```bash
sudo /opt/solarsim/SolarSimRelay uninstall
```

The original panel uses a self-signed certificate. Restrict panel access to trusted IPs or use an SSH tunnel; verify the certificate before trusting it. Do not disable certificate verification for automated administration.

## 2. Java relay

Install Java 21 and curl (on distributions offering these packages):

```bash
sudo apt update
sudo apt install -y openjdk-21-jdk-headless curl
java -version
```

If Java 21 is unavailable in your distribution's repositories, install a compatible Java 21 JDK from [Adoptium](https://adoptium.net/).

### Manual launch

```bash
mkdir -p ~/solarsim-relay
cd ~/solarsim-relay
curl -fL https://raw.githubusercontent.com/SolarSimCiv/game/merging/relay/SolarSimRelay.java -o SolarSimRelay.java
java SolarSimRelay.java 47620 --no-browser --no-upnp
```

If the repository is private, download the source through authenticated GitHub access instead. The Java relay uses source-file mode, not a prebuilt relay JAR in this example. `--no-browser` prevents automatic browser launch; `--no-upnp` disables router discovery on a VPS. The panel is localhost-only on port 47621.

### Automatic startup

Create a dedicated account (skip user creation if it already exists):

```bash
sudo useradd --system --user-group --home-dir /opt/solarsim --shell /usr/sbin/nologin solarsim
sudo mkdir -p /opt/solarsim
sudo install -m 0644 SolarSimRelay.java /opt/solarsim/SolarSimRelay.java
sudo nano /etc/systemd/system/solarsim-relay.service
```

Paste:

```ini
[Unit]
Description=SolarSim Civ Java Relay
Wants=network-online.target
After=network-online.target

[Service]
Type=simple
User=solarsim
Group=solarsim
WorkingDirectory=/opt/solarsim
ExecStart=/usr/bin/java SolarSimRelay.java 47620 --no-browser --no-upnp
Restart=on-failure
RestartSec=5

[Install]
WantedBy=multi-user.target
```

Enable and start:

```bash
sudo systemctl daemon-reload
sudo systemctl enable --now solarsim-relay
sudo systemctl status solarsim-relay
```

## 3. Dedicated server JAR

Install Java 21:

```bash
sudo apt update
sudo apt install -y openjdk-21-jre-headless
java -version
```

Download `SolarSimServer.jar` from the project's Build Relay workflow artifacts when available, or build from source with a JDK and Git installed:

```bash
git clone --branch merging https://github.com/SolarSimCiv/game.git
cd game
./gradlew :server:jar
```

The output is `server/build/libs/SolarSimServer.jar`. Building may require additional Gradle/project prerequisites. If using a downloaded JAR, substitute its actual path in the copy command below.

### Install and test

```bash
sudo useradd --system --user-group --home-dir /opt/solarsim-server --shell /usr/sbin/nologin solarsim-server
sudo mkdir -p /opt/solarsim-server/data
sudo install -m 0644 server/build/libs/SolarSimServer.jar /opt/solarsim-server/SolarSimServer.jar
sudo chown solarsim-server:solarsim-server /opt/solarsim-server/data
```

Run manually:

```bash
sudo -u solarsim-server java -Djava.awt.headless=true -Xmx1g \
  -jar /opt/solarsim-server/SolarSimServer.jar \
  47620 --no-browser --no-upnp --game \
  --name "My SolarSim Galaxy" --data /opt/solarsim-server/data
```

Without `--game`, the JAR runs as a plain relay; the dedicated game can also be started from its panel. The data directory stores the galaxy, room code and settings. The repository documents up to four players per dedicated game. `--new` creates a new galaxy even if a saved one exists; avoid it when preserving a world.

### Automatic startup

```bash
sudo nano /etc/systemd/system/solarsim-server.service
```

Paste:

```ini
[Unit]
Description=SolarSim Civ Dedicated Server
Wants=network-online.target
After=network-online.target

[Service]
Type=simple
User=solarsim-server
Group=solarsim-server
WorkingDirectory=/opt/solarsim-server
ExecStart=/usr/bin/java -Djava.awt.headless=true -Xmx1g -jar /opt/solarsim-server/SolarSimServer.jar 47620 --no-browser --no-upnp --game --name "My SolarSim Galaxy" --data /opt/solarsim-server/data
Restart=on-failure
RestartSec=5

[Install]
WantedBy=multi-user.target
```

For a password-protected game, create a root-only environment file:

```bash
sudo install -m 0600 /dev/null /etc/solarsim-server.env
sudo nano /etc/solarsim-server.env
```

Set `SOLARSIM_SERVER_PASSWORD=your-password` in that file and add `EnvironmentFile=/etc/solarsim-server.env` to the service's `[Service]` section. This avoids placing the password in command-line arguments. Omit this configuration for an open game.

```bash
sudo systemctl daemon-reload
sudo systemctl enable --now solarsim-server
sudo systemctl status solarsim-server
sudo journalctl -u solarsim-server -f
```

The 1 GB Java heap requires additional RAM for the JVM and operating system. Use a machine with more than 1 GB total RAM. Do not run multiple instances on the same port; the Java panel uses the next port above the relay port.

## 4. Firewall and networking

If using UFW:

```bash
sudo ufw allow 47620/tcp
sudo ufw status
```

Before enabling a firewall over SSH, ensure your SSH port is allowed. Also allow TCP 47620 in your cloud provider's firewall or forward it on your home router. Carrier-grade NAT may prevent inbound connections at home.

Set a DNS A record (for example, `srv.solarsim.fun` if you control that domain) to the server's public IPv4 address. Players enter the hostname or IP in SolarSim Civ's multiplayer relay settings. For a nondefault port, include `:PORT`.

The Java panel should remain localhost-only. Access it remotely through SSH:

```bash
ssh -L 47621:127.0.0.1:47621 user@srv.solarsim.fun
```

Open `http://localhost:47621` on your computer. The original native relay uses HTTPS instead. The repository notes that Java relay game traffic is not encrypted.

## 5. Service management

| Action | Command |
|---|---|
| Status | `sudo systemctl status solarsim-server` |
| Start | `sudo systemctl start solarsim-server` |
| Stop | `sudo systemctl stop solarsim-server` |
| Restart | `sudo systemctl restart solarsim-server` |
| Live logs | `sudo journalctl -u solarsim-server -f` |
| Enable at boot | `sudo systemctl enable solarsim-server` |

Use `solarsim-relay` instead for the relay service.

## 6. Update the JAR without losing the galaxy

Stop the service and back up both the data and current JAR:

```bash
sudo systemctl stop solarsim-server
sudo tar -czf "$HOME/solarsim-backup-$(date +%F-%H%M%S).tar.gz" \
  -C /opt/solarsim-server data SolarSimServer.jar
```

Upload the new JAR, then replace the old one:

```bash
sudo install -m 0644 ./SolarSimServer.jar /opt/solarsim-server/SolarSimServer.jar
sudo systemctl start solarsim-server
sudo journalctl -u solarsim-server -n 50
```

Do not delete the data directory. Verify save compatibility before major upgrades.

## References

- [SolarSim Civ merging branch](https://github.com/SolarSimCiv/game/tree/merging)
- [Original native relay cloud setup](https://github.com/SolarSimCiv/game/blob/merging/relay-go/GOOGLE_CLOUD_SETUP.md)
- [Java relay README](https://github.com/SolarSimCiv/game/blob/merging/relay/README.md)
- [Java relay service](https://github.com/SolarSimCiv/game/blob/merging/relay/solarsim-relay.service)
- [Dedicated server build configuration](https://github.com/SolarSimCiv/game/blob/merging/server/build.gradle.kts)
- [Dedicated server Dockerfile](https://github.com/SolarSimCiv/game/blob/merging/relay/Dockerfile.server)

These instructions are based on the repository configuration and documentation, not a live deployment test. No changes to the existing `srv.solarsim.fun` instance are required by this guide.

## 7. Replace the legacy Linux relay with the JAR

The accompanying `solarsim-install.sh` supports the documented legacy layout (`/opt/solarsim`, `/etc/systemd/system/solarsim-relay.service`). It retains the original executable and copies its directory and unit into `/var/backups/solarsim-migration`. Schedule downtime: existing relay sessions will disconnect; native relay panel credentials and live rooms are not imported into Java. Inspect `sudo systemctl cat solarsim-relay` first; custom units, drop-ins, external configuration and nonstandard paths require manual review and backup. Keep the original hostname and TCP 47620 unchanged.

Upload the script and matching `SolarSimServer.jar` to the Linux host. Install Java 21 and unzip (on distributions where the packages are available):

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

### Installer commands for new hosts and updates

```bash
sudo bash solarsim-install.sh install SolarSimServer.jar relay
# OR install SolarSimServer.jar dedicated
sudo bash solarsim-install.sh update SolarSimServer.jar
sudo bash solarsim-install.sh uninstall
```

Updates preserve the service mode and back up the previous JAR and data under `/var/backups/solarsim-update.*`. If an update fails, stop the service, restore the matching JAR and data from that backup (retain a copy of the failed version's data), then restart. Uninstall removes the managed service but retains files and data; manually inspect before deleting or reinstalling. The script assumes default port 47620 and a systemd Linux host. It does not modify firewall rules, DNS, or the legacy binary. It has been syntax-checked with Bash but has not been tested against a live server; review before running as root.
