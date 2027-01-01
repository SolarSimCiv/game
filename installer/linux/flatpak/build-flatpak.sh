#!/usr/bin/env bash
set -euo pipefail

# Usage: build-flatpak.sh <app-image-dir> <version> <arch: x64|arm64> <output-dir>
APP_IMAGE="$(cd "${1:?app-image dir required}" && pwd)"
VERSION="${2:?version required}"
ARCH="${3:?arch required}"
OUT_DIR="$(mkdir -p "${4:?output dir required}" && cd "${4}" && pwd)"

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
LINUX_DIR="$(cd "${SCRIPT_DIR}/.." && pwd)"
ASSETS_DIR="$(cd "${LINUX_DIR}/../assets" && pwd)"

FP_ARCH="x86_64"
[[ "${ARCH}" == "arm64" ]] && FP_ARCH="aarch64"

WORK="$(mktemp -d)"
trap 'rm -rf "${WORK}"' EXIT

mkdir -p "${WORK}/stage/app-image"
cp -a "${APP_IMAGE}/." "${WORK}/stage/app-image/"
cp "${LINUX_DIR}/solarsim-launcher.desktop" "${WORK}/stage/"
cp "${LINUX_DIR}/net.notaglitch.SolarSimCivLauncher.metainfo.xml" "${WORK}/stage/"
cp "${LINUX_DIR}/net.notaglitch.SolarSimCivLauncher.xml" "${WORK}/stage/"
cp "${ASSETS_DIR}/solarsim-launcher-icon.svg" "${WORK}/stage/"
cp "${ASSETS_DIR}/solarsim-launcher-icon.png" "${WORK}/stage/"
cp "${SCRIPT_DIR}/net.notaglitch.SolarSimCivLauncher.yml" "${WORK}/"

flatpak-builder \
  --force-clean \
  --arch="${FP_ARCH}" \
  --repo="${WORK}/repo" \
  "${WORK}/build-dir" \
  "${WORK}/net.notaglitch.SolarSimCivLauncher.yml"

OUT_FP="${OUT_DIR}/SolarSimCiv-Launcher-${ARCH}-${VERSION}.flatpak"
flatpak build-bundle \
  --arch="${FP_ARCH}" \
  "${WORK}/repo" \
  "${OUT_FP}" \
  net.notaglitch.SolarSimCivLauncher

test -s "${OUT_FP}"
echo "Built Flatpak: ${OUT_FP}"
