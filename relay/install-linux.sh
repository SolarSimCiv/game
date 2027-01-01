#!/usr/bin/env bash
set -euo pipefail
kind=${1:-dedicated}
[[ "$kind" == relay || "$kind" == dedicated ]] || { echo "Usage: $0 [relay|dedicated]"; exit 1; }
command -v curl >/dev/null || { echo 'Install curl first'; exit 1; }
command -v java >/dev/null || { echo 'Install Java 21 first'; exit 1; }
command -v unzip >/dev/null || { echo 'Install unzip first'; exit 1; }
command -v sha256sum >/dev/null || { echo 'Install coreutils first'; exit 1; }
command -v awk >/dev/null || { echo 'Install awk first'; exit 1; }
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
base=https://solarsim.fun/cdn/server/latest
# Resolve a versioned release, verify its checksum manifest, and stage all CLI tools.
version=$(curl --fail --silent --show-error --location --retry 3 "$base/RELEASE")
[[ $version =~ ^[0-9]+\.[0-9]+\.[0-9]+(c[0-9]+(\.[0-9]+)?)?(-[0-9]+)?$ ]] || { echo 'Invalid server release identifier' >&2; exit 1; }
# A version without a c part, such as 0.9.0, is announced as 0.9.0c0, because servers up to 0.8.8c8.8 need one.
if [[ $version =~ ^([0-9]+\.[0-9]+\.[0-9]+)c0(-[0-9]+)?$ ]]; then version=${BASH_REMATCH[1]}${BASH_REMATCH[2]:-}; fi
case $version in 0.*) base="https://solarsim.fun/cdn/releases/alpha/$version";; *) base="https://solarsim.fun/cdn/releases/$version";; esac
curl --fail --location --retry 3 "$base/SHA256SUMS" -o "$tmp/SHA256SUMS"
for file in SolarSimServer.jar solarsim-install.sh solarsim update-linux.sh auto-update-on-start.sh; do
  curl --fail --location --retry 3 "$base/$file" -o "$tmp/$file"
  sum=$(awk -v name="$file" '$2==name{print $1}' "$tmp/SHA256SUMS")
  [[ $sum =~ ^[a-fA-F0-9]{64}$ ]] || { echo "Missing SHA256SUMS entry: $file" >&2; exit 1; }
  printf '%s  %s\n' "$sum" "$tmp/$file" | sha256sum --check --status || exit 1
done
bash -n "$tmp/solarsim-install.sh"
bash -n "$tmp/solarsim"
bash -n "$tmp/update-linux.sh"
bash -n "$tmp/auto-update-on-start.sh"
echo "Downloaded latest release. Review installer at $tmp/solarsim-install.sh before proceeding."
read -r -p 'Continue with install? [y/N] ' answer
[[ "$answer" == y || "$answer" == Y ]] || exit 1
sudo bash "$tmp/solarsim-install.sh" install "$tmp/SolarSimServer.jar" "$kind" "$tmp/auto-update-on-start.sh"
if [[ -t 0 ]]; then
  read -r -p 'Link this server to your Not a Glitch account now? [y/N] ' answer
  if [[ $answer == y || $answer == Y ]]; then sudo solarsim auth
  else echo 'Skipped. Link later with: sudo solarsim auth'; fi
fi
