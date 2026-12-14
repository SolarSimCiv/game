#!/usr/bin/env bash
# Run by systemd ExecStartPre AS ROOT, while the game is stopped. Never
# modify saves, settings, client release channels, or a running Java process.
# Service starts with the previous JAR if the internet or CDN is unavailable.
set -Eeuo pipefail
umask 077
root=/opt/solarsim-java
jar="$root/SolarSimServer.jar"
cdn=https://solarsim.fun/cdn
channel="$cdn/server/latest"
state="$root/.server-auto-update"
[[ $EUID -eq 0 && -f $jar ]] || exit 0
command -v curl >/dev/null && command -v sha256sum >/dev/null || exit 0
mkdir -p "$state"
# Protect a failed new release from triggering an endless restart loop.
if [[ -s "$state/pending" && -s "$state/previous.jar" ]]; then
  read -r previous_sha installed_at < "$state/pending" || true
  now=$(date +%s)
  if [[ $previous_sha =~ ^[0-9a-f]{64}$ && $installed_at =~ ^[0-9]+$ &&
        $((now - installed_at)) -ge 0 && $((now - installed_at)) -lt 120 ]]; then
    echo "[SolarSim updater] New server restarted unexpectedly; restoring prior JAR."
    echo "$previous_sha" > "$state/rejected"
    install -m 0644 "$state/previous.jar" "$jar.restoring"
    mv -f "$jar.restoring" "$jar"
    rm -f "$state/pending"
    exit 0
  fi
  rm -f "$state/pending"
fi
temp=$(mktemp -d)
trap 'rm -rf -- "$temp"' EXIT
fetch(){
  curl --fail --silent --show-error --location --connect-timeout 3 --max-time 12 \
    --retry 1 "$1" -o "$2"
}
if ! fetch "$channel/RELEASE" "$temp/RELEASE"; then
  echo "[SolarSim updater] Update channel unavailable; using installed server."
  exit 0
fi
version=$(tr -d '\r\n' < "$temp/RELEASE")
if [[ ! $version =~ ^[0-9]+\.[0-9]+\.[0-9]+c[0-9]+(\.[0-9]+)?(-[0-9]+)?$ ]]; then
  echo "[SolarSim updater] Invalid maintenance version; using installed server." >&2
  exit 0
fi
base="$cdn/releases/$version"
if ! fetch "$base/SHA256SUMS" "$temp/SHA256SUMS"; then exit 0; fi
expected=$(awk '$2=="SolarSimServer.jar" {print $1}' "$temp/SHA256SUMS")
[[ $expected =~ ^[0-9a-f]{64}$ ]] || exit 0
current=$(sha256sum "$jar" | awk '{print $1}')
[[ $current != "$expected" ]] || exit 0
[[ $(cat "$state/rejected" 2>/dev/null || true) != "$expected" ]] || exit 0
if ! fetch "$base/SolarSimServer.jar" "$temp/SolarSimServer.jar"; then exit 0; fi
printf '%s  %s\n' "$expected" "$temp/SolarSimServer.jar" |
  sha256sum --check --status || { echo "[SolarSim updater] Checksum mismatch" >&2; exit 0; }
if ! unzip -p "$temp/SolarSimServer.jar" META-INF/MANIFEST.MF 2>/dev/null |
  grep -q '^Main-Class: SolarSimServer'; then
  echo "[SolarSim updater] Unexpected server archive; keeping installed server." >&2
  exit 0
fi
cp -a "$jar" "$state/previous.jar"
install -m 0644 "$temp/SolarSimServer.jar" "$jar.new"
mv -f "$jar.new" "$jar"
printf '%s %s\n' "$expected" "$(date +%s)" > "$state/pending"
printf '%s\n' "$version" > "$state/installed-version"
echo "[SolarSim updater] Installed server-only $version before game startup; world untouched."
exit 0
