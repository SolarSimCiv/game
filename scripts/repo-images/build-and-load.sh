#!/usr/bin/env bash
# Build the repo tool images on a fast machine (Pulsar's WSL) and load them on pluto,
# so solarsim-publish-repos doesn't reinstall its tools on every run.
#   bash scripts/repo-images/build-and-load.sh [ssh-host]
set -euo pipefail
host=${1:-andromeda@pluto}
cd "$(dirname "$0")"
for name in fedora arch alpine fdroid; do
  docker build --pull -q -t "solarsim-repo-$name" -f "Dockerfile.$name" . >/dev/null
  echo "built solarsim-repo-$name ($(docker image inspect -f '{{.Size}}' "solarsim-repo-$name" | awk '{printf "%d MB", $1/1048576}'))"
done
docker save solarsim-repo-fedora solarsim-repo-arch solarsim-repo-alpine solarsim-repo-fdroid | gzip -1 \
  | ssh "$host" 'sudo -n docker load'
