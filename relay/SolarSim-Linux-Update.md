# Update the SolarSim Civ Java server on Linux

For the **installer-managed** solarsim-relay.service installation under
/opt/solarsim-java/, use the [update-linux.sh](update-linux.sh) script.
This works for a dedicated game + relay and for relay-only installs.

## Update to the latest CDN release

Download and review the script first:

~~~bash
curl -fL https://solarsim.fun/cdn/latest/update-linux.sh -o update-linux.sh
less update-linux.sh
bash update-linux.sh --check
bash update-linux.sh --dry-run
bash update-linux.sh
~~~

The last command prompts before stopping the running server. For an explicitly
approved, unattended maintenance window, use:

~~~bash
bash update-linux.sh --yes
~~~

To pin a particular release instead of using the latest CDN symlink:

~~~bash
bash update-linux.sh --version 0.8.8c2 --check
bash update-linux.sh --version 0.8.8c2 --yes
~~~

## Safety and behavior

1. Requires an existing installer-managed systemd unit and JAR. It refuses
   unsupported manual installations rather than overwriting them.
2. Downloads SHA256SUMS, SolarSimServer.jar, and solarsim-install.sh over
   HTTPS from the same CDN release. It verifies the checksum of both binaries,
   checks the JAR manifest, and syntax-checks the Bash installer.
3. Uses the existing installer update mode, which stops the service before
   copying the installation (including saved worlds and settings) and unit to a
   timestamped /var/backups/solarsim-update.* backup.
4. Preserves settings.yml, world data, and the existing managed systemd unit.
   The new server JAR replaces the old one. On failed startup, the installer
   restores the backup and tries to restart the original service.
5. Does not change DNS, firewall configuration, or a separately installed
   legacy native relay.

**Downtime:** Active multiplayer sessions disconnect during restart. Schedule
a maintenance window, especially for a public relay. Verify afterward:

~~~bash
sudo systemctl status solarsim-relay --no-pager
sudo journalctl -u solarsim-relay -n 80 --no-pager
sudo ls -ld /var/backups/solarsim-update.*
~~~

For a **manually configured service** (for example solarsim-server.service
in a different installation root), do not run this script. Take a cold world
backup and update that service's JAR manually.

**Security:** Both the update script and installer execute privileged code;
review them before running. SHA-256 checks detect corrupted files but the
checksum manifest is served alongside the files, not cryptographically signed.
Verify downloads against the [official CDN checksum manifest](https://solarsim.fun/cdn/releases/alpha/0.8.8c6.2/SHA256SUMS). This is not an independent signature.

Alpha 0.8.8c2 uses multiplayer protocol 62; clients must match. Dedicated
servers default to Not a Glitch online-mode account verification. Public
relay discovery is opt-in via the relay.public setting.
