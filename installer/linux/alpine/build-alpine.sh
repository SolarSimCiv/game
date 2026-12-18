#!/usr/bin/env bash
set -euo pipefail

# Usage: build-alpine.sh <app-image-dir> <version> <arch: x64|arm64> <output-dir>
APP_IMAGE="$(cd "${1:?app-image dir required}" && pwd)"
VERSION="${2:?version required}"
ARCH="${3:?arch required}"
OUT_DIR="$(mkdir -p "${4:?output dir required}" && cd "${4}" && pwd)"

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
LINUX_DIR="$(cd "${SCRIPT_DIR}/.." && pwd)"
ASSETS_DIR="$(cd "${LINUX_DIR}/../assets" && pwd)"

APK_ARCH="x86_64"
[[ "${ARCH}" == "arm64" ]] && APK_ARCH="aarch64"

# Convert e.g. 0.8.8c8 -> 0.8.8_alpha8 and 0.8.8c8.1 -> 0.8.8_alpha8_p1 (Alpine pkgver format: no dot after a
# suffix's number, and _p sorts 0.8.8_alpha8 < 0.8.8_alpha8_p1 < 0.8.8_alpha9)
if [[ "${VERSION}" =~ ^([0-9]+\.[0-9]+\.[0-9]+)c([0-9]+)(\.([0-9]+))?$ ]]; then
  APK_VER="${BASH_REMATCH[1]}_alpha${BASH_REMATCH[2]}"
  if [[ -n "${BASH_REMATCH[4]}" ]]; then
    APK_VER="${APK_VER}_p${BASH_REMATCH[4]}"
  fi
else
  APK_VER="${VERSION//[^0-9.]/}"
fi

WORK="$(mktemp -d)"
trap 'rm -rf "${WORK}"' EXIT

sed -e "s|@APKVER@|${APK_VER}|g" \
    -e "s|@VERSION@|${VERSION}|g" \
    -e "s|@APKARCH@|${APK_ARCH}|g" \
    -e "s|@APP_IMAGE@|${APP_IMAGE}|g" \
    -e "s|@LINUX_DIR@|${LINUX_DIR}|g" \
    -e "s|@ASSETS_DIR@|${ASSETS_DIR}|g" \
    "${SCRIPT_DIR}/APKBUILD.in" > "${WORK}/APKBUILD"

export HOME="${WORK}/home"
mkdir -p "${HOME}/.abuild" "${WORK}/packages"
if [[ ! -f "${HOME}/.abuild/abuild.conf" ]]; then
  abuild-keygen -a -n >/dev/null
  # abuild indexes the package it signs only with a trusted key; as root (the CI container) trust it directly
  # (abuild-keygen -i goes through doas, which the container doesn't have)
  if [[ "$(id -u)" == 0 ]]; then cp "${HOME}"/.abuild/*.rsa.pub /etc/apk/keys/; fi
fi

(cd "${WORK}" && abuild -F -r -P "${WORK}/packages")
BUILT="$(find "${WORK}/packages" -name '*.apk' -print -quit)"
test -s "${BUILT}"
OUT_APK="${OUT_DIR}/SolarSimCiv-Launcher-musl-${ARCH}-${VERSION}.apk"
cp "${BUILT}" "${OUT_APK}"
echo "Built Alpine APK: ${OUT_APK}"
