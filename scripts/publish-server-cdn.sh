#!/usr/bin/env bash
# Point self-updating servers at a release that is already on the SolarSim CDN.
# Usage: sudo scripts/publish-server-cdn.sh 0.9.0
#
# Servers up to 0.8.8c8.8 (the Linux updater, its service agent and the AMP template) only understand versions with a c
# part. A version without one, such as 0.9.0, is therefore announced as 0.9.0c0, from a folder of that name holding the same
# files. Newer servers read 0.9.0c0 as 0.9.0 and use the release's own folder. Other versions are announced as they are.
set -euo pipefail
version="${1:?usage: $0 <version>}"
root="${SOLARSIM_CDN_ROOT:-/srv/solarsim-cdn}"
if [[ ! "$version" =~ ^([0-9]+\.[0-9]+\.[0-9]+)(c[0-9]+(\.[0-9]+)?)?(-[0-9]+)?$ ]]; then
  echo "Invalid server release version: $version" >&2
  exit 2
fi
feed="$version"
[[ -n "${BASH_REMATCH[2]:-}" ]] || feed="${BASH_REMATCH[1]}c0${BASH_REMATCH[4]:-}"
case $version in 0.*) folder=releases/alpha;; *) folder=releases;; esac
release_dir="$root/$folder/$version"
[[ -f "$release_dir/SHA256SUMS" ]] || { echo "No release in $release_dir" >&2; exit 2; }
for file in SolarSimServer.jar solarsim-install.sh solarsim update-linux.sh auto-update-on-start.sh solarsim-agent.py; do
  sum="$(awk -v n="$file" '$2 == n {print $1}' "$release_dir/SHA256SUMS")"
  [[ "$sum" =~ ^[0-9a-f]{64}$ && -f "$release_dir/$file" && "$(sha256sum < "$release_dir/$file" | cut -d' ' -f1)" == "$sum" ]] || {
    echo "$file is missing in $release_dir or doesn't match its SHA256SUMS" >&2
    exit 2
  }
done

if [[ "$feed" != "$version" ]]; then
  feed_dir="$root/$folder/$feed"
  install -d -m 755 "$feed_dir"
  for path in "$release_dir"/*; do
    file="$(basename "$path")"
    [[ -f "$path" && "$file" != RELEASE && "$file" != SHA256SUMS ]] || continue
    ln -f "$path" "$feed_dir/$file" 2>/dev/null || cp -pf "$path" "$feed_dir/$file"
  done
  printf '%s\n' "$feed" > "$feed_dir/RELEASE.tmp"
  # the release's checksums, its new RELEASE, and what only this folder has (the Android file under its announced name)
  {
    awk '$2 != "RELEASE"' "$release_dir/SHA256SUMS"
    printf '%s  RELEASE\n' "$(sha256sum < "$feed_dir/RELEASE.tmp" | cut -d' ' -f1)"
    [[ ! -f "$feed_dir/SHA256SUMS" ]] || awk 'NR == FNR {seen[$2]; next} $2 != "RELEASE" && !($2 in seen)' "$release_dir/SHA256SUMS" "$feed_dir/SHA256SUMS"
  } > "$feed_dir/SHA256SUMS.tmp"
  chmod 644 "$feed_dir/RELEASE.tmp" "$feed_dir/SHA256SUMS.tmp"
  mv -f "$feed_dir/RELEASE.tmp" "$feed_dir/RELEASE"
  mv -f "$feed_dir/SHA256SUMS.tmp" "$feed_dir/SHA256SUMS"
  # AMP and older servers look at releases/<version>
  [[ "$folder" == releases || -e "$root/releases/$feed" ]] || ln -s "alpha/$feed" "$root/releases/$feed"
fi
install -d -m 755 "$root/server"
temporary="$root/server/.latest.$$.link"
ln -s "../$folder/$feed" "$temporary"
mv -Tf "$temporary" "$root/server/latest"
echo "Servers now update to $version"
[[ "$feed" == "$version" ]] || echo "Announced to them as $feed"
