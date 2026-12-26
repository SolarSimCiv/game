#!/bin/sh
# Builds the SolarSim modding SDK (public repo SolarSimCiv/SolarSim-sdk) into the local Maven repository (~/.m2),
# where the game's Gradle build finds net.notaglitch.solarsim:solarsim-api and solarsim-sandbox.
# Extra arguments are passed to the SDK's Gradle (for example Alpine's JDK flags).
# With SOLARSIM_BUILD_EXAMPLES=1 it also builds the SDK's example mods, which the game's tests then play.
# SOLARSIM_SDK_REF picks the SDK commit, tag or branch; it is pinned so builds stay reproducible.
set -eu

REF="${SOLARSIM_SDK_REF:-8a396bc618973e9f724e519bdb2fc92ff12f4b9b}"
# the version the game's build files ask for: change them together
VERSION="0.2.0-0.8.8c8.7-snapshot4"
DIR="${SOLARSIM_SDK_SRC:-$HOME/.solarsim-sdk-src}"

rm -rf "$DIR"
mkdir -p "$DIR"
curl -fsSL --retry 3 --retry-delay 10 "https://codeload.github.com/SolarSimCiv/SolarSim-sdk/tar.gz/$REF" \
  | tar -xz -C "$DIR" --strip-components=1

cd "$DIR"
chmod +x gradlew
./gradlew :solarsim-api:publishToMavenLocal :solarsim-sandbox:publishToMavenLocal \
  -PskipIntellijPlugin=true -PsdkVersion="$VERSION" --no-daemon --no-configuration-cache "$@"
if [ "${SOLARSIM_BUILD_EXAMPLES:-}" = 1 ]; then
  ./gradlew -p examples buildMod -PskipIntellijPlugin=true --no-daemon --no-configuration-cache "$@"
fi
echo "SolarSim SDK ($REF) installed to the local Maven repository"
