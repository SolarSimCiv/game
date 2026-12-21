#!/bin/sh
# CI: builds the musl game and the Alpine launcher .apk inside an alpine:3.21 container (see windows.yml).
# Environment: ARCH (x64|arm64), TARGET (linux-musl-x64|linux-musl-arm64), JDK_ARCH (amd64|aarch64),
# SKIP_GAME (true to build only the launcher), DISCORD_APP_ID (optional).
set -eu

apk add --no-cache bash curl tar gzip python3 alpine-sdk binutils cmake linux-headers eudev-dev \
  libx11 libxext libxi libxrender libxtst alsa-lib freetype fontconfig font-dejavu xdg-utils
# Prefer Alpine's openjdk25 if packaged, otherwise fetch BellSoft Liberica JDK 25 for musl
if apk add --no-cache openjdk25 2>/dev/null; then
  JAVA_HOME="/usr/lib/jvm/java-25-openjdk"
else
  case "$JDK_ARCH" in aarch64) BELL_ARCH=arm ;; *) BELL_ARCH=x86 ;; esac
  JDK_URL="$(curl -fsSL "https://api.bell-sw.com/v1/liberica/releases?version-feature=25&version-modifier=latest&os=linux-musl&arch=${BELL_ARCH}&bitness=64&package-type=tar.gz&bundle-type=jdk" \
    | python3 -c 'import json,re,sys; d=json.load(sys.stdin); print(max(d, key=lambda r: [int(n) for n in re.findall(r"\d+", r["version"])])["downloadUrl"])')"
  mkdir -p /opt/jdk25
  curl -fsSL "$JDK_URL" | tar -xz -C /opt/jdk25 --strip-components=1
  JAVA_HOME="/opt/jdk25"
fi
export JAVA_HOME PATH="$JAVA_HOME/bin:$PATH"
git config --global --add safe.directory /w 2>/dev/null || true
# gradle/gradle-daemon-jvm.properties asks for a JetBrains Java 21 that Gradle can only download as a glibc build,
# which can't run here: Gradle and every toolchain use the musl JDK above instead (this is a throwaway CI checkout)
rm -f gradle/gradle-daemon-jvm.properties
GRADLE_JDK="-Porg.gradle.java.installations.auto-download=false -Porg.gradle.java.installations.paths=$JAVA_HOME"
chmod +x gradlew installer/linux/alpine/build-alpine.sh
# the modding SDK (solarsim-api, solarsim-sandbox) into this container's local Maven repository
# Alpine's musl JDK is installed above, so the SDK does not need the Foojay JVM
# auto-provisioning plugin. Strip that optional resolver only in the temporary
# downloaded SDK checkout; never modify the pinned upstream SDK source.
SDK_DIR="${SOLARSIM_SDK_SRC:-$HOME/.solarsim-sdk-src}"
SDK_INSTALLER=".github/scripts/install-solarsim-sdk.sh"
# The SDK installer obtains the pinned source. If it fails during plugin
# resolution, remove the optional resolver from the same checkout and retry.
if ! sh "$SDK_INSTALLER" $GRADLE_JDK; then
  test -f "$SDK_DIR/settings.gradle.kts"
  sed -i '/^plugins {$/,/^}$/d' "$SDK_DIR/settings.gradle.kts"
  (cd "$SDK_DIR" && ./gradlew :solarsim-api:publishToMavenLocal :solarsim-sandbox:publishToMavenLocal \
    -PskipIntellijPlugin=true --no-daemon --no-configuration-cache $GRADLE_JDK)
fi

if [ "${SKIP_GAME:-false}" != "true" ]; then
  ./gradlew :desktop:test --tests '*DesktopGamepadsTest' :desktop:packageDesktop -PsolarSimTarget="$TARGET" -PrequireDiscordSdk=false -PrequireGamepad=true --no-daemon $GRADLE_JDK
  test -f desktop/build/jpackage/SolarSimCiv/lib/app/libsolarsim_gamepad.so
  VER="$(sed -n 's/.*versionName[[:space:]]*=[[:space:]]*"\([^"]*\)".*/\1/p' app/build.gradle.kts | head -n1)"
  python3 scripts/generate_cdn_manifest.py --input desktop/build/jpackage/SolarSimCiv --version "$VER" --target "$TARGET" --output "desktop/build/cdn/$TARGET"
fi

./gradlew :launcher:test :launcher:packageDesktop -PsolarSimTarget="$TARGET" -PsolarSimPackageFormat=apk --no-daemon $GRADLE_JDK
LVER="$(sed -n 's/.*VERSION[[:space:]]*=[[:space:]]*"\([^"]*\)".*/\1/p' launcher/src/main/java/net/notaglitch/launcher/LauncherMain.java | head -n1)"
APP_IMG="launcher/build/jpackage/SolarSimCivLauncher"
OUT="launcher/build/distributions"
mkdir -p "$OUT" launcher/build/meta
./installer/linux/alpine/build-alpine.sh "$APP_IMG" "$LVER" "$ARCH" "$OUT"

# The package must install cleanly on Alpine and run on musl
APK_FILE="$OUT/SolarSimCiv-Launcher-musl-${ARCH}-${LVER}.apk"
apk add --allow-untrusted "$APK_FILE"
test -x /usr/bin/solarsim-launcher
ldd /opt/solarsim-launcher/bin/SolarSimCivLauncher | grep -q musl

BIN_SHA="$(sha256sum "$APP_IMG/bin/SolarSimCivLauncher" | awk '{print $1}')"
JAR_SHA="$(sha256sum "$APP_IMG/lib/app/solarsim-launcher.jar" | awk '{print $1}')"
printf '{"target":"%s","version":"%s","binarySha256":"%s","jarSha256":"%s"}\n' "$TARGET" "$LVER" "$BIN_SHA" "$JAR_SHA" > "launcher/build/meta/${TARGET}.launcher.json"
