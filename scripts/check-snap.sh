#!/usr/bin/env bash
# Check that a launcher snap can open: every library in it (and in the game, if given) finds what it needs in the snap
# or core24, and, installed for real, its window comes up.
#
#   check-snap.sh <launcher snap> [game folder]        (installs and removes the snap: for CI or a throwaway system)
#   CORE24=<unpacked core24> check-snap.sh --libraries-only <launcher snap> [game folder]
set -euo pipefail
LIBRARIES_ONLY=
if [[ "$1" == --libraries-only ]]; then LIBRARIES_ONLY=1; shift; fi
SNAP_FILE="$(realpath "${1:?launcher snap required}")"
GAME="${2:+$(realpath "$2")}"
CORE24="$(realpath "${CORE24:-/snap/core24/current}")"
WORK="$(mktemp -d)"
trap 'rm -rf "${WORK}"' EXIT
export SNAP="${WORK}/snap"
unsquashfs -q -n -d "${SNAP}" "${SNAP_FILE}" >/dev/null

case "$(sed -n '/^architectures:/{n;s/^ *- *//p}' "${SNAP}/meta/snap.yaml")" in
  amd64) TRIPLET=x86_64-linux-gnu LOADER=ld-linux-x86-64.so.2 ;;
  arm64) TRIPLET=aarch64-linux-gnu LOADER=ld-linux-aarch64.so.1 ;;
  *) echo "No known architecture in the snap's snap.yaml" >&2; exit 1 ;;
esac
# the library path the snap itself sets, not one that would make the check pass
SNAP_PATH="$(sed -n 's/^ *LD_LIBRARY_PATH: *//p' "${SNAP}/meta/snap.yaml")"
SNAP_PATH="$(sed -e 's/:*\$SNAP_LIBRARY_PATH//' -e "s|\$SNAP|${SNAP}|g" <<< "${SNAP_PATH}")"

bad=0
problem() { echo "  $1"; bad=1; }
# core24's own loader, so nothing on this machine counts: a library found outside the snap, the game and core24 is missing
check() { # file, Java's library folder
  local out
  out="$("${CORE24}/usr/lib/${TRIPLET}/${LOADER}" --inhibit-cache \
    --library-path "${SNAP_PATH}:$2:$2/server:${CORE24}/usr/lib/${TRIPLET}" --list "$1" 2>&1)" || true
  while read -r line; do problem "$(basename "$1"): ${line#"$1: "}"; done < <(
    grep -E "not found|cannot open|error while loading" <<< "${out}" || true
    awk -v ok="^(${SNAP}|${CORE24}${GAME:+|${GAME}})/" '$2 == "=>" && $3 ~ /^\// && $3 !~ ok { print $1 " => not in the snap or core24" }' <<< "${out}")
}
check_tree() { # folder, Java's library folder
  local count=0 file
  while read -r file; do
    [[ "$(head -c 4 "${file}" | tr -d '\0')" == $'\x7fELF' ]] || continue
    check "${file}" "$2"; count=$((count + 1))
  done < <(find "$1" -type f \( -name '*.so*' -o -perm -u+x \))
  (( count )) || problem "no programs or libraries in $1"
  echo "Checked ${count} files in $(basename "$1")"
}
check_tree "${SNAP}" "${SNAP}/solarsim-launcher/lib/runtime/lib"
if [[ -n "${GAME}" ]]; then check_tree "${GAME}" "${GAME}/lib/runtime/lib"; fi
# Java opens these by name while running, so no file lists them
for lib in libfontconfig.so.1 libXrandr.so.2 libXinerama.so.1; do
  IFS=: read -ra folders <<< "${SNAP_PATH}:${CORE24}/usr/lib/${TRIPLET}"
  found=; for folder in "${folders[@]}"; do [[ -n "${folder}" && -e "${folder}/${lib}" ]] && found=1; done
  [[ -n "${found}" ]] || problem "${lib}: not in the snap or core24"
done
if (( bad )); then echo "The snap is missing libraries, so the launcher or the game can't run" >&2; exit 1; fi
echo "Every library the snap needs is in it or in core24"
[[ -z "${LIBRARIES_ONLY}" ]] || exit 0

NAME=solarsim-launcher
export DISPLAY=:97
Xvfb "${DISPLAY}" -screen 0 1280x800x24 -ac >/dev/null 2>&1 & XVFB=$!
LAUNCHER=
finish() {
  [[ -z "${LAUNCHER}" ]] || kill "${LAUNCHER}" 2>/dev/null || true
  sudo snap remove --purge "${NAME}" >/dev/null 2>&1 || true
  kill "${XVFB}" 2>/dev/null || true
  rm -rf "${WORK}"
}
trap finish EXIT
sudo snap install --dangerous "${SNAP_FILE}"
snap run "${NAME}" > "${WORK}/launcher.log" 2>&1 & LAUNCHER=$!
for _ in $(seq 60); do
  if xwininfo -root -tree 2>/dev/null | grep -q '"SolarSim Civ'; then
    sleep 5  # still there once its first screen is drawn
    if kill -0 "${LAUNCHER}" 2>/dev/null; then echo "The installed snap opens its window"; exit 0; fi
  fi
  kill -0 "${LAUNCHER}" 2>/dev/null || break
  sleep 1
done
echo "The installed snap did not open its window:" >&2
tail -40 "${WORK}/launcher.log" >&2
exit 1
