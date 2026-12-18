#!/usr/bin/env bash
# Build the repo tool images on a fast machine (Pulsar's WSL) and load them on pluto,
# so solarsim-publish-repos doesn't reinstall its tools on every run.
#   bash scripts/repo-images/build-and-load.sh [ssh-host]
# Works with Docker or Podman. Images go one at a time: a multi-image Podman export
# loads into Docker as one image under every name.
set -euo pipefail
host=${1:-andromeda@pluto}
cd "$(dirname "$0")"
tmp=$(mktemp -d); trap 'rm -rf "$tmp"' EXIT
for name in fedora arch alpine fdroid; do
  docker build --pull -q -t "solarsim-repo-$name" -f "Dockerfile.$name" . >/dev/null
  ref=$(docker image ls --format '{{.Repository}}:{{.Tag}}' | grep -m1 "solarsim-repo-$name:latest")
  docker save --format docker-archive -o "$tmp/$name.tar" "$ref" 2>/dev/null || docker save -o "$tmp/$name.tar" "$ref"
  gzip -1 -c "$tmp/$name.tar" | ssh "$host" "gunzip -c | sudo -n docker load -q >/dev/null &&
    { [ $ref = solarsim-repo-$name:latest ] || { sudo -n docker tag $ref solarsim-repo-$name:latest && sudo -n docker rmi $ref >/dev/null; }; }"
  rm -f "$tmp/$name.tar"
  echo "loaded solarsim-repo-$name on $host"
done
