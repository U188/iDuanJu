#!/usr/bin/env bash
# Reproducible libmpv (edde746/mpv-build) build for iDuanJu MPV spike.
# Source-only: never uses artifacts.json prebuilts. arm64-v8a first.
# License: entire output is GPL-3.0 (no LGPL variant upstream); see LICENSE_NOTES.md.
# Usage: build.sh [download|build|package|aar|all]   (steps run serially, timed)
set -euo pipefail

UPSTREAM=https://github.com/edde746/mpv-build
PIN=61272b9b325b530b179dbe7e7ec6a48a5d7ca4f3
NDK_VER=29.0.14206865
ARCH=${ARCH:-arm64}
WORK=${MPV_WORK:-$HOME/mpv-spike-work/edde746-mpv-build}
export MPV_ANDROID_SDK=${MPV_ANDROID_SDK:-$HOME/android-sdk-pinned}
export ANDROID_HOME=${ANDROID_HOME_AAR:-/opt/antigem/android-sdk}
LOG=${MPV_LOG:-$HOME/mpv-spike-work/timings.log}

step() { local n=$1; shift; local t0=$(date +%s); echo "== $n start $(date -u +%FT%TZ)" | tee -a "$LOG"; "$@"; local t1=$(date +%s); echo "== $n done $((t1-t0))s" | tee -a "$LOG"; }

checkout() {
  test -d "$WORK/.git" || git clone --filter=blob:none "$UPSTREAM" "$WORK"
  git -C "$WORK" fetch -q origin "$PIN" || true
  git -C "$WORK" checkout -q "$PIN"
  [ "$(git -C "$WORK" rev-parse HEAD)" = "$PIN" ] || { echo "pin mismatch" >&2; exit 1; }
  grep -q "^ndk=$NDK_VER" "$WORK/toolchain/android.txt" || { echo "ndk pin changed" >&2; exit 1; }
  test -d "$MPV_ANDROID_SDK/ndk/$NDK_VER" || { echo "missing NDK $NDK_VER in $MPV_ANDROID_SDK" >&2; exit 1; }
  local here; here=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
  for p in "$here"/patches/*.patch; do
    [ -e "$p" ] || continue
    if git -C "$WORK" apply --check "$p" 2>/dev/null; then git -C "$WORK" apply "$p"; echo "applied $(basename "$p")";
    elif git -C "$WORK" apply -R --check "$p" 2>/dev/null; then echo "already applied $(basename "$p")";
    else echo "patch does not apply: $p" >&2; exit 1; fi
  done
}

do_download() { cd "$WORK" && bash platforms/android/include/download-sdk.sh && bash platforms/android/download.sh; }
do_build()    { cd "$WORK" && bash platforms/android/build.sh --arch "$ARCH"; }
do_package()  { cd "$WORK" && bash platforms/android/package.sh --arch "$ARCH"; }
do_aar()      { cd "$WORK" && echo "sdk.dir=$MPV_ANDROID_SDK" > platforms/android/lib/local.properties; local rc=0; bash platforms/android/lib/build-aar.sh --tarballs dist/release -- --no-daemon "-Pmpv.abis=${AAR_ABIS:-arm64-v8a}" "-Pandroid.aapt2FromMavenOverride=${AAPT2_OVERRIDE:-$MPV_ANDROID_SDK/aapt2-host/aapt2}" || rc=$?; (cd platforms/android/lib && ./gradlew --stop || true); return $rc; }

main() {
  checkout
  case "${1:-all}" in
    download) step download do_download ;;
    build)    step build do_build ;;
    package)  step package do_package ;;
    aar)      step aar do_aar ;;
    all)      step download do_download; step build do_build; step package do_package; step aar do_aar ;;
    *) echo "usage: $0 [download|build|package|aar|all]" >&2; exit 2 ;;
  esac
}
main "$@"
