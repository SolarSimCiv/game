#!/usr/bin/env bash
set -euo pipefail

export DEVKITPRO="${DEVKITPRO:-/opt/devkitpro}"
export DEVKITPPC="${DEVKITPPC:-$DEVKITPRO/devkitPPC}"
export PATH="$DEVKITPPC/bin:$DEVKITPRO/tools/bin:$PATH"

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
ROOT="$(cd "$SCRIPT_DIR/../.." && pwd)"
SRC_C="$ROOT/console/build/generated/teavm/c"
HAL_INC="$ROOT/console/hal/include"
HAL_SRC="$ROOT/console/hal/src"
WII_SRC="$ROOT/console/wii/src"
BEARSSL_DIR="$ROOT/console/wii/third_party/bearssl"
ASSETS="$ROOT/app/src/main/assets"
OUT="$ROOT/console/build/wii"
DIST="$ROOT/dist/wii/apps/solarsimciv"

mkdir -p "$OUT" "$OUT/bearssl" "$DIST"
cd "$OUT"

# Embed fallback fonts (SSTTypwRg.TTF / SSTTypwBd.TTF) so UI always renders even without SD assets
bin2s "$ASSETS/fonts/SSTTypwRg.TTF" > "$OUT/font_regular_ttf.s"
bin2s "$ASSETS/fonts/SSTTypwBd.TTF" > "$OUT/font_bold_ttf.s"
powerpc-eabi-as -o "$OUT/font_regular_ttf.o" "$OUT/font_regular_ttf.s"
powerpc-eabi-as -o "$OUT/font_bold_ttf.o" "$OUT/font_bold_ttf.s"

# Patch bare #define _XOPEN_SOURCE -> _XOPEN_SOURCE 700 so newlib time.h defines struct tm/gmtime_r
sed 's/^#define _XOPEN_SOURCE$/#define _XOPEN_SOURCE 700/' "$SRC_C/all.c" > "$OUT/all_patched.c"

CPU="-mrvl -mcpu=750 -meabi -mhard-float -ffunction-sections -fdata-sections"
COMMON="$CPU ${WII_EXTRA:-} -DWII_LOG_VERSION=\"${WII_LOG_VERSION:-development}\" -DGEKKO -DWII -DHAVE_OGC -DHB_HAVE_BEARSSL -I$HAL_INC -I$DEVKITPRO/libogc/include -I$DEVKITPRO/portlibs/ppc/include -I$DEVKITPRO/portlibs/ppc/include/freetype2 -I$BEARSSL_DIR/inc -I$BEARSSL_DIR/src"

if [ ! -f "$OUT/all.o" ] || [ -n "$(find "$SRC_C" -newer "$OUT/all.o" -name '*.[ch]' -print -quit)" ]; then
    echo "[Wii] Compiling TeaVM C (SolarSimCiv ~71k LOC)..."
    # Java whole numbers wrap around when they overflow; without these flags the compiler assumes they never do
    # (numbers then turn into the wrong text, in saves and online play)
    # GCC 15 and later drop the end of the function that prepares Java's CRC32 table, so the game crashes as it starts
    nocrc=-fno-optimize-crc; powerpc-eabi-gcc $nocrc -E -x c /dev/null >/dev/null 2>&1 || nocrc=
    powerpc-eabi-gcc $COMMON -Os -fwrapv $nocrc -ffp-contract=off -fno-strict-aliasing -w -std=gnu11 -include "$HAL_INC/hb_hal.h" -iquote "$SRC_C" -c "$OUT/all_patched.c" -o "$OUT/all.o"
else
    echo "[Wii] Reusing cached all.o"
fi

# Build BearSSL static library (cached in $OUT/bearssl/libbearssl.a)
BEARSSL_LIB="$OUT/bearssl/libbearssl.a"
if [ ! -f "$BEARSSL_LIB" ]; then
    echo "[Wii] Compiling BearSSL 0.6 static library..."
    BR_OBJS=""
    for cfile in $(find "$BEARSSL_DIR/src" -name '*.c' | sort); do
        rel="${cfile#$BEARSSL_DIR/src/}"
        obj="$OUT/bearssl/${rel//\//_}.o"
        powerpc-eabi-gcc $CPU -Os -std=gnu11 -w -I"$BEARSSL_DIR/inc" -I"$BEARSSL_DIR/src" -c "$cfile" -o "$obj"
        BR_OBJS="$BR_OBJS $obj"
    done
    powerpc-eabi-ar rcs "$BEARSSL_LIB" $BR_OBJS
fi

echo "[Wii] Compiling shared HAL + Wii GX backend..."
OBJS="$OUT/all.o $OUT/font_regular_ttf.o $OUT/font_bold_ttf.o"
for f in hb_input_queue.c hb_path.c hb_grad.c hb_draw.c hb_soft.c hb_font.c hb_png.c hb_http.c hb_gzip.c hb_modpow.c hb_sock.c; do
    o="$OUT/${f%.c}.o"
    powerpc-eabi-gcc $COMMON -O2 -std=gnu11 -Wall -Wno-unused-function -c "$HAL_SRC/$f" -o "$o"
    OBJS="$OBJS $o"
done
for f in wii_log.c wii_platform.c wii_gfx.c wii_input.c wii_audio.c wii_net.c wii_http.c; do
    o="$OUT/${f%.c}.o"
    powerpc-eabi-gcc $COMMON -O2 -std=gnu11 -Wall -Wno-unused-function -c "$WII_SRC/$f" -o "$o"
    OBJS="$OBJS $o"
done

echo "[Wii] Linking solarsimciv.elf..."
powerpc-eabi-gcc $CPU -Wl,--gc-sections \
    -L"$DEVKITPRO/libogc/lib/wii" -L"$DEVKITPRO/portlibs/ppc/lib" \
    $OBJS "$BEARSSL_LIB" \
    -lvorbisfile -lvorbis -logg -lfreetype -lpng16 -lbz2 -lbrotlidec -lbrotlicommon -lz \
    -laesnd -lfat -lwiiuse -lbte -logc -lm \
    -o "$OUT/solarsimciv.elf"

elf2dol "$OUT/solarsimciv.elf" "$DIST/boot.dol"
powerpc-eabi-size "$OUT/solarsimciv.elf"
ls -lh "$DIST/boot.dol"
