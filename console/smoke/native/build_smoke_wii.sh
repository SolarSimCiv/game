#!/usr/bin/env bash
set -euo pipefail
export DEVKITPRO=/opt/devkitpro
export DEVKITPPC=/opt/devkitpro/devkitPPC
export PATH="/opt/devkitpro/devkitPPC/bin:/opt/devkitpro/tools/bin:/opt/devkitpro/portlibs/ppc/bin:$PATH"

SRC_C="$(cygpath -u "$1")"
NAT_C="$(cygpath -u "$2")"
OUT_D="$(cygpath -u "$3")"
mkdir -p "$OUT_D"
cd "$OUT_D"

# Copy updated teavm_rt headers in case definitions.h changed
cp "$(cygpath -u "$2")/../../hal/teavm_rt/"* "$SRC_C/" 2>/dev/null || true

FLAGS="-DGEKKO -D__wii__ -std=gnu11 -mrvl -mcpu=750 -meabi -mhard-float -Os -ffunction-sections -fdata-sections -Wall -Wno-unused-variable -Wno-unused-function -Wno-unused-but-set-variable -include $NAT_C/smoke_bridge.h -iquote $SRC_C -I/opt/devkitpro/libogc/include"
# Strip bare _XOPEN_SOURCE from all.c so newlib keeps POSIX 2008 time declarations
sed 's/^#define _XOPEN_SOURCE$/#define _XOPEN_SOURCE 700/' "$SRC_C/all.c" > "$OUT_D/all_patched.c"
powerpc-eabi-gcc $FLAGS -c "$OUT_D/all_patched.c" -o all.o
powerpc-eabi-gcc $FLAGS -c "$NAT_C/smoke_wii.c" -o smoke_wii.o
powerpc-eabi-gcc -DGEKKO -mrvl -mcpu=750 -meabi -mhard-float -Wl,--gc-sections -Wl,-Map,smoke.map all.o smoke_wii.o -L/opt/devkitpro/libogc/lib/wii -lwiiuse -lbte -lfat -logc -lm -o smoke.elf
elf2dol smoke.elf smoke.dol
powerpc-eabi-size smoke.elf
ls -lh smoke.dol
