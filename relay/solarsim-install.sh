#!/usr/bin/env bash
# SolarSim Civ Alpha Java server installer (non-destructive data migration).
set -euo pipefail

unit=solarsim-relay.service
root=/opt/solarsim-java
migration_backup=/var/backups/solarsim-migration
mode=${1:-}
[[ $EUID -eq 0 ]] || { echo "Run with sudo/root"; exit 1; }

# Progress for the server panel's console. The management agent sends these lines on
# while the game is stopped; "active" tells it an update is under way.
progress=/run/solarsim-updater
own_progress=false
say() {
  echo "[SolarSim updater] $2"
  [[ $EUID -eq 0 && -e $progress/active ]] || return 0
  printf '[%s] [Updater/%s]: %s\n' "$(date +%H:%M:%S)" "$1" "$2" >> "$progress/progress.log" || true
  touch "$progress/active" || true
}
updating() { [[ -n $(find "$progress/active" -mmin -15 2>/dev/null) ]]; }
begin_progress() {
  [[ $EUID -eq 0 ]] || return 0
  mkdir -p -m 0700 "$progress" 2>/dev/null || return 0
  if [[ $(stat -c %s "$progress/progress.log" 2>/dev/null || echo 0) -gt 65536 ]]; then rm -f "$progress/progress.log"; fi
  updating || { touch "$progress/active" && own_progress=true || true; }
}
end_progress() { if [[ $own_progress == true ]]; then rm -f "$progress/active"; fi; }

create_config() {
  local kind=$1
  local temp
  temp=$(mktemp)
  cat > "$temp" <<YAML
# SolarSim Civ server settings. Edit these and restart solarsim-relay.service.
# The dedicated game automatically saves to /opt/solarsim-java/data.
server:
  mode: $kind
  game_mode: vs
  # Online requires Not a Glitch sign-in; use offline to permit guests.
  account_mode: online
  # Blank uses this server's local relay.
  relay_address: ""
  name: "SolarSim Galaxy"
  password: ""
  # public: shown in the in-game server list. private: hidden, players join with the code.
  visibility: public
  data_dir: "$root/data"
  port: 47620
  max_players: 256
  pause_when_empty: false
  autosave_seconds: 300
  speed_index: 3
galaxy:
  seed: random
  shape: spiral
  stars: 330
  habitable_percentage: 50
  hyperlanes: normal
  hazard_percentage: 30
  reveal_map: false
  # false: no computer-run civilizations, only players.
  computer_civilizations: true
relay:
  # Public listing is opt-in. Enable to appear in the server browser.
  public: false
  connections_per_ip: 256
  no_browser: true
  no_upnp: true
YAML
  install -m 0640 -o root -g solarsim-java "$temp" "$root/settings.yml"
  rm -f "$temp"
}

# The Java service must be able to write settings, but NEVER give it write access
# to /opt/solarsim-java or the root-owned JAR, CLI, and updater.
# Existing configuration is copied byte-for-byte to a private, service-owned directory.
secure_settings_directory() {
  local config_dir="$root/config" target="$root/config/settings.yml"
  [[ -f "$root/settings.yml" ]] || { echo "No settings.yml to secure" >&2; return 1; }
  [[ ! -L "$config_dir" && ! -L "$target" ]] || {
    echo "Private config path may not be a symlink; refusing unsafe repair" >&2; return 1;
  }
  install -d -m 0750 -o solarsim-java -g solarsim-java "$config_dir"
  if [[ -L "$root/settings.yml" ]]; then
    [[ "$(readlink "$root/settings.yml")" == "config/settings.yml" && -f "$target" ]] || {
      echo "settings.yml points to an unknown location; refusing to replace it" >&2; return 1;
    }
  else
    if [[ -f "$target" ]]; then
      cmp -s "$root/settings.yml" "$target" || {
        echo "Existing private settings differ from settings.yml; refusing to overwrite either" >&2; return 1;
      }
    else
      install -m 0640 -o solarsim-java -g solarsim-java "$root/settings.yml" "$target"
      cmp -s "$root/settings.yml" "$target" || return 1
    fi
    # Keep a root-owned snapshot outside the writable settings directory.
    local original_backup="$root/settings.yml.before-panel-migration"
    if [[ ! -e "$original_backup" ]]; then
      cp -a "$root/settings.yml" "$original_backup"
    else
      cmp -s "$root/settings.yml" "$original_backup" || {
        echo "Config migration backup exists with different contents; refusing unsafe overwrite" >&2; return 1;
      }
    fi
    ln -s config/settings.yml "$root/.settings-panel-link.$$"
    mv -f "$root/.settings-panel-link.$$" "$root/settings.yml"
  fi
  chown solarsim-java:solarsim-java "$target"
  chmod 0640 "$target"
  chmod 0750 "$config_dir"
  echo "Server configuration is service-writable; binaries remain root-owned."
}

enable_startup_updates() {
  # The updater is only supplied by the SHA256-verified server release installer.
  local source=${1:-}
  [[ -f $source ]] || return 0
  install -m 0755 -o root -g root "$source" "$root/auto-update-on-start.sh"
  install -d -m 0755 -o root -g root "/etc/systemd/system/$unit.d"
  cat > "/etc/systemd/system/$unit.d/auto-update.conf" <<'UNIT'
[Service]
# Root-owned updater runs before User=solarsim-java starts the game.
ExecStartPre=+/usr/bin/bash /opt/solarsim-java/auto-update-on-start.sh
UNIT
  systemctl daemon-reload
}

install_cli_tools() {
  # CLI scripts come from the same SHA256-verified release as the JAR.
  local dist_dir=$1
  if [[ -f "$dist_dir/solarsim" && -f "$dist_dir/update-linux.sh" ]]; then
    install -m 0755 -o root -g root "$dist_dir/solarsim" "$root/solarsim"
    install -m 0755 -o root -g root "$dist_dir/update-linux.sh" "$root/update-linux.sh"
    install -m 0755 -o root -g root "$dist_dir/solarsim" /usr/local/bin/solarsim
    if [[ -f "$dist_dir/solarsim-agent.py" ]]; then
      # Older agents don't load their own updates. Restart those a little later:
      # the agent may be the one running this, and still has to report how it went.
      if [[ -f "$root/solarsim-agent.py" ]] && ! grep -q 'os\.execv' "$root/solarsim-agent.py"; then
        if [[ -f $progress/progress.log ]]; then stat -c %s "$progress/progress.log" > "$progress/sent"; fi
        systemd-run --quiet --on-active=20 /usr/bin/systemctl try-restart solarsim-management.service || true
      fi
      install -m 0700 -o root -g root "$dist_dir/solarsim-agent.py" "$root/solarsim-agent.py"
    fi
  fi
}

configure_font_cache() {
  # Keep the Java service's fontconfig cache writable without making JARs or
  # the application directory writable by the game service account.
  install -d -m 0750 -o solarsim-java -g solarsim-java /var/cache/solarsim-java
  install -d -m 0755 -o root -g root "/etc/systemd/system/$unit.d"
  cat > "/etc/systemd/system/$unit.d/fontconfig-cache.conf" <<'UNIT'
[Service]
Environment=XDG_CACHE_HOME=/var/cache/solarsim-java
UNIT
  systemctl daemon-reload
}

install_management_agent() {
  [[ -f "$root/solarsim-agent.py" ]] || return 0
  command -v python3 >/dev/null 2>&1 || { echo 'Python 3 missing; website maintenance unavailable' >&2; return 0; }
  local agent_unit=solarsim-management.service
  cat > "/etc/systemd/system/$agent_unit" <<'UNIT'
[Unit]
Description=SolarSim Civ outbound server-panel maintenance agent
Wants=network-online.target
After=network-online.target

[Service]
Type=simple
User=root
Group=root
WorkingDirectory=/opt/solarsim-java
ExecStart=/usr/bin/python3 /opt/solarsim-java/solarsim-agent.py
Restart=always
RestartSec=10
UMask=0077
PrivateTmp=true
NoNewPrivileges=true

[Install]
WantedBy=multi-user.target
UNIT
  systemctl daemon-reload
  if systemctl is-enabled "$agent_unit" >/dev/null 2>&1; then
    systemctl start "$agent_unit" || echo 'Management agent could not start; game remains available' >&2
  else
    systemctl enable --now "$agent_unit" || echo 'Management agent could not be enabled; game remains available' >&2
  fi
}

restore_startup_update_config() {
  local path="/etc/systemd/system/$unit.d/auto-update.conf"
  if [[ -f "$snapshot/auto-update.conf" ]]; then
    install -m 0644 "$snapshot/auto-update.conf" "$path"
  else
    rm -f -- "$path"
  fi
}

create_service() {
  cat > "/etc/systemd/system/$unit" <<UNIT
[Unit]
Description=SolarSim Civ Java dedicated game and relay
Wants=network-online.target
After=network-online.target
[Service]
User=solarsim-java
Group=solarsim-java
WorkingDirectory=$root
EnvironmentFile=-/etc/solarsim-java.env
ExecStart=/usr/bin/java -Djava.awt.headless=true -Xmx2g -jar $root/SolarSimServer.jar --config $root/settings.yml
Restart=on-failure
RestartSec=5
TimeoutStopSec=30
[Install]
WantedBy=multi-user.target
UNIT
  systemctl daemon-reload
}

case "$mode" in
repair)
  # An already-current JAR can still lack a maintenance service or have the
  # old root-owned, non-writable settings layout. Repair without stopping game.
  dist_dir=${2:?Supply the verified distribution directory}
  [[ -f "$root/SolarSimServer.jar" && -f "$root/settings.yml" ]] || {
    echo "A managed SolarSim installation is required" >&2; exit 1;
  }
  grep -Fq "$root/SolarSimServer.jar" "/etc/systemd/system/$unit" || {
    echo "Unknown service configuration; refusing repair" >&2; exit 1;
  }
  id solarsim-java >/dev/null 2>&1 || {
    echo "Service user missing; refusing repair" >&2; exit 1;
  }
  secure_settings_directory
  configure_font_cache
  if [[ -f "/etc/systemd/system/$unit.d/auto-update.conf" ]]; then
    enable_startup_updates "$dist_dir/auto-update-on-start.sh"
  fi
  install_cli_tools "$dist_dir"
  install_management_agent
  echo "SolarSim maintenance repaired without changing saves or restarting game."
  ;;
install|migrate|update)
  jar=$(realpath "${2:?Specify SolarSimServer.jar}")
  [[ -f $jar ]] || { echo "Missing JAR: $jar"; exit 1; }
  command -v java >/dev/null || { echo 'Install Java 21 first'; exit 1; }
  command -v unzip >/dev/null || { echo 'Install unzip first'; exit 1; }
  unzip -p "$jar" META-INF/MANIFEST.MF | grep -q 'Main-Class: SolarSimServer' || {
    echo "Unexpected JAR manifest"; exit 1;
  }
  kind=${3:-dedicated}
  updater_script=${4:-}
  [[ $kind == relay || $kind == dedicated ]] || { echo "Expected relay or dedicated"; exit 1; }
  if [[ $mode == update ]]; then
    [[ -f "$root/SolarSimServer.jar" && -f "/etc/systemd/system/$unit" ]] || {
      echo 'No managed Java installation found'; exit 1;
    }
    grep -Fq "$root/SolarSimServer.jar" "/etc/systemd/system/$unit" || {
      echo 'Existing unit does not appear to be managed by SolarSim'; exit 1;
    }
    begin_progress
    trap end_progress EXIT
    mkdir -p /var/backups
    snapshot=$(mktemp -d /var/backups/solarsim-update.XXXXXXXX)
    # Stop first so the backup contains a consistent world, not a half-written autosave.
    cp -a "/etc/systemd/system/$unit" "$snapshot/$unit"
    if [[ -f "/etc/systemd/system/$unit.d/auto-update.conf" ]]; then
      cp -a "/etc/systemd/system/$unit.d/auto-update.conf" "$snapshot/auto-update.conf"
    fi
    say INFO "Saving the galaxy and stopping the server…"
    systemctl stop "$unit"
    say INFO "Backing up the server and its galaxy ($(du -sh "$root" 2>/dev/null | cut -f1))…"
    cp -a "$root" "$snapshot/root"
    say INFO "Installing the new version…"
    install -m 0644 "$jar" "$root/SolarSimServer.jar"
    id solarsim-java >/dev/null 2>&1 || useradd --system --home-dir "$root" --shell /usr/sbin/nologin solarsim-java
    install -d -m 0750 -o solarsim-java -g solarsim-java "$root/data"
    # Once configured, settings.yml is authoritative. Never overwrite local settings.
    if [[ ! -f "$root/settings.yml" && -f "$root/server.yml" ]]; then
      cp -a "$root/server.yml" "$root/settings.yml"
      chgrp solarsim-java "$root/settings.yml"
      chmod 0640 "$root/settings.yml"
      echo "Preserved prior server.yml configuration as settings.yml"
    fi
    [[ -f "$root/settings.yml" ]] || create_config "$kind"
    secure_settings_directory
    configure_font_cache
    # Preserve existing managed unit and its custom service settings on update.
    # Only the JAR is replaced; the snapshot also holds the original unit.
    enable_startup_updates "$updater_script"
    install_cli_tools "$(dirname "$jar")"
    rm -f "$root/.server-auto-update/pending"  # this stop was planned, not the new version failing
    say INFO "Starting the server…"
    if ! systemctl start "$unit"; then
      say WARN "The new version didn't start. Going back to the previous one."
      echo "Restoring previous files and service from $snapshot" >&2
      systemctl stop "$unit" || true
      cp -a "$snapshot/root/." "$root/"
      cp -a "$snapshot/$unit" "/etc/systemd/system/$unit"
      restore_startup_update_config
      systemctl daemon-reload
      systemctl start "$unit" || true
      exit 1
    fi
    sleep 3
    if ! systemctl is-active --quiet "$unit"; then
      say WARN "The new version stopped right away. Going back to the previous one."
      echo "Rolling back to $snapshot" >&2
      systemctl stop "$unit" || true
      cp -a "$snapshot/root/." "$root/"
      cp -a "$snapshot/$unit" "/etc/systemd/system/$unit"
      restore_startup_update_config
      systemctl daemon-reload
      systemctl start "$unit" || true
      exit 1
    fi
    echo "Previous version, config and data backed up to: $snapshot"
  else
    [[ ! -e $root ]] || { echo "Installation exists; use update"; exit 1; }
    if [[ $mode == migrate ]]; then
      [[ ! -e $migration_backup ]] || { echo "Migration backup already exists"; exit 1; }
      [[ -f /etc/systemd/system/$unit && -d /opt/solarsim ]] || {
        echo "Expected legacy relay layout not found; inspect manually"; exit 1;
      }
      mkdir -p "$migration_backup"
      systemctl is-enabled "$unit" > "$migration_backup/enabled" || true
      systemctl is-active "$unit" > "$migration_backup/active" || true
      cp -a "/etc/systemd/system/$unit" "$migration_backup/$unit"
      cp -a /opt/solarsim "$migration_backup/legacy-opt"
      systemctl stop "$unit"
    else
      if systemctl cat "$unit" >/dev/null 2>&1; then
        echo "Existing service detected; use migrate or inspect manually"; exit 1
      fi
    fi
    id solarsim-java >/dev/null 2>&1 || useradd --system --home-dir "$root" --shell /usr/sbin/nologin solarsim-java
    install -d -m 0755 "$root"
    install -d -m 0750 -o solarsim-java -g solarsim-java "$root/data"
    install -m 0644 "$jar" "$root/SolarSimServer.jar"
    create_config "$kind"
    secure_settings_directory
    create_service
    configure_font_cache
    enable_startup_updates "$updater_script"
    install_cli_tools "$(dirname "$jar")"
    systemctl enable --now "$unit"
  fi
  systemctl is-active --quiet "$unit" || {
    echo "Service not active; inspect journalctl -u $unit" >&2; exit 1;
  }
  install_management_agent
  echo "Installed SolarSimServer; configuration: $root/settings.yml"
  echo "Run: sudo systemctl status $unit; sudo journalctl -u $unit -n 50"
  ;;
rollback)
  [[ -f "$migration_backup/$unit" ]] || {
    echo "No legacy migration backup found"; exit 1;
  }
  systemctl stop "$unit"
  cp -a "$migration_backup/$unit" "/etc/systemd/system/$unit"
  systemctl daemon-reload
  if grep -qx enabled "$migration_backup/enabled"; then systemctl enable "$unit"; else systemctl disable "$unit"; fi
  if grep -qx active "$migration_backup/active"; then systemctl start "$unit"; fi
  echo "Original service restored. Java files and all data retained."
  ;;
uninstall)
  [[ -f "/etc/systemd/system/$unit" ]] || { echo "No service installed"; exit 1; }
  grep -Fq "$root/SolarSimServer.jar" "/etc/systemd/system/$unit" || {
    echo "Service isn't managed by SolarSim"; exit 1;
  }
  systemctl disable --now "$unit"
  rm -f "/etc/systemd/system/$unit"
  systemctl daemon-reload
  echo "Service removed; config, JAR, data and backups retained."
  ;;
*)
  echo "Usage: sudo bash solarsim-install.sh {install|migrate|update} SolarSimServer.jar [dedicated|relay]"
  echo "       sudo bash solarsim-install.sh {rollback|uninstall}"
  exit 1
  ;;
esac
