#!/usr/bin/env bash
set -euo pipefail

# Usage: build-dmg.sh <app-bundle-path> <version> <arch: arm64|x64> <output-dir>
APP_BUNDLE="${1:?app bundle path required}"
VERSION="${2:?version required}"
ARCH="${3:?arch required}"
OUT_DIR="${4:?output dir required}"

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ASSETS_DIR="$(cd "${SCRIPT_DIR}/../assets" && pwd)"

mkdir -p "${OUT_DIR}"
WORK_DIR="$(mktemp -d)"
trap 'rm -rf "${WORK_DIR}"' EXIT

APP_NAME="$(basename "${APP_BUNDLE}")"
if [[ ! -d "${APP_BUNDLE}" ]]; then
  echo "Missing macOS app bundle: ${APP_BUNDLE}" >&2
  exit 1
fi

# Verify ad-hoc signature before packaging
codesign --force --deep --sign - "${APP_BUNDLE}"
codesign --verify --deep --strict "${APP_BUNDLE}"

# Produce portable .zip for in-app macOS self-updates
ZIP_PATH="${OUT_DIR}/SolarSimCiv-Launcher-macOS-${ARCH}-${VERSION}.zip"
rm -f "${ZIP_PATH}"
ditto -c -k --sequesterRsrc --keepParent "${APP_BUNDLE}" "${ZIP_PATH}"

# Build .icns for volume icon
ICONSET="${WORK_DIR}/vol.iconset"
mkdir -p "${ICONSET}"
for s in 16 32 64 128 256 512; do
  sips -z "${s}" "${s}" "${ASSETS_DIR}/solarsim-launcher-icon.png" --out "${ICONSET}/icon_${s}x${s}.png" >/dev/null
  s2=$((s * 2))
  if [[ "${s2}" -le 1024 ]]; then
    sips -z "${s2}" "${s2}" "${ASSETS_DIR}/solarsim-launcher-icon.png" --out "${ICONSET}/icon_${s}x${s}@2x.png" >/dev/null
  fi
done
iconutil -c icns "${ICONSET}" -o "${WORK_DIR}/vol.icns"

STAGE="${WORK_DIR}/dmg-stage"
mkdir -p "${STAGE}"
ditto "${APP_BUNDLE}" "${STAGE}/${APP_NAME}"
cp "${SCRIPT_DIR}/README-Gatekeeper.txt" "${STAGE}/First-Launch-Help.txt"

DMG_PATH="${OUT_DIR}/SolarSimCiv-Launcher-macOS-${ARCH}-${VERSION}.dmg"
rm -f "${DMG_PATH}"

if command -v create-dmg >/dev/null 2>&1; then
  create-dmg \
    --volname "SolarSim Civ Launcher" \
    --volicon "${WORK_DIR}/vol.icns" \
    --background "${ASSETS_DIR}/dmg-background.png" \
    --window-pos 200 120 \
    --window-size 660 400 \
    --icon-size 112 \
    --icon "${APP_NAME}" 175 188 \
    --icon "First-Launch-Help.txt" 330 330 \
    --hide-extension "${APP_NAME}" \
    --app-drop-link 495 188 \
    --no-internet-enable \
    "${DMG_PATH}" \
    "${STAGE}"
else
  ln -s /Applications "${STAGE}/Applications"
  hdiutil create -volname "SolarSim Civ Launcher" -srcfolder "${STAGE}" -ov -format UDZO "${DMG_PATH}"
fi

test -s "${DMG_PATH}"
test -s "${ZIP_PATH}"
echo "Built macOS DMG: ${DMG_PATH}"
echo "Built macOS ZIP: ${ZIP_PATH}"
