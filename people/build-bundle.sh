#!/usr/bin/env bash
# Builds "people/out/People Creator.aab" for Google Play from what build-android.sh has just built, signed with the same key.
# BUNDLETOOL: Google's bundletool-all jar.
set -euo pipefail
cd "$(dirname "$0")"
BT="$ANDROID_HOME/build-tools/36.0.0"; JAR="$ANDROID_HOME/platforms/android-36/android.jar"; B="${BUILD:-build-android}"
WANT="${SIGNING_CERT:-c32d43fd248eeccb05b2f68c50adfc8215f9713e4fa13dbbcbc223d3a0f84737}"
tool() { java -cp "$BUNDLETOOL" com.android.tools.build.bundletool.BundleToolMain "$@"; }
rm -rf "$B/aab" "$B/base.zip" "$B/app.aab"; mkdir -p "$B/aab/manifest" "$B/aab/dex" out
"$BT/aapt2" link --proto-format -o "$B/proto.apk" -I "$JAR" --manifest android/AndroidManifest.xml --auto-add-overlay "$B/res.zip"
(cd "$B/aab" && jar xf ../proto.apk && mv AndroidManifest.xml manifest/ && cp ../dex/classes.dex dex/ && jar --create --no-manifest --file ../base.zip manifest dex res resources.pb)
tool build-bundle --modules="$B/base.zip" --output="$B/app.aab"
tool validate --bundle="$B/app.aab" > /dev/null
jarsigner -keystore "$SIGNING_STORE_FILE" -storepass:env SIGNING_STORE_PASSWORD -keypass:env SIGNING_KEY_PASSWORD -sigalg SHA256withRSA -digestalg SHA-256 \
  -signedjar "out/People Creator.aab" "$B/app.aab" "$SIGNING_KEY_ALIAS" > /dev/null
jarsigner -verify "out/People Creator.aab" | grep "jar verified"
keytool -printcert -jarfile "out/People Creator.aab" | tr -d ':' | tr 'A-F' 'a-f' | grep "$WANT" > /dev/null || { echo "::error::The bundle is not signed with the game's key"; exit 1; }
tool dump manifest --bundle="out/People Creator.aab" | grep -oE '(package|android:(versionCode|versionName|minSdkVersion|targetSdkVersion))="[^"]*"'
