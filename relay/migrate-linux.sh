#!/usr/bin/env bash
set -euo pipefail
kind=${1:-relay}
[[ "$kind" == relay || "$kind" == dedicated ]] || { echo "Usage: $0 [relay|dedicated]"; exit 1; }
command -v curl >/dev/null || { echo 'Install curl first'; exit 1; }
command -v java >/dev/null || { echo 'Install Java 21 first'; exit 1; }
command -v unzip >/dev/null || { echo 'Install unzip first'; exit 1; }
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
base=https://github.com/SolarSimCiv/game/releases/latest/download
curl --fail --location --retry 3 "$base/SolarSimServer.jar" -o "$tmp/SolarSimServer.jar"
curl --fail --location --retry 3 "$base/solarsim-install.sh" -o "$tmp/solarsim-install.sh"
bash -n "$tmp/solarsim-install.sh"
echo "Downloaded latest release. Review installer at $tmp/solarsim-install.sh before proceeding."
read -r -p 'Continue with migrate? [y/N] ' answer
[[ "$answer" == y || "$answer" == Y ]] || exit 1
sudo bash "$tmp/solarsim-install.sh" migrate "$tmp/SolarSimServer.jar" "$kind"
