#!/usr/bin/env bash
# Publish an already-uploaded, signed Android standalone APK to the SolarSim CDN.
# Usage: sudo scripts/publish-android-cdn.sh 0.8.8c7.1 SolarSimCiv-v0.8.8c7.1-261215201.apk
set -euo pipefail
version="$1"
apk="$2"
root="/srv/solarsim-cdn"
base="$root/android"
case $version in 0.*) release_dir="$root/releases/alpha/$version";; *) release_dir="$root/releases/$version";; esac
prefix="SolarSimCiv-v$version-"

if [[ ! "$version" =~ ^[0-9]+\.[0-9]+\.[0-9]+c[0-9]+(\.[0-9]+)?(-[0-9]+)?$ ]]; then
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

target="$base/releases/$version"
install -d -m 755 "$target"
printf '%s %s %s %s\n' "$version" "$version_code" "$hash" "$apk" > "$target/MANIFEST.tmp"
printf '%s\n' "$version" > "$target/RELEASE.tmp"
chmod 644 "$target/MANIFEST.tmp" "$target/RELEASE.tmp"
mv -f "$target/MANIFEST.tmp" "$target/MANIFEST"
mv -f "$target/RELEASE.tmp" "$target/RELEASE"
temporary="$base/.latest.$$.link"
ln -s "releases/$version" "$temporary"
mv -Tf "$temporary" "$base/latest"
echo "Published Android standalone Alpha $version (build $version_code)"
echo "Manifest: $base/latest/MANIFEST"
echo "SHA-256: $hash"
