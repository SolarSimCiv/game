#!/usr/bin/env bash
# Open a packaged Mac app the way a double-click does, and fail unless it is still running after 15 seconds.
#   check-mac-app-starts.sh path/to/Name.app [app arguments...]
set -euo pipefail
APP="$(cd "${1:?usage: $0 <app bundle>}" && pwd -P)"
shift
EXE="$APP/Contents/MacOS/$(basename "$APP" .app)"
LOG="$(mktemp)"
running() { ps -axo pid=,command= | awk -v e="$EXE" '{p = $1; sub(/^ *[0-9]+ +/, "")} index($0, e) == 1 {print p}'; }
# as the launcher starts the game; without this it only shows its "checking for updates" window
open -n --env "_JAVA_OPTIONS=${_JAVA_OPTIONS:-}" --env SOLARSIM_CDN_LAUNCHER=1 --stdout "$LOG" --stderr "$LOG" "$APP" --args "$@"
sleep 3
for _ in $(seq 1 12); do
  if [ -z "$(running)" ]; then
    echo "$(basename "$APP") quit at startup:" >&2
    cat "$LOG" >&2
    exit 1
  fi
  sleep 1
done
kill $(running) 2>/dev/null || true
if grep -q '^Exception in thread' "$LOG"; then
  echo "$(basename "$APP") stayed open but reported an error:" >&2
  cat "$LOG" >&2
  exit 1
fi
echo "$(basename "$APP") starts and stays running"
cat "$LOG"
