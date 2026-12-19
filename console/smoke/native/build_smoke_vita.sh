#!/usr/bin/env bash
set -euo pipefail
export VITASDK=/usr/local/vitasdk
export PATH="$VITASDK/bin:$PATH"

SRC_C="$(wslpath -u "$1")"
NAT_C="$(wslpath -u "$2")"
OUT_D="$(wslpath -u "$3")"
mkdir -p "$OUT_D"
cd "$OUT_D"

FLAGS="-D__vita__ -std=gnu11 -O2 -ffunction-sections -fdata-sections -Wall -Wno-unused-variable -Wno-unused-function -Wno-unused-but-set-variable -include $NAT_C/smoke_bridge.h -iquote $SRC_C"
sed 's/^#define _XOPEN_SOURCE$/#define _XOPEN_SOURCE 700/' "$SRC_C/all.c" > "$OUT_D/all_patched.c"
arm-vita-eabi-gcc $FLAGS -c "$OUT_D/all_patched.c" -o all.o
arm-vita-eabi-gcc $FLAGS -c "$NAT_C/smoke_vita.c" -o smoke_vita.o
arm-vita-eabi-gcc -Wl,--gc-sections -Wl,-q all.o smoke_vita.o -lSceDisplay_stub -lSceGxm_stub -lSceCtrl_stub -lSceSysmodule_stub -lSceKernelThreadMgr_stub -lSceIofilemgr_stub -lSceRtc_stub -lSceCommonDialog_stub -lm -o smoke.elf
vita-elf-create smoke.elf smoke.velf
vita-make-fself -s smoke.velf eboot.bin
vita-mksfoex -s TITLE_ID=SSCV00099 "SolarSim Smoke" param.sfo
vita-pack-vpk -s param.sfo -b eboot.bin smoke.vpk
arm-vita-eabi-size smoke.elf
ls -lh smoke.vpk
