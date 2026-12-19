#!/usr/bin/env bash
set -euo pipefail

# Usage: build-snap.sh <app-image-dir> <version> <arch: x64|arm64> <output-dir>
# Needs Ubuntu 24.04 (the release core24 is made from), the core24 snap installed (or CORE24=<its unpacked files>), and
# an up-to-date apt package list. Packs the snap itself, from snapcraft.yaml: GitHub's runners have no snapcraft.
APP_IMAGE="$(cd "${1:?app-image dir required}" && pwd)"
VERSION="${2:?version required}"
ARCH="${3:?arch required}"
OUT_DIR="$(mkdir -p "${4:?output dir required}" && cd "${4}" && pwd)"
CORE24="${CORE24:-/snap/core24/current}"

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
LINUX_DIR="$(cd "${SCRIPT_DIR}/.." && pwd)"
ASSETS_DIR="$(cd "${LINUX_DIR}/../assets" && pwd)"
RECIPE="${SCRIPT_DIR}/snapcraft.yaml"

case "${ARCH}" in
  x64) SNAP_ARCH=amd64 TRIPLET=x86_64-linux-gnu ;;
  arm64) SNAP_ARCH=arm64 TRIPLET=aarch64-linux-gnu ;;
  *) echo "Unknown architecture: ${ARCH}" >&2; exit 1 ;;
esac
BASE_PACKAGES="${CORE24}/usr/share/snappy/dpkg.list"
test -f "${BASE_PACKAGES}" || { echo "No core24 at ${CORE24}: snap install core24" >&2; exit 1; }

WORK="$(mktemp -d)"
trap 'rm -rf "${WORK}"' EXIT
PRIME="${WORK}/prime"
mkdir -p "${PRIME}/meta/gui" "${PRIME}/solarsim-launcher"
chmod 0755 "${PRIME}"

# The recipe's stage-packages and everything they need that core24 doesn't have: apt is told that core24's packages are
# what's installed, so it picks and downloads the rest (nothing is installed on this machine)
mapfile -t PACKAGES < <(sed -n '/stage-packages:/,/^ *[a-z-]*:/s/^ *- *//p' "${RECIPE}" | tr -d '\r')
(( ${#PACKAGES[@]} )) || { echo "No stage-packages in ${RECIPE}" >&2; exit 1; }
mkdir -p "${WORK}/debs/partial"
awk -v arch="${SNAP_ARCH}" '$1 == "ii" {
  sub(/:.*/, "", $2)
  if ($4 == arch || $4 == "all")
    printf "Package: %s\nStatus: install ok installed\nVersion: %s\nArchitecture: %s\nMaintainer: core24\nDescription: core24\n\n", $2, $3, $4
}' "${BASE_PACKAGES}" > "${WORK}/status"
apt-get -qq -y --download-only --no-install-recommends \
  -o Dir::State::status="${WORK}/status" -o Dir::State::extended_states="${WORK}/extended_states" \
  -o Dir::Cache::archives="${WORK}/debs" -o Dir::Cache::pkgcache= -o Dir::Cache::srcpkgcache= \
  -o APT::Architecture="${SNAP_ARCH}" -o APT::Architectures="${SNAP_ARCH}" -o Debug::NoLocking=true -o APT::Sandbox::User= \
  install "${PACKAGES[@]}"
for deb in "${WORK}"/debs/*.deb; do
  # core24's own copy stays the one in use, even where apt would have brought in a newer one
  if grep -qxF "Package: $(dpkg-deb -f "${deb}" Package)" "${WORK}/status"; then continue; fi
  echo "Adding $(basename "${deb}")"
  dpkg-deb -x "${deb}" "${PRIME}"
done
rm -rf "${PRIME}"/usr/share/{man,lintian,bug} "${PRIME}"/etc/{init.d,default}

cp -a "${APP_IMAGE}/." "${PRIME}/solarsim-launcher/"
chmod 0755 "${PRIME}/solarsim-launcher/bin/SolarSimCivLauncher"
sed -i 's/-Dsolarsim\.packageFormat=[^ ]*/-Dsolarsim.packageFormat=snap/g' \
  "${PRIME}/solarsim-launcher/lib/app/SolarSimCivLauncher.cfg"
sed 's|^Icon=.*|Icon=${SNAP}/meta/gui/icon.png|' "${LINUX_DIR}/solarsim-launcher.desktop" > "${PRIME}/meta/gui/solarsim-launcher.desktop"
cp "${ASSETS_DIR}/solarsim-launcher-icon.png" "${PRIME}/meta/gui/icon.png"

# snap.yaml is the recipe without its build steps
{
  sed -e '/^parts:/,$d' -e "s/@SNAPVER@/${VERSION}/g" -e "s/@TRIPLET@/${TRIPLET}/g" -e 's/\r$//' "${RECIPE}"
  printf 'architectures:\n  - %s\n' "${SNAP_ARCH}"
} > "${PRIME}/meta/snap.yaml"

OUT_SNAP="${OUT_DIR}/SolarSimCiv-Launcher-${ARCH}-${VERSION}.snap"
mksquashfs "${PRIME}" "${OUT_SNAP}" -noappend -comp xz -no-xattrs -all-root >/dev/null

test -s "${OUT_SNAP}"
echo "Built Snap: ${OUT_SNAP}"
