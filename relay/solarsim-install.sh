#!/usr/bin/env bash
set -euo pipefail
unit=solarsim-relay.service
root=/opt/solarsim-java
backup=/var/backups/solarsim-migration
mode=${1:-}
[[ $EUID == 0 ]] || { echo 'Run with sudo'; exit 1; }
case "$mode" in
install|migrate|update)
 jar=$(realpath "${2:?Specify SolarSimServer.jar}")
 [[ -f $jar ]] || exit 1
 command -v java >/dev/null || { echo 'Install Java 21 first'; exit 1; }
 java -version
 command -v unzip >/dev/null || { echo 'Install unzip first'; exit 1; }
 unzip -p "$jar" META-INF/MANIFEST.MF | grep -q 'Main-Class: SolarSimServer' || { echo 'Unexpected JAR manifest'; exit 1; }
 kind=${3:-relay}; [[ $kind == relay || $kind == dedicated ]] || exit 1
 if [[ $mode == update ]]; then
   [[ -f $root/SolarSimServer.jar && -f /etc/systemd/system/$unit ]] || { echo 'No managed installation'; exit 1; }
   grep -Fq "$root/SolarSimServer.jar" /etc/systemd/system/$unit || exit 1
   systemctl stop "$unit"
   snap=$(mktemp -d /var/backups/solarsim-update.XXXXXXXX)
   cp -a "$root/SolarSimServer.jar" "$snap/"
   cp -a "$root/data" "$snap/"
   install -m 0644 "$jar" "$root/SolarSimServer.jar"
   systemctl start "$unit"
   echo "Update backup: $snap"
 else
   [[ ! -e $root ]] || { echo 'Installation directory already exists; use update or inspect manually'; exit 1; }
   if [[ $mode == migrate ]]; then
     [[ ! -e $backup ]] || { echo 'Migration backup already exists; inspect it first'; exit 1; }
     [[ -f /etc/systemd/system/$unit && -d /opt/solarsim ]] || { echo 'Expected legacy layout not found; use manual migration'; exit 1; }
     install -d -m 0700 "$backup"
     systemctl is-enabled "$unit" > "$backup/enabled" || true
     systemctl is-active "$unit" > "$backup/active" || true
     systemctl stop "$unit"
     cp -a /etc/systemd/system/"$unit" "$backup/"
     cp -a /opt/solarsim "$backup/legacy-opt"
   else
     if systemctl cat "$unit" >/dev/null 2>&1; then echo 'Existing relay service: use migrate or inspect manually'; exit 1; fi
   fi
   id solarsim-java >/dev/null 2>&1 || useradd --system --home-dir "$root" --shell /usr/sbin/nologin solarsim-java
   install -d -m 0755 "$root"
   install -d -m 0750 -o solarsim-java -g solarsim-java "$root/data"
   install -m 0644 "$jar" "$root/SolarSimServer.jar"
   args=''; [[ $kind != dedicated ]] || args='--game --data /opt/solarsim-java/data'
   cat > /etc/systemd/system/"$unit" <<UNIT
[Unit]
Description=SolarSim Civ Java Server
Wants=network-online.target
After=network-online.target
[Service]
User=solarsim-java
Group=solarsim-java
WorkingDirectory=$root
EnvironmentFile=-/etc/solarsim-java.env
ExecStart=/usr/bin/java -Djava.awt.headless=true -Xmx1g -jar $root/SolarSimServer.jar 47620 --no-browser --no-upnp $args
Restart=on-failure
RestartSec=5
[Install]
WantedBy=multi-user.target
UNIT
   systemctl daemon-reload
   systemctl enable --now "$unit"
 fi
 sleep 3
 systemctl is-active "$unit"
 systemctl status "$unit" --no-pager
 ;;
rollback)
 [[ -f $backup/$unit ]] || { echo 'No legacy backup'; exit 1; }
 systemctl stop "$unit"
 cp -a "$backup/$unit" /etc/systemd/system/"$unit"
 systemctl daemon-reload
 if grep -qx enabled "$backup/enabled"; then systemctl enable "$unit"; else systemctl disable "$unit"; fi
 if grep -qx active "$backup/active"; then systemctl start "$unit"; fi
 echo 'Legacy service restored; Java files retained.'
 ;;
uninstall)
 grep -Fq "$root/SolarSimServer.jar" /etc/systemd/system/"$unit" || { echo 'Not a managed Java service'; exit 1; }
 systemctl disable --now "$unit"
 rm /etc/systemd/system/"$unit"
 systemctl daemon-reload
 echo "Service removed; JAR, data and backups retained at $root and $backup."
 ;;
*) echo 'Usage: sudo bash solarsim-install.sh {install|migrate|update} SolarSimServer.jar [relay|dedicated]'; echo '       sudo bash solarsim-install.sh {rollback|uninstall}'; exit 1;;
esac
