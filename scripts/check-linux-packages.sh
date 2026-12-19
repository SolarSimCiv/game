#!/usr/bin/env bash
# Install the real x64 launcher packages on clean systems, old ones included, and check that what they bring in is enough
# for the game: every library runs on that system's glibc and the Discord connector finds all it needs.
#
#   check-linux-packages.sh <folder with the .deb, .rpm and .pkg.tar.zst> <game folder>
set -euo pipefail
PACKAGES="$(cd "${1:?package folder required}" && pwd)"
GAME="$(cd "${2:?game folder required}" && pwd)"
LOGS="$(mktemp -d)"
trap 'rm -rf "${LOGS}"' EXIT

# shellcheck disable=SC2016
CHECK='
bad=0
for lib in $(find /game /opt/solarsim-launcher -name "*.so*" -type f); do
  ldd "$lib" 2>&1 | grep -E "version .* not found" && bad=1
done
for lib in /game/lib/app/libdiscord_partner_sdk.so /game/lib/app/libsolarsim_discord.so; do
  test -f "$lib" || { echo "missing $lib"; bad=1; }
  ldd -r "$lib" 2>&1 | grep -E "not found|undefined symbol" && bad=1
done
exit $bad'

try() { # image, command that installs the package
  local name="${1//[:\/]/-}"
  if docker run --rm -v "${PACKAGES}:/packages:ro" -v "${GAME}:/game:ro" "$1" sh -c "set -e; $2; ${CHECK}" > "${LOGS}/${name}" 2>&1; then
    echo "$1: installs, and the Discord connector loads"
  else
    echo "$1: FAILED"; tail -25 "${LOGS}/${name}"; return 1
  fi
}

APT='export DEBIAN_FRONTEND=noninteractive; apt-get update -q; apt-get install -yq --no-install-recommends /packages/*-x64-*.deb'
DNF='dnf install -yq --setopt=install_weak_deps=False /packages/*-x64-*.rpm'
JOBS=()
try ubuntu:20.04 "${APT}" & JOBS+=($!)
try debian:12 "${APT}" & JOBS+=($!)
try almalinux:9 "${DNF}" & JOBS+=($!)
try fedora:latest "${DNF}" & JOBS+=($!)
try archlinux:latest 'pacman -Syu --noconfirm --noprogressbar; pacman -U --noconfirm --noprogressbar /packages/*-x64-*.pkg.tar.zst' & JOBS+=($!)
FAILED=0
for job in "${JOBS[@]}"; do wait "${job}" || FAILED=1; done
exit "${FAILED}"
