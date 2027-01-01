#!/usr/bin/env bash
set -euo pipefail

# Usage: build-appimage.sh <app-image-dir> <version> <arch: x64|arm64> <output-dir>
APP_IMAGE="$(cd "${1:?app-image dir required}" && pwd)"
VERSION="${2:?version required}"
ARCH="${3:?arch required}"
OUT_DIR="$(mkdir -p "${4:?output dir required}" && cd "${4}" && pwd)"

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
LINUX_DIR="$(cd "${SCRIPT_DIR}/.." && pwd)"
ASSETS_DIR="$(cd "${LINUX_DIR}/../assets" && pwd)"

AI_ARCH="x86_64"
[[ "${ARCH}" == "arm64" ]] && AI_ARCH="aarch64"

WORK="$(mktemp -d)"
trap 'rm -rf "${WORK}"' EXIT

APPDIR="${WORK}/SolarSimCivLauncher.AppDir"
mkdir -p "${APPDIR}/usr" "${APPDIR}/usr/share/metainfo" "${APPDIR}/usr/share/mime/packages"
cp -a "${APP_IMAGE}/." "${APPDIR}/usr/"
chmod 0755 "${APPDIR}/usr/bin/SolarSimCivLauncher"

if [[ -f "${APPDIR}/usr/lib/app/SolarSimCivLauncher.cfg" ]]; then
  sed -i 's/-Dsolarsim\.packageFormat=[^ ]*/-Dsolarsim.packageFormat=appimage/g' \
    "${APPDIR}/usr/lib/app/SolarSimCivLauncher.cfg"
fi

cat > "${APPDIR}/AppRun" <<'EOF'
#!/usr/bin/env sh
HERE="$(dirname "$(readlink -f "$0")")"
exec "${HERE}/usr/bin/SolarSimCivLauncher" "$@"
EOF
chmod 0755 "${APPDIR}/AppRun"

cp "${LINUX_DIR}/solarsim-launcher.desktop" "${APPDIR}/net.notaglitch.SolarSimCivLauncher.desktop"
sed -i 's|^Exec=.*|Exec=AppRun %u|' "${APPDIR}/net.notaglitch.SolarSimCivLauncher.desktop"
cp "${LINUX_DIR}/net.notaglitch.SolarSimCivLauncher.metainfo.xml" \
  "${APPDIR}/usr/share/metainfo/net.notaglitch.SolarSimCivLauncher.metainfo.xml"
cp "${LINUX_DIR}/net.notaglitch.SolarSimCivLauncher.xml" "${APPDIR}/usr/share/mime/packages/"
cp "${ASSETS_DIR}/solarsim-launcher-icon.png" "${APPDIR}/solarsim-launcher.png"
ln -s solarsim-launcher.png "${APPDIR}/.DirIcon"

TOOL_BIN="$(command -v appimagetool || true)"
if [[ -z "${TOOL_BIN}" ]]; then
  TOOL_BIN="${WORK}/appimagetool"
  curl -fsSL "https://github.com/AppImage/appimagetool/releases/download/continuous/appimagetool-${AI_ARCH}.AppImage" -o "${TOOL_BIN}"
  chmod 0755 "${TOOL_BIN}"
fi

OUT_AI="${OUT_DIR}/SolarSimCiv-Launcher-${ARCH}-${VERSION}.AppImage"
ARCH="${AI_ARCH}" APPIMAGE_EXTRACT_AND_RUN=1 "${TOOL_BIN}" --no-appstream "${APPDIR}" "${OUT_AI}"
chmod 0755 "${OUT_AI}"
test -s "${OUT_AI}"
echo "Built AppImage: ${OUT_AI}"
