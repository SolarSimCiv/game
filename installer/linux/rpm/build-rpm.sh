#!/usr/bin/env bash
set -euo pipefail

# Usage: build-rpm.sh <app-image-dir> <version> <arch: x64|arm64> <output-dir>
APP_IMAGE="$(cd "${1:?app-image dir required}" && pwd)"
VERSION="${2:?version required}"
ARCH="${3:?arch required}"
OUT_DIR="$(mkdir -p "${4:?output dir required}" && cd "${4}" && pwd)"

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
LINUX_DIR="$(cd "${SCRIPT_DIR}/.." && pwd)"
ASSETS_DIR="$(cd "${LINUX_DIR}/../assets" && pwd)"

RPM_ARCH="x86_64"
[[ "${ARCH}" == "arm64" ]] && RPM_ARCH="aarch64"
RPM_VER="${VERSION//[^0-9A-Za-z._]/_}"

TOPDIR="$(mktemp -d)"
trap 'rm -rf "${TOPDIR}"' EXIT
mkdir -p "${TOPDIR}"/{BUILD,RPMS,SOURCES,SPECS,SRPMS}

rpmbuild -bb \
  --target "${RPM_ARCH}" \
  --define "_topdir ${TOPDIR}" \
  --define "_solarsim_version ${RPM_VER}" \
  --define "_appimage_dir ${APP_IMAGE}" \
  --define "_linux_dir ${LINUX_DIR}" \
  --define "_assets_dir ${ASSETS_DIR}" \
  "${SCRIPT_DIR}/solarsim-launcher.spec"

BUILT_RPM="$(find "${TOPDIR}/RPMS" -name '*.rpm' -print -quit)"
test -s "${BUILT_RPM}"
OUT_RPM="${OUT_DIR}/SolarSimCiv-Launcher-${ARCH}-${VERSION}.rpm"
cp "${BUILT_RPM}" "${OUT_RPM}"
rpm -qpi "${OUT_RPM}" >/dev/null
echo "Built RPM: ${OUT_RPM}"
