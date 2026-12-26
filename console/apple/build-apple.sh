#!/usr/bin/env bash
set -euo pipefail

# Builds ad-hoc signed iOS/iPadOS (.ipa) and tvOS (.ipa) bundles via Xcode toolchains on macOS.
# Produces:
#   dist/apple/SolarSimCiv-iOS-iPadOS-adhoc.ipa
#   dist/apple/SolarSimCiv-tvOS-adhoc.ipa

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
ROOT="$(cd "$SCRIPT_DIR/../.." && pwd)"
SRC_C="$ROOT/console/build/generated/teavm/c"
HAL_INC="$ROOT/console/hal/include"
HAL_SRC="$ROOT/console/hal/src"
HAL_THIRD="$ROOT/console/hal/third_party"
APPLE_DIR="$ROOT/console/apple"
APPLE_SRC="$APPLE_DIR/src"
APP_ASSETS="$ROOT/app/src/main/assets"
OUT="$ROOT/console/build/apple"
DIST="$ROOT/dist/apple"

APP_BUILD="$ROOT/app/build.gradle.kts"
VER_NAME="$(grep -oE 'versionName\s*=\s*"[^"]+"' "$APP_BUILD" | head -n1 | sed -E 's/.*"([^"]+)"/\1/' || echo '0.8.8c8.6')"
VER_CODE="$(grep -oE 'versionCode\s*=\s*[0-9]+' "$APP_BUILD" | head -n1 | grep -oE '[0-9]+' || echo '261219100')"
SHORT_VER="$(echo "$VER_NAME" | grep -oE '^[0-9]+\.[0-9]+\.[0-9]+' || echo '0.8.8')"
SIMULATOR_ONLY=0
if [ "${1:-}" = "--simulator" ]; then SIMULATOR_ONLY=1; fi

mkdir -p "$OUT" "$DIST"

build_target() {
    local name="$1"       # ios | tvos
    local sdk="$2"        # iphoneos | appletvos
    local triple="$3"     # arm64-apple-ios15.0 | arm64-apple-tvos15.0
    local plist="$4"
    local ipa_name="$5"
    local work="$OUT/$name"
    local app="$work/Payload/SolarSimCiv.app"

    rm -rf "$work"
    mkdir -p "$work" "$app/assets"

    local cc sdk_path
    cc="$(xcrun --sdk "$sdk" --find clang)"
    sdk_path="$(xcrun --sdk "$sdk" --show-sdk-path)"
    local common="-target $triple -isysroot $sdk_path -I$HAL_INC -I$HAL_THIRD -fobjc-arc -ffp-contract=off -O2"

    echo "[Apple/$name] Compiling Metal shaders..."
    xcrun --sdk "$sdk" metal -c "$APPLE_DIR/shaders.metal" -o "$work/shaders.air"
    xcrun --sdk "$sdk" metallib "$work/shaders.air" -o "$app/default.metallib"

    echo "[Apple/$name] Compiling TeaVM C (main -> teavm_main_entry)..."
    sed 's/^#define _XOPEN_SOURCE$/#define _XOPEN_SOURCE 700/' "$SRC_C/all.c" > "$work/all_patched.c"
    # Java whole numbers wrap around when they overflow: -fwrapv stops the compiler assuming they never do
    "$cc" $common -fwrapv -fno-strict-aliasing -w -std=gnu11 -Dmain=teavm_main_entry -include "$HAL_INC/hb_hal.h" -iquote "$SRC_C" \
        -c "$work/all_patched.c" -o "$work/all.o"

    echo "[Apple/$name] Compiling shared HAL + Apple Metal backend..."
    local objs="$work/all.o"
    for f in hb_input_queue.c hb_path.c hb_grad.c hb_draw.c hb_soft.c hb_font_stb.c hb_png_stb.c hb_http.c hb_gzip.c hb_modpow.c hb_sock.c; do
        "$cc" $common -std=gnu11 -Wall -Wno-unused-function -c "$HAL_SRC/$f" -o "$work/${f%.c}.o"
        objs="$objs $work/${f%.c}.o"
    done
    "$cc" $common -w -std=gnu11 -DSTB_VORBIS_NO_PUSHDATA_API -c "$HAL_THIRD/stb_vorbis.c" -o "$work/stb_vorbis.o"
    objs="$objs $work/stb_vorbis.o"

    for f in apple_platform.m apple_gfx.m apple_input.m apple_audio.m apple_http.m; do
        "$cc" $common -Wall -Wno-unused-function -c "$APPLE_SRC/$f" -o "$work/${f%.m}.o"
        objs="$objs $work/${f%.m}.o"
    done

    echo "[Apple/$name] Linking SolarSimCiv..."
    "$cc" -target "$triple" -isysroot "$sdk_path" -fobjc-arc $objs \
        -framework UIKit -framework Foundation -framework Metal -framework MetalKit \
        -framework QuartzCore -framework GameController -framework AVFoundation -framework CoreGraphics \
        -lm -lz -o "$app/SolarSimCiv"

    cp "$plist" "$app/Info.plist"
    /usr/libexec/PlistBuddy -c "Set :CFBundleShortVersionString $SHORT_VER" "$app/Info.plist" || true
    /usr/libexec/PlistBuddy -c "Set :CFBundleVersion $VER_CODE" "$app/Info.plist" || true
    [ "$name" = tvos-sim ] && /usr/libexec/PlistBuddy -c "Set :CFBundleSupportedPlatforms:0 AppleTVSimulator" "$app/Info.plist"
    # icons: make_icons.py draws them, and the names in Info.plist are the ones actool gives
    local icons="$APPLE_DIR/ios.xcassets" icon_name=AppIcon devices="--target-device iphone --target-device ipad"
    case "$name" in tvos*) icons="$APPLE_DIR/tvos.xcassets"; icon_name=Brand; devices="--target-device tv";; esac
    xcrun --sdk "$sdk" actool "$icons" --compile "$app" --platform "$sdk" --minimum-deployment-target 15.0 \
        --app-icon "$icon_name" $devices --output-partial-info-plist "$work/icons.plist" --errors --warnings
    [ -s "$app/Assets.car" ] || { echo "No icons were made" >&2; exit 1; }
    mkdir -p "$app/assets/fonts" "$app/assets/prompts"
    cp -R "$APP_ASSETS/fonts/." "$app/assets/fonts/"
    [ -d "$APP_ASSETS/prompts/xbox" ] && cp -R "$APP_ASSETS/prompts/xbox" "$app/assets/prompts/xbox"
    [ -d "$APP_ASSETS/prompts/ps5" ] && cp -R "$APP_ASSETS/prompts/ps5" "$app/assets/prompts/ps5"
    [ -d "$APP_ASSETS/prompts/key" ] && cp -R "$APP_ASSETS/prompts/key" "$app/assets/prompts/key"
    [ -f "$APP_ASSETS/trader_lines.txt" ] && cp "$APP_ASSETS/trader_lines.txt" "$app/assets/trader_lines.txt"
    [ -f "$APP_ASSETS/tech_icons.txt" ] && cp "$APP_ASSETS/tech_icons.txt" "$app/assets/tech_icons.txt"
    for ogg in "$APP_ASSETS"/*.ogg; do
        [ -f "$ogg" ] && cp "$ogg" "$app/assets/$(basename "$ogg")"
    done

    local sign_id="${APPLE_SIGN_IDENTITY:--}"
    echo "[Apple/$name] Signing ($sign_id)..."
    codesign --force --deep --sign "$sign_id" --entitlements "$APPLE_DIR/entitlements.plist" "$app"

    echo "[Apple/$name] Packaging $ipa_name..."
    (cd "$work" && zip -qry "$DIST/$ipa_name" Payload)
    ls -lh "$DIST/$ipa_name"
}

if [ "$SIMULATOR_ONLY" = "1" ]; then
    build_target ios-sim iphonesimulator arm64-apple-ios15.0-simulator "$APPLE_DIR/Info-ios.plist" "SolarSimCiv-iOS-Simulator.ipa"
    build_target tvos-sim appletvsimulator arm64-apple-tvos15.0-simulator "$APPLE_DIR/Info-tvos.plist" "SolarSimCiv-tvOS-Simulator.ipa"
else
    build_target ios iphoneos arm64-apple-ios15.0 "$APPLE_DIR/Info-ios.plist" "SolarSimCiv-iOS-iPadOS-adhoc.ipa"
    build_target tvos appletvos arm64-apple-tvos15.0 "$APPLE_DIR/Info-tvos.plist" "SolarSimCiv-tvOS-adhoc.ipa"
fi
