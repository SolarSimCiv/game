#!/usr/bin/env bash
set -euo pipefail

# Usage: build-snap.sh <app-image-dir> <version> <arch: x64|arm64> <output-dir>
APP_IMAGE="$(cd "${1:?app-image dir required}" && pwd)"
VERSION="${2:?version required}"
ARCH="${3:?arch required}"
OUT_DIR="$(mkdir -p "${4:?output dir required}" && cd "${4}" && pwd)"

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
LINUX_DIR="$(cd "${SCRIPT_DIR}/.." && pwd)"
ASSETS_DIR="$(cd "${LINUX_DIR}/../assets" && pwd)"

SNAP_ARCH="amd64"
[[ "${ARCH}" == "arm64" ]] && SNAP_ARCH="arm64"

WORK="$(mktemp -d)"
trap 'rm -rf "${WORK}"' EXIT

mkdir -p "${WORK}/stage/solarsim-launcher" "${WORK}/stage/usr/share/applications" "${WORK}/stage/meta/gui"
cp -a "${APP_IMAGE}/." "${WORK}/stage/solarsim-launcher/"
chmod 0755 "${WORK}/stage/solarsim-launcher/bin/SolarSimCivLauncher"
cp "${LINUX_DIR}/solarsim-launcher.desktop" "${WORK}/stage/usr/share/applications/net.notaglitch.SolarSimCivLauncher.desktop"
cp "${ASSETS_DIR}/solarsim-launcher-icon.png" "${WORK}/stage/meta/gui/icon.png"

sed "s/@SNAPVER@/${VERSION}/g" "${SCRIPT_DIR}/snapcraft.yaml" > "${WORK}/snapcraft.yaml"
OUT_SNAP="${OUT_DIR}/SolarSimCiv-Launcher-${ARCH}-${VERSION}.snap"

if command -v snapcraft >/dev/null 2>&1; then
  (cd "${WORK}" && snapcraft pack --destructive-mode --output "${OUT_SNAP}")
else
  # Lightweight deterministic squashfs snap assembly when snapcraft CLI isn't installed
  PRIME="${WORK}/prime"
  mkdir -p "${PRIME}/meta/gui" "${PRIME}/solarsim-launcher" "${PRIME}/usr/share/applications"
  cp -a "${WORK}/stage/solarsim-launcher/." "${PRIME}/solarsim-launcher/"
  if [[ -f "${PRIME}/solarsim-launcher/lib/app/SolarSimCivLauncher.cfg" ]]; then
    sed -i 's/-Dsolarsim\.packageFormat=[^ ]*/-Dsolarsim.packageFormat=snap/g' \
      "${PRIME}/solarsim-launcher/lib/app/SolarSimCivLauncher.cfg"
  fi
  cp "${LINUX_DIR}/solarsim-launcher.desktop" "${PRIME}/meta/gui/solarsim-launcher.desktop"
  sed -i 's|^Icon=.*|Icon=${SNAP}/meta/gui/icon.png|' "${PRIME}/meta/gui/solarsim-launcher.desktop"
  cp "${ASSETS_DIR}/solarsim-launcher-icon.png" "${PRIME}/meta/gui/icon.png"
  cat > "${PRIME}/meta/snap.yaml" <<EOF
name: solarsim-launcher
version: '${VERSION}'
summary: SolarSim Civ CDN Game Launcher
description: |
  Official CDN launcher for SolarSim Civ that downloads, SHA-256 verifies,
  updates, and launches the desktop client while keeping your saves safe.
base: core24
grade: stable
confinement: strict
architectures:
  - ${SNAP_ARCH}
apps:
  solarsim-launcher:
    command: solarsim-launcher/bin/SolarSimCivLauncher
    plugs:
      - desktop
      - desktop-legacy
      - x11
      - wayland
      - opengl
      - audio-playback
      - network
      - network-bind
      - password-manager-service
      - home
EOF
  mksquashfs "${PRIME}" "${OUT_SNAP}" -noappend -comp xz -no-xattrs -all-root >/dev/null
fi

test -s "${OUT_SNAP}"
echo "Built Snap: ${OUT_SNAP}"
