#!/usr/bin/env bash
# CI smoke test: privately owned settings, root-owned binaries, and safe repair.
set -euo pipefail
[[ $EUID -eq 0 ]] || { echo 'Run with sudo in the disposable CI runner' >&2; exit 1; }
script=$(cd "$(dirname "$0")" && pwd)/solarsim-install.sh
tmp=$(mktemp -d)
# Allow the unprivileged service account to traverse the isolated test parent.
chmod 0711 "$tmp"
created_user=false
if ! id solarsim-java >/dev/null 2>&1; then
  useradd --system --no-create-home --shell /usr/sbin/nologin solarsim-java
  created_user=true
fi
cleanup() {
  rm -rf -- "$tmp"
  if [[ $created_user == true ]]; then userdel solarsim-java; fi
}
trap cleanup EXIT
# Extract and execute exactly the real installer function with only its root
# variable redirected to an isolated temp directory. No service changes.
function_source=$(sed -n '/^secure_settings_directory() {/,/^}/p' "$script")
[[ $function_source == *'chown solarsim-java'* ]] || exit 1
eval "$function_source"
root="$tmp/installed"
mkdir -p "$root/data"
chmod 755 "$root"
printf 'server:\n  name: "Original Galaxy"\n  data_dir: "%s/data"\n' "$root" > "$root/settings.yml"
printf 'world-save' > "$root/data/saved-galaxy.bin"
cp "$root/settings.yml" "$tmp/original-config"
printf 'immutable-code' > "$root/SolarSimServer.jar"
chmod 644 "$root/SolarSimServer.jar"
secure_settings_directory
[[ -L "$root/settings.yml" && $(readlink "$root/settings.yml") == config/settings.yml ]]
cmp "$root/settings.yml.before-panel-migration" "$tmp/original-config"
cmp "$root/settings.yml" "$tmp/original-config"
[[ $(stat -c '%U:%G' "$root/config/settings.yml") == solarsim-java:solarsim-java ]]
runuser -u solarsim-java -- sh -c "printf '# edited by service\n' >> '$root/config/settings.yml'"
# The service must not be allowed to replace executables or write into program dir.
if runuser -u solarsim-java -- touch "$root/forbidden-code" 2>/dev/null; then
  echo 'Service can write root-owned program directory; unsafe' >&2; exit 1
fi
secure_settings_directory
grep -q 'edited by service' "$root/settings.yml"
[[ $(cat "$root/data/saved-galaxy.bin") == world-save ]]
[[ $(cat "$root/SolarSimServer.jar") == immutable-code ]]
# Reject hostile symlink targets before chown/chmod as root.
root="$tmp/hostile"
mkdir -p "$root/config"
printf 'server:\n  name: "Safe"\n' > "$root/settings.yml"
ln -s /etc/passwd "$root/config/settings.yml"
if secure_settings_directory; then
  echo 'Accepted a symlink as a privileged config target' >&2; exit 1
fi
echo 'PASS: migration retains config, world, program permissions, and rejects symlink attack'
