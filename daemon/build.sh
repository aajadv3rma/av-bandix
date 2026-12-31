#!/bin/sh
# Rebuilds app/src/main/assets/avbandix-daemon from the unmodified upstream source
# (qcom-bandlockd v5.0.1, GPL-3.0). Requires zig (pip install ziglang).
cd "$(dirname "$0")"
${ZIG:-zig} cc --target=aarch64-linux-musl -O2 -nostdlib -static -fno-stack-protector \
  -fno-builtin -fno-sanitize=all -Wl,-e,_start -s -o ../app/src/main/assets/avbandix-daemon qcom-bandlockd.c
cp qcom-bandlockd.c ../app/src/main/assets/daemon-source.c
cp ../LICENSE ../app/src/main/assets/LICENSE.txt
