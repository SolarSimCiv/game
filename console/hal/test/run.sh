#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../../.."
out="$(mktemp -d)"
trap 'rm -rf "$out"' EXIT
gcc -std=gnu11 -O1 -Wall -Wextra -D_GNU_SOURCE -Iconsole/hal/include \
  console/hal/test/hal_unit_test.c \
  console/hal/src/hb_input_queue.c console/hal/src/hb_gzip.c console/hal/src/hb_path.c \
  -lm -o "$out/hal-unit-tests"
"$out/hal-unit-tests"
gcc -std=gnu11 -O1 -Wall -Wextra -Iconsole/hal/include console/hal/test/remote_test.c -lm -o "$out/remote-test"
"$out/remote-test"
gcc -std=gnu11 -O1 -g -fsanitize=address,undefined -Wall -Wextra -Wno-unused-function -D_GNU_SOURCE -Iconsole/hal/include \
  console/hal/test/shape_keep_test.c console/hal/src/hb_path.c console/hal/src/hb_grad.c console/hal/src/hb_soft.c \
  -lm -o "$out/shape-keep-test"
ASAN_OPTIONS=detect_leaks=0 "$out/shape-keep-test"
