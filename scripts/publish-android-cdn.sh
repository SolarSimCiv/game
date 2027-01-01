#!/usr/bin/env bash
# Publish an already-uploaded, signed Android standalone APK to the SolarSim CDN.
# Usage: sudo scripts/publish-android-cdn.sh 0.9.0 SolarSimCiv-v0.9.0-261231100.apk
#
# Apps up to 0.8.8c8.8 only understand versions with a c part, in the manifest, the address and the file name. A version
# without one, such as 0.9.0, is therefore announced as 0.9.0c0, which all apps count as the same as 0.9.0. The APK is the
# same file, and RELEASE and the release's own folder keep the real version.
set -euo pipefail
version="$1"
apk="$2"
root="${SOLARSIM_CDN_ROOT:-/srv/solarsim-cdn}"
base="$root/android"
case $version in 0.*) release_dir="$root/releases/alpha/$version";; *) release_dir="$root/releases/$version";; esac
prefix="SolarSimCiv-v$version-"

if [[ ! "$version" =~ ^[0-9]+\.[0-9]+\.[0-9]+(c[0-9]+(\.[0-9]+)?)?(-[0-9]+)?$ ]]; then
  echo "Invalid Android release version: $version" >&2
  exit 2
fi
version_code="$(printf '%s' "$apk" | sed -E 's/^.*-([0-9]+)\.apk$/\1/')"
if [[ "$apk" != "$prefix$version_code.apk" || ! "$version_code" =~ ^[0-9]+$ ]]; then
  echo "APK filename must encode matching release version and numeric versionCode" >&2
  exit 2
fi
if (( version_code < 1 || version_code > 2147483647 )); then
  echo "Invalid Android version code" >&2
  exit 2
fi
apk_path="$release_dir/$apk"
if [[ ! -f "$apk_path" || -L "$apk_path" ]]; then
  echo "Upload the signed APK to $release_dir first" >&2
  exit 2
fi
hash="$(sha256sum "$apk_path" | awk '{print $1}')"
sum_file="$release_dir/SHA256SUMS"
if [[ ! -f "$sum_file" ]] || ! grep -Fx "$hash  $apk" "$sum_file" >/dev/null; then
  echo "Release SHA256SUMS is missing or does not match $apk" >&2
  exit 2
fi
if command -v apksigner >/dev/null 2>&1; then
  apksigner verify "$apk_path"
else
  echo "Warning: install apksigner on the CDN host for independent signature verification." >&2
fi

feed="$version"
feed_apk="$apk"
if [[ "$version" =~ ^([0-9]+\.[0-9]+\.[0-9]+)(-[0-9]+)?$ ]]; then
  feed="${BASH_REMATCH[1]}c0${BASH_REMATCH[2]:-}"
  feed_apk="SolarSimCiv-v$feed-$version_code.apk"
  feed_dir="$(dirname "$release_dir")/$feed"
  install -d -m 755 "$feed_dir"
  ln -f "$apk_path" "$feed_dir/$feed_apk" 2>/dev/null || cp -f "$apk_path" "$feed_dir/$feed_apk"
  # the server announces itself from this folder too (publish-server-cdn.sh): keep its lines
  { [[ ! -f "$feed_dir/SHA256SUMS" ]] || awk -v n="$feed_apk" '$2 != n' "$feed_dir/SHA256SUMS"; printf '%s  %s\n' "$hash" "$feed_apk"; } > "$feed_dir/SHA256SUMS.tmp"
  mv -f "$feed_dir/SHA256SUMS.tmp" "$feed_dir/SHA256SUMS"
  # older apps look at releases/<version>
  [[ "$(dirname "$feed_dir")" == "$root/releases" || -e "$root/releases/$feed" ]] || ln -s "alpha/$feed" "$root/releases/$feed"
  chmod 644 "$feed_dir/$feed_apk" "$feed_dir/SHA256SUMS"
fi

target="$base/releases/$version"
install -d -m 755 "$target"
printf '%s %s %s %s\n' "$feed" "$version_code" "$hash" "$feed_apk" > "$target/MANIFEST.tmp"
printf '%s\n' "$version" > "$target/RELEASE.tmp"
chmod 644 "$target/MANIFEST.tmp" "$target/RELEASE.tmp"
mv -f "$target/MANIFEST.tmp" "$target/MANIFEST"
mv -f "$target/RELEASE.tmp" "$target/RELEASE"
temporary="$base/.latest.$$.link"
ln -s "releases/$version" "$temporary"
mv -Tf "$temporary" "$base/latest"
echo "Published Android standalone Alpha $version (build $version_code)"
[[ "$feed" == "$version" ]] || echo "Announced to apps as $feed"
echo "Manifest: $base/latest/MANIFEST"
echo "SHA-256: $hash"
