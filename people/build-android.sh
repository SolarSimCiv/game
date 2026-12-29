#!/usr/bin/env bash
# Builds "people/out/People Creator.apk" with the Android SDK's own tools (ANDROID_HOME) and JDK 17 or later, signed with
# the key in SIGNING_STORE_FILE, SIGNING_STORE_PASSWORD, SIGNING_KEY_ALIAS and SIGNING_KEY_PASSWORD.
set -euo pipefail
cd "$(dirname "$0")"
BT="$ANDROID_HOME/build-tools/36.0.0"; JAR="$ANDROID_HOME/platforms/android-36/android.jar"; B=build-android
# the game's own release certificate
WANT=c32d43fd248eeccb05b2f68c50adfc8215f9713e4fa13dbbcbc223d3a0f84737
rm -rf "$B"; mkdir -p "$B/classes" "$B/dex" out
"$BT/aapt2" compile --dir android/res -o "$B/res.zip"
"$BT/aapt2" link -o "$B/a.apk" -I "$JAR" --manifest android/AndroidManifest.xml "$B/res.zip"
find art shared android -name '*.java' -print0 | xargs -0 javac --release 17 -nowarn -encoding UTF-8 -d "$B/classes" -cp "$JAR"
find "$B/classes" -name '*.class' -print0 | xargs -0 "$BT/d8" --release --min-api 24 --lib "$JAR" --output "$B/dex"
(cd "$B/dex" && zip -q ../a.apk classes.dex)
"$BT/zipalign" -f -P 16 4 "$B/a.apk" "$B/b.apk"
"$BT/apksigner" sign --ks "$SIGNING_STORE_FILE" --ks-pass env:SIGNING_STORE_PASSWORD --ks-key-alias "$SIGNING_KEY_ALIAS" --key-pass env:SIGNING_KEY_PASSWORD --v4-signing-enabled false --out "out/People Creator.apk" "$B/b.apk"
"$BT/zipalign" -c -P 16 4 "out/People Creator.apk"
"$BT/apksigner" verify --print-certs "out/People Creator.apk" | tee "$B/certs.txt"
grep -q "certificate SHA-256 digest: $WANT" "$B/certs.txt" || { echo "::error::Not signed with the game's key"; exit 1; }
"$BT/aapt2" dump badging "out/People Creator.apk" | grep -E "^(package|application-label:|launchable-activity|uses-permission|minSdk|targetSdk)"
