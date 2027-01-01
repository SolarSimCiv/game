#!/usr/bin/env bash
# Builds the console game without a screen for Linux (or WSL). See README.md
set -euo pipefail
cd "$(dirname "$0")/.."
out="${1:-build/nettest}"
src=build/generated/teavm/c
mkdir -p "$out"
grep -q ConsoleNetCheck "$src/all.txt" "$src/main.c" || { echo "Run: ./gradlew -PnetCheck :console:overlayTeaVmRuntime"; exit 1; }
# every native function the game could call does nothing unless it is really there
python3 - > "$out/hb_stubs.c" <<'PY'
import re
src = open('hal/include/hb_hal.h').read()
print('#include "hb_hal.h"')
for ret, name, args in re.findall(r'^(void|int32_t|int64_t|float|const char\*) (hb_\w+)\(([^;]*)\);', src, re.M):
    if name.startswith('hb_sock_'): continue
    args = ', '.join(a if a == 'void' else a + ' __attribute__((unused))' for a in re.sub(r'\s+', ' ', args).split(', '))
    print('__attribute__((weak)) %s %s(%s) {%s}' % (ret, name, args, '' if ret == 'void' else ' return 0; '))
PY
sed 's/^#define _XOPEN_SOURCE$/#define _XOPEN_SOURCE 700/' "$src/all.c" > "$out/all.c"
extra="${HB_CFLAGS:-}"
echo 'int32_t hb_check_script(void* out, int32_t cap); int32_t hb_check_shot(const void* file); void hb_check_input(int32_t kind, float a, float b);' | cat hal/include/hb_hal.h - > "$out/all.h"
rm -rf "$out/c" && cp -r "$src" "$out/c"
[ -e "$out/c/c/n/n/s" ] || ln -s S "$out/c/c/n/n/s" # generated on Windows, where the two are one folder
# GCC 15 and later drop the end of the function that prepares Java's CRC32 table, so the game crashes as it starts
nocrc=-fno-optimize-crc; gcc $nocrc -E -x c /dev/null >/dev/null 2>&1 || nocrc=
gcc ${HB_OPT:--O2} -fwrapv $nocrc -ffp-contract=off -fno-strict-aliasing -w -std=gnu11 -D_GNU_SOURCE -include "$out/all.h" -iquote "$out/c" -c "$out/all.c" -o "$out/all.o" &
for f in hal/src/hb_{gzip,modpow,sock,http,draw,soft,path,grad,font_stb,png_stb,input_queue}.c nettest/native/hb_linux.c nettest/native/hb_linux_gfx.c "$out/hb_stubs.c"; do
    gcc -DHB_ASSETS_DIR="\"$(cd .. && pwd)/app/src/main/assets\"" -O2 -g -Wall $extra -D_GNU_SOURCE -Ihal/include -c "$f" -o "$out/$(basename "${f%.c}").o"
done
wait %1
gcc -rdynamic $extra "$out"/all.o "$out"/hb_*.o -lm -lpthread -lrt -o "$out/nettest"
echo "$out/nettest"
