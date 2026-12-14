#!/usr/bin/env bash
# Update an installer-managed SolarSim Civ Java server/relay on Linux.
# Data and settings are preserved by solarsim-install.sh; it makes a cold backup
# before replacing the JAR and attempts rollback if the service will not start.
set -Eeuo pipefail
umask 077

usage() {
  cat <<'HELP'
SolarSim Civ Linux server updater (systemd-managed Java installation)

Usage: bash update-linux.sh [--check | --dry-run] [--yes]
                            [--version VERSION] [--kind dedicated|relay]

  --check             Compare installed JAR to the CDN release without changing anything.
  --dry-run           Download and verify the release; do not stop or update the service.
  --yes               Approve the update without an interactive prompt.
  --version VERSION   CDN version (e.g. 0.8.8c2); default: latest.
  --kind KIND         Dedicated game + relay or relay-only. Default: dedicated.
  --help              Show this help.

Managed install: /opt/solarsim-java/SolarSimServer.jar
Managed service: solarsim-relay.service
The updater NEVER deletes or replaces settings.yml, saved worlds or custom data.
Recognized legacy installations can be migrated; fresh machines can install.
Unknown or partial installations require manual inspection.
HELP
}

version=latest
kind=dedicated
check=false
dry_run=false
yes=false
while (($#)); do
  case "$1" in
    --check) check=true ;;
    --dry-run) dry_run=true ;;
    -y|--yes) yes=true ;;
    --version)
      (($# >= 2)) || { echo "Missing value for --version" >&2; exit 2; }
      version=$2; shift ;;
    --kind)
      (($# >= 2)) || { echo "Missing value for --kind" >&2; exit 2; }
      kind=$2; shift ;;
    -h|--help) usage; exit 0 ;;
    *) echo "Unknown option: $1" >&2; usage >&2; exit 2 ;;
  esac
  shift
done

[[ $kind == dedicated || $kind == relay ]] || {
  echo "Invalid --kind: expected dedicated or relay" >&2; exit 2;
}
[[ $version == latest || $version =~ ^[0-9]+\.[0-9]+\.[0-9]+c[0-9]+([.-][0-9]+)?$ ]] || {
  echo "Invalid --version" >&2; exit 2;
}
if [[ $check == true && $dry_run == true ]]; then
  echo "--check and --dry-run are mutually exclusive" >&2; exit 2
fi

for tool in curl sha256sum awk grep; do
  command -v "$tool" >/dev/null 2>&1 || { echo "Missing prerequisite: $tool" >&2; exit 1; }
done

installation=/opt/solarsim-java/SolarSimServer.jar
unit=/etc/systemd/system/solarsim-relay.service
unit_name=solarsim-relay.service

# Query systemd's published ExecStart metadata rather than reading a unit
# file directly. Production units may legitimately be root-only (0600).
service_exec=$(systemctl show "$unit_name" -p ExecStart --value --no-pager 2>/dev/null || true)
service_load=$(systemctl show "$unit_name" -p LoadState --value --no-pager 2>/dev/null || true)
mode=unknown
if [[ -f $installation && -f $unit && $service_load == loaded &&
      $service_exec == *"$installation"* ]]; then
  mode=update
elif [[ ! -e /opt/solarsim-java && -d /opt/solarsim && -f $unit &&
        $service_load == loaded && $service_exec == *"/opt/solarsim/"* ]]; then
  mode=migrate
elif [[ ! -e /opt/solarsim-java && ! -e /opt/solarsim && ! -e $unit &&
        $service_load == not-found ]]; then
  mode=install
fi

if [[ $mode == unknown ]]; then
  echo "Unknown or partial SolarSim installation; refusing to change it." >&2
  echo "Inspect: systemctl show $unit_name -p LoadState -p ExecStart" >&2
  echo "Expected managed path: $installation; recognized legacy path: /opt/solarsim/" >&2
  exit 1
fi
echo "Planned operation: $mode"

cdn=https://solarsim.fun/cdn
if [[ $version == latest ]]; then
  # Resolve the mutable "latest" pointer once, then fetch every file from an
  # immutable release path. This prevents CDN caches mixing JARs and checksums
  # from different versions when /cdn/latest/ changes.
  version=$(curl --fail --show-error --silent --location --retry 3 \
    --connect-timeout 15 --max-time 30 "$cdn/server/latest/RELEASE")
  [[ $version =~ ^[0-9]+\.[0-9]+\.[0-9]+c[0-9]+([.-][0-9]+)?$ ]] || {
    echo "Invalid CDN release identifier" >&2; exit 1;
  }
fi
base="$cdn/releases/$version"
tmp=$(mktemp -d)
trap 'rm -rf -- "$tmp"' EXIT

fetch() {
  curl --fail --show-error --silent --location --retry 3 \
    --connect-timeout 15 --max-time 180 "$base/$1" -o "$tmp/$1"
}
echo "Checking SolarSim server release: $base"
fetch SHA256SUMS

# Validate the exact filenames; never evaluate remote metadata as shell code.
checksum_for() {
  awk -v name="$1" '$2 == name && $1 ~ /^[0-9a-fA-F]+$/ { print $1 }' "$tmp/SHA256SUMS"
}
expected=$(checksum_for SolarSimServer.jar)
[[ $expected =~ ^[0-9a-fA-F]{64}$ ]] || {
  echo "CDN is missing a valid SHA256SUMS entry for SolarSimServer.jar" >&2; exit 1;
}

current=none
if [[ $mode == update ]]; then
  current=$(sha256sum "$installation" | awk '{print $1}')
fi
# Even when the JAR is current, older installations may lack the global
# 'solarsim' CLI. Install verified command files without restarting the game.
cli_only=false
if [[ $current == "$expected" ]]; then
  cli_hash=$(checksum_for solarsim)
  update_hash=$(checksum_for update-linux.sh)
  if [[ -x /usr/local/bin/solarsim && -f /opt/solarsim-java/update-linux.sh &&
        $(sha256sum /usr/local/bin/solarsim | awk '{print $1}') == "$cli_hash" &&
        $(sha256sum /opt/solarsim-java/update-linux.sh | awk '{print $1}') == "$update_hash" ]]; then
    echo "Server binary and Linux CLI are already up to date. No restart is needed."
    exit 0
  fi
  cli_only=true
  echo "Server binary already current; installing/updating the Linux CLI only (no restart)."
fi

echo "Installed JAR SHA-256: $current"
echo "Available JAR SHA-256: $expected"
if [[ $check == true ]]; then
  echo "Operation available: $mode. Run: bash update-linux.sh"
  exit 0
fi

for tool in java unzip bash; do
  command -v "$tool" >/dev/null 2>&1 || { echo "Missing prerequisite: $tool" >&2; exit 1; }
done
fetch SolarSimServer.jar
fetch solarsim-install.sh
for artifact in solarsim update-linux.sh auto-update-on-start.sh solarsim-agent.py; do
  fetch "$artifact"
done
for artifact in SolarSimServer.jar solarsim-install.sh solarsim update-linux.sh auto-update-on-start.sh solarsim-agent.py; do
  sum=$(checksum_for "$artifact")
  [[ $sum =~ ^[0-9a-fA-F]{64}$ ]] || {
    echo "Missing/invalid checksum for $artifact" >&2; exit 1;
  }
  printf '%s  %s\n' "$sum" "$tmp/$artifact" | sha256sum --check --status || {
    echo "Integrity check failed: $artifact" >&2; exit 1;
  }
done
unzip -p "$tmp/SolarSimServer.jar" META-INF/MANIFEST.MF |
  grep -q 'Main-Class: SolarSimServer' || {
    echo "Invalid server JAR manifest" >&2; exit 1;
  }
bash -n "$tmp/solarsim-install.sh"
bash -n "$tmp/solarsim"
bash -n "$tmp/update-linux.sh"
bash -n "$tmp/auto-update-on-start.sh"
echo "Downloaded and verified SolarSimServer.jar and the Linux installer."

if [[ $dry_run == true ]]; then
  echo "Dry run successful: no changes to $installation or $unit."
  exit 0
fi

if [[ $yes != true ]]; then
  [[ -t 0 ]] || {
    echo "Non-interactive terminal: pass --yes to approve a restart" >&2; exit 2;
  }
  printf 'Operation %s may start or restart %s. Continue? [y/N] ' "$mode" "$unit"
  read -r confirmation
  [[ $confirmation == y || $confirmation == Y ]] || {
    echo "Cancelled. No changes made."
    exit 0
  }
fi

if [[ $cli_only == true ]]; then
  # Install only already-verified scripts, without touching the active JAR,
  # save data, configuration, or systemd service.
  if (( EUID == 0 )); then
    install -m 0755 "$tmp/solarsim" /usr/local/bin/solarsim
    install -m 0755 "$tmp/solarsim" /opt/solarsim-java/solarsim
    install -m 0755 "$tmp/update-linux.sh" /opt/solarsim-java/update-linux.sh
    install -m 0700 "$tmp/solarsim-agent.py" /opt/solarsim-java/solarsim-agent.py
  else
    sudo install -m 0755 "$tmp/solarsim" /usr/local/bin/solarsim
    sudo install -m 0755 "$tmp/solarsim" /opt/solarsim-java/solarsim
    sudo install -m 0755 "$tmp/update-linux.sh" /opt/solarsim-java/update-linux.sh
    sudo install -m 0700 "$tmp/solarsim-agent.py" /opt/solarsim-java/solarsim-agent.py
  fi
  echo "Linux CLI installed. No game service restart needed."
else
  echo "Running $mode using the verified installer."
  echo "The installer backs up the current JAR, world data and configuration first."
  if (( EUID == 0 )); then
    bash "$tmp/solarsim-install.sh" "$mode" "$tmp/SolarSimServer.jar" "$kind" "$tmp/auto-update-on-start.sh"
  else
    command -v sudo >/dev/null 2>&1 || { echo "sudo is required" >&2; exit 1; }
    sudo bash "$tmp/solarsim-install.sh" "$mode" "$tmp/SolarSimServer.jar" "$kind" "$tmp/auto-update-on-start.sh"
  fi
  echo "SolarSim update completed. Check: sudo systemctl status solarsim-relay"
fi
# Never prompt or block unattended/non-interactive jobs.
panel_data_dir=$(sed -n 's/^  data_dir:[[:space:]]*//p' /opt/solarsim-java/settings.yml 2>/dev/null | head -n1)
panel_data_dir=${panel_data_dir#\"}
panel_data_dir=${panel_data_dir%\"}
panel_data_dir=${panel_data_dir#\'}
panel_data_dir=${panel_data_dir%\'}
[[ -n $panel_data_dir ]] || panel_data_dir=/opt/solarsim-java/data
[[ $panel_data_dir == /* ]] || panel_data_dir="/opt/solarsim-java/$panel_data_dir"
if [[ -t 0 && ! -f "$panel_data_dir/.server-panel.properties" && -x /usr/local/bin/solarsim ]]; then
  read -r -p 'Link this server to your Not a Glitch account now? [y/N] ' answer
  if [[ $answer == y || $answer == Y ]]; then
    if (( EUID == 0 )); then /usr/local/bin/solarsim auth; else sudo /usr/local/bin/solarsim auth; fi
  else
    echo "Skipped. Link later using: sudo solarsim auth"
  fi
fi
