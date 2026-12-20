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
