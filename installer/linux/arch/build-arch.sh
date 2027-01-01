#!/usr/bin/env bash
set -euo pipefail

# Usage: build-arch.sh <app-image-dir> <version> <arch: x64|arm64> <output-dir>
APP_IMAGE="$(cd "${1:?app-image dir required}" && pwd)"
VERSION="${2:?version required}"
ARCH="${3:?arch required}"
OUT_DIR="$(mkdir -p "${4:?output dir required}" && cd "${4}" && pwd)"

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
LINUX_DIR="$(cd "${SCRIPT_DIR}/.." && pwd)"
ASSETS_DIR="$(cd "${LINUX_DIR}/../assets" && pwd)"

PAC_ARCH="x86_64"
[[ "${ARCH}" == "arm64" ]] && PAC_ARCH="aarch64"
PKGVER="${VERSION//[^0-9A-Za-z._]/_}"

WORK="$(mktemp -d)"
trap 'rm -rf "${WORK}"' EXIT
mkdir -p "${WORK}/src/app-image"
cp -a "${APP_IMAGE}/." "${WORK}/src/app-image/"
cp "${LINUX_DIR}/solarsim-launcher.desktop" "${WORK}/src/"
cp "${LINUX_DIR}/net.notaglitch.SolarSimCivLauncher.metainfo.xml" "${WORK}/src/"
cp "${LINUX_DIR}/net.notaglitch.SolarSimCivLauncher.xml" "${WORK}/src/"
cp "${ASSETS_DIR}/solarsim-launcher-icon.svg" "${WORK}/src/"
cp "${ASSETS_DIR}/solarsim-launcher-icon.png" "${WORK}/src/"

sed "s/@PKGVER@/${PKGVER}/g" "${SCRIPT_DIR}/PKGBUILD.in" > "${WORK}/PKGBUILD"
chmod -R a+rX "${WORK}"

if command -v makepkg >/dev/null 2>&1; then
  # makepkg refuses root; use builder user if running as root in container
  if [[ "$(id -u)" -eq 0 ]]; then
    useradd -m builder 2>/dev/null || true
    chown -R builder:builder "${WORK}"
    su - builder -c "cd '${WORK}' && CARCH='${PAC_ARCH}' makepkg -d --nodeps --noextract"
  else
    (cd "${WORK}" && CARCH="${PAC_ARCH}" makepkg -d --nodeps --noextract)
  fi
  BUILT="$(find "${WORK}" -maxdepth 1 -name '*.pkg.tar.zst' -print -quit)"
else
  # Fallback deterministic tar+zstd packager matching pacman package metadata
  PKG_STAGE="${WORK}/pkgroot"
  mkdir -p "${PKG_STAGE}/opt/solarsim-launcher" \
           "${PKG_STAGE}/usr/bin" \
           "${PKG_STAGE}/usr/share/applications" \
           "${PKG_STAGE}/usr/share/metainfo" \
           "${PKG_STAGE}/usr/share/mime/packages" \
           "${PKG_STAGE}/usr/share/icons/hicolor/scalable/apps" \
           "${PKG_STAGE}/usr/share/icons/hicolor/256x256/apps"
  cp -a "${WORK}/src/app-image/." "${PKG_STAGE}/opt/solarsim-launcher/"
  chmod 0755 "${PKG_STAGE}/opt/solarsim-launcher/bin/SolarSimCivLauncher"
  if [[ -f "${PKG_STAGE}/opt/solarsim-launcher/lib/app/SolarSimCivLauncher.cfg" ]]; then
    sed -i 's/-Dsolarsim\.packageFormat=[^ ]*/-Dsolarsim.packageFormat=pacman/g' \
      "${PKG_STAGE}/opt/solarsim-launcher/lib/app/SolarSimCivLauncher.cfg"
  fi
  ln -s /opt/solarsim-launcher/bin/SolarSimCivLauncher "${PKG_STAGE}/usr/bin/solarsim-launcher"
  cp "${WORK}/src/solarsim-launcher.desktop" "${PKG_STAGE}/usr/share/applications/net.notaglitch.SolarSimCivLauncher.desktop"
  cp "${WORK}/src/net.notaglitch.SolarSimCivLauncher.metainfo.xml" "${PKG_STAGE}/usr/share/metainfo/"
  cp "${WORK}/src/net.notaglitch.SolarSimCivLauncher.xml" "${PKG_STAGE}/usr/share/mime/packages/"
  cp "${WORK}/src/solarsim-launcher-icon.svg" "${PKG_STAGE}/usr/share/icons/hicolor/scalable/apps/solarsim-launcher.svg"
  cp "${WORK}/src/solarsim-launcher-icon.png" "${PKG_STAGE}/usr/share/icons/hicolor/256x256/apps/solarsim-launcher.png"
  SIZE_BYTES="$(du -sb "${PKG_STAGE}/opt" "${PKG_STAGE}/usr" | awk '{s+=$1} END{print s}')"
  cat > "${PKG_STAGE}/.PKGINFO" <<EOF
pkgname = solarsim-launcher-bin
pkgbase = solarsim-launcher-bin
pkgver = ${PKGVER}-1
pkgdesc = SolarSim Civ CDN Game Launcher
url = https://solarsim.fun/
builddate = $(date +%s)
packager = Not a Glitch Studios <support@solarsim.fun>
size = ${SIZE_BYTES}
arch = ${PAC_ARCH}
license = custom:Proprietary
provides = solarsim-launcher
conflict = solarsim-launcher
depend = libx11
depend = libxext
depend = libxi
depend = libxrender
depend = libxtst
depend = alsa-lib
depend = freetype2
depend = fontconfig
depend = xdg-utils
depend = libpulse
depend = gcc-libs
optdepend = libsecret: OS keyring credential storage
EOF
  BUILT="${WORK}/solarsim-launcher-bin-${PKGVER}-1-${PAC_ARCH}.pkg.tar.zst"
  tar --zstd -cf "${BUILT}" -C "${PKG_STAGE}" .PKGINFO opt usr
fi

test -s "${BUILT}"
OUT_PKG="${OUT_DIR}/SolarSimCiv-Launcher-${ARCH}-${VERSION}.pkg.tar.zst"
cp "${BUILT}" "${OUT_PKG}"
echo "Built Arch package: ${OUT_PKG}"
