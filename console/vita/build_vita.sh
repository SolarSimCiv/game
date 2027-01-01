#!/usr/bin/env bash
set -euo pipefail
export VITASDK="${VITASDK:-/usr/local/vitasdk}"
export PATH="$VITASDK/bin:$PATH"

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
ROOT="$(cd "$SCRIPT_DIR/../.." && pwd)"
SRC_C="$ROOT/console/build/generated/teavm/c"
HAL_INC="$ROOT/console/hal/include"
HAL_SRC="$ROOT/console/hal/src"
CERTS="$ROOT/console/hal/certs/roots.pem"
VITA_SRC="$ROOT/console/vita/src"
ASSETS="$ROOT/app/src/main/assets"
OUT="$ROOT/console/build/vita"
DIST="$ROOT/dist/vita"

mkdir -p "$OUT" "$DIST" "$OUT/stage/sce_sys/livearea/contents"
cd "$OUT"

if [ ! -f "$OUT/livearea/icon0.png" ] && command -v python3 >/dev/null 2>&1; then
    python3 "$ROOT/console/vita/packaging/make_livearea.py" "$OUT/livearea" || true
fi

sed 's/^#define _XOPEN_SOURCE$/#define _XOPEN_SOURCE 700/' "$SRC_C/all.c" > "$OUT/all_patched.c"

COMMON="-D__vita__ -std=gnu11 -ffunction-sections -fdata-sections -I$HAL_INC -I$VITASDK/arm-vita-eabi/include/freetype2"

if [ ! -f "$OUT/all.o" ] || [ -n "$(find "$SRC_C" -newer "$OUT/all.o" -name '*.[ch]' -print -quit)" ]; then
    echo "[Vita] Compiling TeaVM C (SolarSimCiv ~71k LOC)..."
    # Java whole numbers wrap around when they overflow; without these flags the compiler assumes they never do
    # (numbers then turn into the wrong text, in saves and online play)
    # GCC 15 and later drop the end of the function that prepares Java's CRC32 table, so the game crashes as it starts
    nocrc=-fno-optimize-crc; arm-vita-eabi-gcc $nocrc -E -x c /dev/null >/dev/null 2>&1 || nocrc=
    arm-vita-eabi-gcc $COMMON -Os -fwrapv $nocrc -ffp-contract=off -fno-strict-aliasing -w -include "$HAL_INC/hb_hal.h" -iquote "$SRC_C" -c "$OUT/all_patched.c" -o "$OUT/all.o"
else
    echo "[Vita] Reusing cached all.o"
fi

echo "[Vita] Compiling shared HAL + vita2d/SceGxm backend..."
OBJS="$OUT/all.o"
for f in hb_input_queue.c hb_path.c hb_grad.c hb_draw.c hb_soft.c hb_font.c hb_png.c hb_http.c hb_gzip.c hb_modpow.c hb_sock.c; do
    o="$OUT/${f%.c}.o"
    arm-vita-eabi-gcc $COMMON -O2 -Wall -Wno-unused-function -c "$HAL_SRC/$f" -o "$o"
    OBJS="$OBJS $o"
done
for f in vita_platform.c vita_gfx.c vita_input.c vita_audio.c vita_net.c; do
    o="$OUT/${f%.c}.o"
    arm-vita-eabi-gcc $COMMON -O2 -Wall -Wno-unused-function -c "$VITA_SRC/$f" -o "$o"
    OBJS="$OBJS $o"
done

link_elf() { # $1: how many unused bytes to put behind the code
printf 'const unsigned char hb_vita_pad[%d] = {1};\n' "$1" > "$OUT/vita_pad.c"
arm-vita-eabi-gcc $COMMON -c "$OUT/vita_pad.c" -o "$OUT/vita_pad.o"
arm-vita-eabi-gcc -Wl,--gc-sections -Wl,-q -Wl,--wrap=inet_pton -Wl,--undefined=hb_vita_pad $OBJS "$OUT/vita_pad.o" \
    -lvita2d -lcurl -lssl -lcrypto -lzstd -lpthread \
    -lvorbisfile -lvorbis -logg -lfreetype -lbz2 -lpng16 -lz \
    -lSceDisplay_stub -lSceGxm_stub -lSceCtrl_stub -lSceTouch_stub -lSceAudio_stub \
    -lScePower_stub -lSceSysmodule_stub -lSceKernelThreadMgr_stub -lSceIofilemgr_stub \
    -lSceRtc_stub -lSceCommonDialog_stub -lSceIme_stub -lSceNet_stub -lSceNetCtl_stub \
    -lSceHttp_stub -lSceSsl_stub -lScePgf_stub -lScePvf_stub -lSceAppMgr_stub \
    -lSceGxm_stub -lm -o "$OUT/solarsimciv.elf"
}

# vita-elf-create puts a few KB of its own between the code and the data. When the code happens to end just before
# the data begins there is no room for that and it crashes; some bytes more move the data on to the next page.
made=
for pad in 4 8192 16384 32768; do
    echo "[Vita] Linking solarsimciv.elf (padding $pad)..."
    link_elf "$pad"
    if vita-elf-create "$OUT/solarsimciv.elf" "$OUT/solarsimciv.velf"; then made=1; break; fi
done
[ -n "$made" ] || { echo "vita-elf-create failed with every padding"; exit 1; }
vita-make-fself -s "$OUT/solarsimciv.velf" "$OUT/stage/eboot.bin"
# 0.8.8c8.6 -> 00.88, the only form the Vita knows
VER="$(sed -n 's/.*versionName = "\([0-9]*\)\.\([0-9]\)\.\([0-9]\).*/\1 \2\3/p' "$ROOT/app/build.gradle.kts" | head -1)"
vita-mksfoex -s TITLE_ID=SSCV00001 -s APP_VER="$(printf '%02d.%s' $VER)" "SolarSim Civ" "$OUT/stage/sce_sys/param.sfo"

# Pack VPK with LiveArea, bundled root CAs, fonts, prompts, trader_lines.txt, tech_icons.txt, and *.ogg
PACK_ARGS=(
    -s sce_sys/param.sfo
    -b eboot.bin
    -a "$ROOT/console/vita/packaging/template.xml=sce_sys/livearea/contents/template.xml"
    -a "$ASSETS/fonts/SSTTypwRg.TTF=assets/fonts/SSTTypwRg.TTF"
    -a "$ASSETS/fonts/SSTTypwBd.TTF=assets/fonts/SSTTypwBd.TTF"
    -a "$ASSETS/trader_lines.txt=assets/trader_lines.txt"
    -a "$ASSETS/tech_icons.txt=assets/tech_icons.txt"
    -a "$ASSETS/prompts/vita=assets/prompts/vita"
    -a "$ASSETS/prompts/key=assets/prompts/key"
)
[ -f "$OUT/livearea/icon0.png" ] && PACK_ARGS+=(-a "$OUT/livearea/icon0.png=sce_sys/icon0.png")
[ -f "$OUT/livearea/pic0.png" ] && PACK_ARGS+=(-a "$OUT/livearea/pic0.png=sce_sys/pic0.png")
[ -f "$OUT/livearea/bg.png" ] && PACK_ARGS+=(-a "$OUT/livearea/bg.png=sce_sys/livearea/contents/bg.png")
[ -f "$OUT/livearea/startup.png" ] && PACK_ARGS+=(-a "$OUT/livearea/startup.png=sce_sys/livearea/contents/startup.png")
[ -f "$CERTS" ] || { echo "$CERTS is missing: the game could not use the internet"; exit 1; }
PACK_ARGS+=(-a "$CERTS=assets/certs.pem")
for ogg in "$ASSETS"/*.ogg; do
    [ -f "$ogg" ] && PACK_ARGS+=(-a "$ogg=assets/$(basename "$ogg")")
done

echo "[Vita] Packing SolarSimCiv.vpk..."
cd "$OUT/stage"
vita-pack-vpk "${PACK_ARGS[@]}" "$DIST/SolarSimCiv.vpk"

arm-vita-eabi-size "$OUT/solarsimciv.elf"
ls -lh "$DIST/SolarSimCiv.vpk"
