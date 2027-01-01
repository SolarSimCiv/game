#!/usr/bin/env bash
set -euo pipefail

# Usage: build-deb.sh <app-image-dir> <version> <arch: x64|arm64> <output-dir>
APP_IMAGE="${1:?app-image dir required}"
VERSION="${2:?version required}"
ARCH="${3:?arch required}"
OUT_DIR="${4:?output dir required}"

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
LINUX_DIR="$(cd "${SCRIPT_DIR}/.." && pwd)"
ASSETS_DIR="$(cd "${LINUX_DIR}/../assets" && pwd)"

DEB_ARCH="amd64"
[[ "${ARCH}" == "arm64" ]] && DEB_ARCH="arm64"
DEB_VER="${VERSION//[^0-9A-Za-z.+~-]/~}"

mkdir -p "${OUT_DIR}"
WORK="$(mktemp -d)"
trap 'rm -rf "${WORK}"' EXIT

PKG_ROOT="${WORK}/pkg"
mkdir -p "${PKG_ROOT}/DEBIAN" \
  "${PKG_ROOT}/opt/solarsim-launcher" \
  "${PKG_ROOT}/usr/bin" \
  "${PKG_ROOT}/usr/share/applications" \
  "${PKG_ROOT}/usr/share/metainfo" \
  "${PKG_ROOT}/usr/share/mime/packages" \
  "${PKG_ROOT}/usr/share/icons/hicolor/scalable/apps" \
  "${PKG_ROOT}/usr/share/icons/hicolor/256x256/apps"

cp -a "${APP_IMAGE}/." "${PKG_ROOT}/opt/solarsim-launcher/"
chmod 0755 "${PKG_ROOT}/opt/solarsim-launcher/bin/SolarSimCivLauncher"

# Update cfg to mark packageFormat=deb cleanly
CFG="${PKG_ROOT}/opt/solarsim-launcher/lib/app/SolarSimCivLauncher.cfg"
if [[ -f "${CFG}" ]]; then
  sed -i 's/-Dsolarsim\.packageFormat=[^ ]*/-Dsolarsim.packageFormat=deb/g' "${CFG}"
fi

ln -s /opt/solarsim-launcher/bin/SolarSimCivLauncher "${PKG_ROOT}/usr/bin/solarsim-launcher"
cp "${LINUX_DIR}/solarsim-launcher.desktop" "${PKG_ROOT}/usr/share/applications/net.notaglitch.SolarSimCivLauncher.desktop"
cp "${LINUX_DIR}/net.notaglitch.SolarSimCivLauncher.metainfo.xml" "${PKG_ROOT}/usr/share/metainfo/"
cp "${LINUX_DIR}/net.notaglitch.SolarSimCivLauncher.xml" "${PKG_ROOT}/usr/share/mime/packages/"
cp "${ASSETS_DIR}/solarsim-launcher-icon.svg" "${PKG_ROOT}/usr/share/icons/hicolor/scalable/apps/solarsim-launcher.svg"
if command -v python3 >/dev/null 2>&1 && python3 -c "import PIL" 2>/dev/null; then
  python3 -c "from PIL import Image; Image.open('${ASSETS_DIR}/solarsim-launcher-icon.png').resize((256,256)).save('${PKG_ROOT}/usr/share/icons/hicolor/256x256/apps/solarsim-launcher.png')"
else
  cp "${ASSETS_DIR}/solarsim-launcher-icon.png" "${PKG_ROOT}/usr/share/icons/hicolor/256x256/apps/solarsim-launcher.png"
fi

INSTALLED_KB="$(du -sk "${PKG_ROOT}/opt" | awk '{print $1}')"
cat > "${PKG_ROOT}/DEBIAN/control" <<EOF
Package: solarsim-launcher
Version: ${DEB_VER}
Section: games
Priority: optional
Architecture: ${DEB_ARCH}
Installed-Size: ${INSTALLED_KB}
Maintainer: Not a Glitch Studios <support@solarsim.fun>
Homepage: https://solarsim.fun/
Depends: libx11-6, libxext6, libxi6, libxrender1, libxtst6, libasound2t64 | libasound2, libfreetype6, fontconfig, xdg-utils, libpulse0, libatomic1, libstdc++6
Recommends: libsecret-tools
Description: SolarSim Civ CDN Game Launcher
 Official launcher for SolarSim Civ that downloads, verifies, updates,
 and launches the desktop client.
EOF

OUT_DEB="${OUT_DIR}/SolarSimCiv-Launcher-${ARCH}-${VERSION}.deb"
dpkg-deb --build --root-owner-group "${PKG_ROOT}" "${OUT_DEB}"
dpkg-deb --info "${OUT_DEB}" >/dev/null
echo "Built DEB: ${OUT_DEB}"
