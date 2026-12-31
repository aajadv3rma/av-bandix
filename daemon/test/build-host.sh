#!/bin/sh
# TEST ONLY: builds the daemon's real C code against fake_modem.c for this host.
# Usage: build-host.sh <output-binary>
set -e
cd "$(dirname "$0")"
out="$1"
{
  echo 'long sc1(long,long);long sc2(long,long,long);long sc3(long,long,long,long);long sc4(long,long,long,long,long);'
  echo 'long sc5(long,long,long,long,long,long);long sc6(long,long,long,long,long,long,long);'
  sed -e '/^static inline s64 sc[1-6](/d' \
      -e '/^__asm__(".global _start/d' \
      -e 's/^void c_start(u64\*stack){.*$/int main(int argc,char**argv){return run(argc,argv);}/' ../qcom-bandlockd.c
} > "$out.c"
gcc -w -O1 -fno-builtin "$out.c" fake_modem.c -o "$out"
