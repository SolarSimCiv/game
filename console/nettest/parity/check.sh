#!/usr/bin/env bash
# Runs the parity mod in the console game built by ../build.sh and compares it with expected.txt, which ParityTest checks on the JVM
set -euo pipefail
cd "$(dirname "$0")"
game="$(realpath "${1:?the nettest program}")"
fail=0
for plat in ${PLATFORMS:-wii vita ios tvos xbox}; do
    home="$(mktemp -d)"
    mkdir -p "$home/mods"
    python3 - "$home/mods/parity.ssmod" <<'PY'
import os, sys, zipfile
with zipfile.ZipFile(sys.argv[1], 'w', zipfile.ZIP_DEFLATED) as z:
    for at, _, files in os.walk('mod'):
        for f in sorted(files):
            p = os.path.join(at, f)
            z.writestr(os.path.relpath(p, 'mod'), open(p, 'rb').read().replace(b'\r\n', b'\n'))
PY
    HB_PLAT=$plat HB_FAST=1 HB_HOME="$home" HB_SCRIPT="frames 1; parity" timeout 100 "$game" > "$home/out.txt" 2>&1 || { echo "$plat: stopped with $?"; tail -5 "$home/out.txt"; fail=1; }
    if diff <(tr -d '\r' < expected.txt) <(grep -aoE '\[(Mod:)?parity\].*' "$home/out.txt"); then echo "$plat: the same"; else fail=1; grep -a "missing" "$home/out.txt" || true; fi
    rm -rf "$home"
done
exit $fail
