# mpv-build (edde746) license boundary

- Upstream: https://github.com/edde746/mpv-build @ 61272b9b325b530b179dbe7e7ec6a48a5d7ca4f3
- Build is always GPL (FFmpeg --enable-gpl, mpv -Dgpl=true); upstream has no LGPL variant.
- Kotlin helpers (GpuVoPolicy, MediaCodecQuery, GlCapabilities, MpvPlaceholderSurface, VideoRectPolicy) derive from Plezy: GPL-3.0.
- JNI glue partly from libmpv-android: MIT. See upstream platforms/android/lib/NOTICE.
- Consequence: shipping this AAR makes the distributed APK GPL-3.0 (source offer required). Needs lead sign-off before full integration.
- No prebuilt binaries are used; everything is built from pinned sources via build.sh.
- minSdk of the AAR is 25.
