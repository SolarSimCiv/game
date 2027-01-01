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
# Installed from a package repository: the package manager owns updates.
[[ -f /usr/share/solarsim-server/managed-by ]] && exit 0
command -v curl >/dev/null && command -v sha256sum >/dev/null || exit 0
mkdir -p "$state"
# Someone chose a version in the server panel or with "solarsim switch": stay on it.
[[ -s "$state/pinned-version" ]] && { echo "[SolarSim updater] Staying on $(head -c 40 "$state/pinned-version" | tr -cd '0-9a-z.-'), as chosen."; exit 0; }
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
# Part of a full update, which already says what it is doing.
within_update=false
if updating; then within_update=true; fi
begin_progress
temp=
trap 'end_progress; [[ -z $temp ]] || rm -rf -- "$temp"' EXIT
# Protect a failed new release from triggering an endless restart loop.
if [[ -s "$state/pending" && -s "$state/previous.jar" ]]; then
  read -r previous_sha installed_at restarts < "$state/pending" || true
  now=$(date +%s)
  # Only a restart systemd made after a crash counts, not one someone asked for.
  restarts_now=$(systemctl show solarsim-relay.service -p NRestarts --value 2>/dev/null || true)
  crashed=true
  if [[ $restarts =~ ^[0-9]+$ && $restarts_now =~ ^[0-9]+$ && $restarts_now -le $restarts ]]; then crashed=false; fi
  if [[ $crashed == true && $previous_sha =~ ^[0-9a-f]{64}$ && $installed_at =~ ^[0-9]+$ &&
        $((now - installed_at)) -ge 0 && $((now - installed_at)) -lt 120 ]]; then
    say WARN "The new version stopped unexpectedly. Going back to the previous one."
    echo "$previous_sha" > "$state/rejected"
    install -m 0644 "$state/previous.jar" "$jar.restoring"
    mv -f "$jar.restoring" "$jar"
    rm -f "$state/pending"
    exit 0
  fi
  rm -f "$state/pending"
fi
temp=$(mktemp -d)
fetch(){
  curl --fail --silent --show-error --location --connect-timeout 3 --max-time 12 \
    --retry 1 "$1" -o "$2"
}
[[ $within_update == true ]] || say INFO "Checking for updates…"
if ! fetch "$channel/RELEASE" "$temp/RELEASE"; then
  say WARN "Couldn't check for updates. Starting the installed version."
  exit 0
fi
version=$(tr -d '\r\n' < "$temp/RELEASE")
if [[ ! $version =~ ^[0-9]+\.[0-9]+\.[0-9]+(c[0-9]+(\.[0-9]+)?)?(-[0-9]+)?$ ]]; then
  say WARN "The update information is damaged. Starting the installed version."
  exit 0
fi
# A version without a c part, such as 0.9.0, is announced as 0.9.0c0, because servers up to 0.8.8c8.8 need one.
if [[ $version =~ ^([0-9]+\.[0-9]+\.[0-9]+)c0(-[0-9]+)?$ ]]; then version=${BASH_REMATCH[1]}${BASH_REMATCH[2]:-}; fi
# A snapshot is newer than the last release. Keep it until a release passes it. (~ sorts before the finished version)
installed=$(cat "$state/installed-version" 2>/dev/null || true)
if [[ $installed == *-snapshot* && $(printf '%s\n' "${installed/-snapshot/~snapshot}" "$version" | sort -V | tail -n1) != "$version" ]]; then
  [[ $within_update == true ]] || say INFO "This server runs $installed, which is newer than $version."
  exit 0
fi
case $version in 0.*) base="$cdn/releases/alpha/$version";; *) base="$cdn/releases/$version";; esac
if ! fetch "$base/SHA256SUMS" "$temp/SHA256SUMS"; then
  say WARN "Couldn't check for updates. Starting the installed version."
  exit 0
fi
expected=$(awk '$2=="SolarSimServer.jar" {print $1}' "$temp/SHA256SUMS")
[[ $expected =~ ^[0-9a-f]{64}$ ]] || exit 0
current=$(sha256sum "$jar" | awk '{print $1}')
if [[ $current == "$expected" ]]; then
  [[ $within_update == true ]] || say INFO "This server is up to date ($version)."
  exit 0
fi
[[ $(cat "$state/rejected" 2>/dev/null || true) != "$expected" ]] || {
  say WARN "Skipping $version because it didn't start here before. Starting the previous version."
  exit 0
}
say INFO "Update found. Downloading $version…"
if ! fetch "$base/SolarSimServer.jar" "$temp/SolarSimServer.jar"; then
  say WARN "The download failed. Starting the installed version."
  exit 0
fi
say INFO "Checking the download…"
printf '%s  %s\n' "$expected" "$temp/SolarSimServer.jar" |
  sha256sum --check --status || { say WARN "The download is damaged. Starting the installed version."; exit 0; }
if ! unzip -p "$temp/SolarSimServer.jar" META-INF/MANIFEST.MF 2>/dev/null |
  grep -q '^Main-Class: SolarSimServer'; then
  say WARN "The download isn't a SolarSim server. Starting the installed version."
  exit 0
fi
cp -a "$jar" "$state/previous.jar"
install -m 0644 "$temp/SolarSimServer.jar" "$jar.new"
mv -f "$jar.new" "$jar"
printf '%s %s %s\n' "$expected" "$(date +%s)" "$(systemctl show solarsim-relay.service -p NRestarts --value 2>/dev/null || echo x)" > "$state/pending"
printf '%s\n' "$version" > "$state/installed-version"
say INFO "Installed $version. Starting the server…"
exit 0
