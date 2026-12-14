# SolarSim Civ — Linux fresh installation

This guide is for a **new Linux host with no existing SolarSim relay**. To replace a previously installed native Linux relay, use [the migration guide](SolarSim-Linux-Migration.md) instead.

Java is the default for all current SolarSim Civ versions. Install Java 21 and choose relay-only or dedicated galaxy hosting. These instructions assume Ubuntu/Debian with systemd and sudo access.

## Automated installation (recommended)

Install prerequisites on Ubuntu/Debian:

```bash
sudo apt update
sudo apt install -y openjdk-21-jre-headless curl unzip
curl -fL https://solarsim.fun/cdn/latest/install-linux.sh -o install-linux.sh
bash install-linux.sh dedicated
```

Dedicated hosting is now the default: one persistent galaxy (up to 256 players) **and** the co-op relay. Use `relay` instead of `dedicated` only for relay-only mode. Review the downloaded script before running it. It downloads the latest release JAR and helper and asks for confirmation before invoking sudo.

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


## 1. Recommended installation (Java JAR)

Use the files downloaded above.

```bash
sudo apt update
sudo apt install -y openjdk-21-jre-headless unzip
java -version
sudo bash solarsim-install.sh install SolarSimServer.jar dedicated
```

For relay-only hosting, use `relay` instead of `dedicated`. The installer creates `/opt/solarsim-java/settings.yml`; edit that file to configure the name, port, player limit (1–256), password, empty-world pause, and autosave interval. See [server configuration](SolarSim-Server-Configuration.md). Choose one mode, not both. The installer creates the `solarsim-relay` systemd service and stores data under `/opt/solarsim-java/data`.

```bash
sudo systemctl status solarsim-relay
sudo journalctl -u solarsim-relay -f
```

For installer-managed deployments, use the [Linux update script](SolarSim-Linux-Update.md) to download, checksum-verify, back up, and update automatically:

```bash
curl -fL https://solarsim.fun/cdn/latest/update-linux.sh -o update-linux.sh
bash update-linux.sh --check
bash update-linux.sh
```

Alternatively, update a manually downloaded JAR with `sudo bash solarsim-install.sh update SolarSimServer.jar`. Both methods preserve data and make backups. Uninstall with `sudo bash solarsim-install.sh uninstall`, which retains the JAR and data.

The following sections describe alternative manual Java installations. Do not run them alongside the installer-managed service on the same port.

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
curl -fL https://raw.githubusercontent.com/SolarSimCiv/game/android/relay/SolarSimRelay.java -o SolarSimRelay.java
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

Use the latest release JAR downloaded above, or optionally build from source with a JDK and Git installed:

```bash
git clone --branch android https://github.com/SolarSimCiv/game.git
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

Open `http://localhost:47621` on your computer. The repository notes that Java relay game traffic is not encrypted.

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

- [SolarSim Civ Android branch](https://github.com/SolarSimCiv/game/tree/android)
- [Java relay README](https://github.com/SolarSimCiv/game/blob/android/relay/README.md)
- [Java relay service](https://github.com/SolarSimCiv/game/blob/android/relay/solarsim-relay.service)
- [Dedicated server build configuration](https://github.com/SolarSimCiv/game/blob/android/server/build.gradle.kts)
- [Dedicated server Dockerfile](https://github.com/SolarSimCiv/game/blob/android/relay/Dockerfile.server)

These instructions are based on the repository configuration and documentation, not a live deployment test. No changes to the existing `srv.solarsim.fun` instance are required by this guide.

