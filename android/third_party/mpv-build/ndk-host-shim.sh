#!/usr/bin/env bash
# Make Google's x86-64-only Linux NDK usable on an aarch64 Linux host by swapping its
# host programs for Ubuntu's arm64 LLVM (same approach as AntiGem android-setup.sh step_ndk).
# NDK sysroot, libc++ and compiler-rt runtime libraries stay the NDK's own.
# Usage: ndk-host-shim.sh <ndk-dir> <llvm-major>   e.g. ~/android-sdk-pinned/ndk/29.0.14206865 20
# Deviation note: NDK 29 ships clang 21; Ubuntu 24.04 arm64 offers clang 20 at most.
set -euo pipefail
N=${1:?ndk dir}; major=${2:?llvm major}
T=$N/toolchains/llvm/prebuilt/linux-x86_64
L=/usr/lib/llvm-$major/bin
[ -x "$L/clang" ] || { echo "missing $L/clang (apt install clang-$major lld-$major llvm-$major)" >&2; exit 1; }
if [ -f "$N/.idj-llvm" ]; then echo "already shimmed: $(cat $N/.idj-llvm)"; exit 0; fi
NR=$(ls -d $T/lib/clang/[0-9]* | head -1)
[ -d "$NR/lib/linux" ] || { echo "no Android runtime libs in $NR" >&2; exit 1; }
R=$T/lib/clang/antigem
rm -rf "$R"; mkdir -p "$R"
ln -s "$(ls -d /usr/lib/llvm-$major/lib/clang/*/include | head -1)" "$R/include"
ln -s "$NR/lib" "$R/lib"
[ -d "$NR/share" ] && ln -s "$NR/share" "$R/share"
for f in "$T"/bin/*; do
  n=$(basename "$f")
  case $n in clang|clang-[0-9]*|clang++) continue ;; esac
  if [ -L "$f" ] || head -c 4 "$f" 2>/dev/null | grep -q ELF; then
    rm -f "$f"; [ -x "$L/$n" ] && ln -s "$L/$n" "$f"
  fi
done
rm -f "$T/bin/clang" "$T/bin/clang++" "$T"/bin/clang-[0-9]*
for c in clang clang++; do
  cat > "$T/bin/$c" <<EOF
#!/bin/sh
# iDuanJu ndk-host-shim: Ubuntu arm64 $c-$major with this NDK's runtime libraries and sysroot
link=1
for a in "\$@"; do case "\$a" in -c|-S|-E|-M|-MM|-fsyntax-only) link=0 ;; esac; done
if [ \$link = 1 ]; then
  exec $L/$c -resource-dir $R --sysroot=$T/sysroot --rtlib=compiler-rt --unwindlib=libunwind "\$@"
fi
exec $L/$c -resource-dir $R --sysroot=$T/sysroot "\$@"
EOF
  chmod 755 "$T/bin/$c"
done
ln -sf clang "$T/bin/clang-$major"
for t in ld ld.lld lld; do ln -sf "$L/ld.lld" "$T/bin/$t"; done
rm -rf "$T"/lib/lib*.so* "$T"/lib/python3* "$T/python3" "$T/musl" "$T/libexec" "$N/prebuilt/linux-x86_64" "$N/simpleperf"
echo "llvm-$major ($($L/clang --version | head -1))" > "$N/.idj-llvm"
echo "shimmed $N -> $(cat $N/.idj-llvm)"
