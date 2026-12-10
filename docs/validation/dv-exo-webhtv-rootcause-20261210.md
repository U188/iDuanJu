# DV 源在「项目 Exo」中颜色失调的根因分析（对照 webhtv/webhtv 源码）

> 调研对象：项目 Android（ExoPlayer/Media3 1.5.1 + media3-ffmpeg 解码器，`PlayerView` 使用
> `surface_type="texture_view"`）与 webhtv/webhtv（GPL-3.0；源码已完整提取到 `/tmp/webhtv-main`）。
> 实测源：Dolby Vision Profile 5（`dvhe.05.08`，《八仙》第 3/5 集，3840x1608）；设备 PKG110。
> 已测现象：项目 Exo 路线人物面部发绿、白胡子荧光绿（见 `evidence/dv-20261210/D2-S1-badge-dvp5.png`）；
> 项目 MPV 路线（libplacebo reshape）与 webhtv 的 Exo 均为正常。

## 1. 结论（TL;DR）

项目 Exo 与 webhtv 的 Exo 在 DV 上**存在多处代码级差异**，项目缺少 webhtv 的 DV 色彩管线，
DV P5 源在项目 Exo 路径上没有任何 DV 色彩元数据处理，导致 P5 帧（编码在 BT.2020/PQ + RPU 扩展）
被当作普通 SDR 传入显示路径，色彩失调；webhtv 的 Exo 自带 DV 色彩管线（RPU passthrough +
libdovi/libplacebo 色彩 reshape，以及 DV7/HDR10 fallback 的 ColorInfo 合成），因此正常、清晰度也好。

## 2. 已证代码级差异（webhtv 有 / 项目没有）

### 2a. webhtv：renderer 构建顺序（`ExoUtil.java` `FfmpegRenderersFactory.buildVideoRenderers`）

```java
// ① DV5 GPU/native 渲染器（ExoDv5Native.probe() 可用时必装）
ExoDv5GpuRenderer dv5Renderer = ExoDv5GpuRendererFactory.create(...);
if (dv5Renderer != null) out.add(dv5Renderer);
// ② 标准 MediaCodecVideoRenderer（super.buildVideoRenderers）
// ③ DolbyVisionHdr10FallbackRenderer（DV7/HDR10 fallback）
// ④ FfmpegVideoRenderer（FFmpeg SW 解码扩展）
```

项目 `DecoderCaps.kt#renderers()`：只返回一个 `DefaultRenderersFactory` 子类 + FFmpeg extension
renderer mode，无任何 DV 专用 renderer。

### 2b. webhtv：DV P5 路由（`ExoDv5GpuMappingPolicy`）

- `isProfile5(mime, codecs)`：仅 `mime == "video/dolby-vision"` 且 codecs 首项 `dvhe.05.`/`dvh1.05.`。
- `decide()` 三档：NATIVE_DOLBY_VISION（设备原生 DV 显示+解码器可用）、
  CODEC_TONE_MAP（API>=31 且 codec tone map 被接受）、GPU_MAPPING（API>=26 且各 probe 通过）、
  LEGACY_HDR10_FALLBACK；失败才 UNSUPPORTED。

### 2c. webhtv：`ExoDv5GpuRenderer` 对 DV P5 的具体处理（`ExoDv5GpuRenderer.java`）

- `supportsFormat`：仅当 `!supportsNativeDolbyVision(...)`（设备没有原生 DV 解码器/Display）
  时才接受 DV P5 格式，否则让给标准 MediaCodec 渲染器（在有原生 DV 解码器的设备上本就不 claim）。
- 接受后 `asHeuc(format)`：`mime`→`video/h265`、`codecs`→null、剥 DV CSD
  （`removeDolbyVisionCsd`）；`onQueueInputBuffer` 中 `findRpuNalus` 抽出 RPU NAL
  （`((data.get(start) & 0x7e) >> 1) == 62`）并 `sink.queueRpu(...)`。

### 2d. webhtv：原生 DV 管线的色彩处理（`app/src/main/cpp/exo_dovi_renderer.cpp`，经
`app/src/main/cpp/CMakeLists.txt` 链接 `third_party/exo-dv5-native/prebuilt/<abi>/{libdovi,libplacebo,libshaderc}.a`）

- source 色彩 = BT.2020 / transfer=PQ；target = sRGB；PQ luma 重标（`pl_hdr_rescale`）；
  `color_depth = 10`；RPU（NAL type 62）passthrough 给 DV decoder，由 libdovi 完成 DV 色彩 reshape。
- Java 侧通过 `System.loadLibrary("exo_dovi_renderer")`（`ExoDv5Native.java`）。

### 2e. webhtv：DV7/HDR10 fallback 的 ColorInfo 合成（`ExoUtil.java` `asHdr10`）

```java
ColorInfo color = format.colorInfo == null
    ? new ColorInfo.Builder().setColorSpace(COLOR_SPACE_BT2020)
      .setColorRange(COLOR_RANGE_LIMITED).setColorTransfer(COLOR_TRANSFER_ST2084).build()
    : format.colorInfo.buildUpon()...;
return format.buildUpon().setSampleMimeType(MimeTypes.VIDEO_H265)
    .setCodecs(null).setColorInfo(color).build();
```

### 2f. webhtv 全仓 grep 结论

- 全仓**没有** `setColorTransformInfo` / `setDefaultSurfaceColorTransform` /
  `SurfaceColorTransform` / `SurfaceConfiguration` —— surface 色彩变换不是 webhtv 的方案；
  色彩正确来自 libdovi/libplacebo 的帧级 reshape（DV 管线在 C++ 里完成）。

## 3. 已证项目缺失行为

### 3a. DV 格式 ColorInfo 缺失

实测日志（`/tmp/opencode/dv-run3.log`、`/tmp/opencode/e1_logcat.txt`）：

```
supportsFormat mime=video/dolby-vision codecs=dvhe.05.08 3840x1608 enabled=true native=true accept=true
createDecoder dvhe.05.08 3840x1608 init=0
videoFormat mime=video/dolby-vision codecs=dvhe.05.08 3840x1608 fps=-1.0 transfer=null space=null range=null dvProfile=5
```

### 3b. 项目默认 Exo 渲染管线（`DecoderCaps.kt#renderers()`）缺少 2a-2e 的全部 DV 专用组件

### 3c. 关于窗口色域：已查（不成立的假设，已更正）

- `TechTags.range` 对 DV P5 为 `"DV P5"`（`PlayerTech.kt#TechTags.from`：`dolbyVision && dvProfile in 4..10 -> "DV P$dvProfile"`），
  故 `session.nativeHdr == true`；项目 `PlayerWindow.kt` 的
  `applyWindowColorMode(w, !usingMpv && ((sdrToHdr && !failed) || nativeHdr))`
  对 DV 源会传 `true`，即设 `COLOR_MODE_WIDE_COLOR_GAMUT`。
- webhtv 全仓 grep 无任何 `Window#setColorMode`，但这不是色彩失调的直接原因
  （项目反而为 DV 源做了宽色域）。

## 4. 各差异点的判断（按可能性排序）

1. **项目 Exo 默认渲染管线缺少 webhtv 的 DV 色彩管线**（DV5 渲染器 / RPU passthrough /
   libdovi+libplacebo reshape / DolbyVisionHdr10Fallback + ColorInfo 合成）— 代码级确证（webhtv 有、项目没有）。
   项目没有做 DV 色彩 reshape，P5 帧无法按 BT.2020/PQ → 显示色域转换，直接解释
   "面部发绿、白胡子荧光绿"。
2. **DV 格式 ColorInfo 缺失（null）** — 代码级确证（日志实测 `transfer=null space=null range=null`）。
3. 对本机（PKG110 有 `c2.qti.dv.decoder`，显示支持 DV HDR 类型）而言，webhtv 的
   `ExoDv5GpuRenderer` 会因 `supportsNativeDolbyVision` 返回 UNSUPPORTED 而让给标准
   MediaCodec 渲染器，因此该管线对本机的决定性权重需要 A/B 验证；本报告的第 1 条
   （缺失 DV 色彩管线）仍是项目 vs webhtv 的结构性差异。

### 4d. 已排除项

- 解码器选择：两边都用 `c2.qti.dv.decoder`（日志实证 `WrappedDecoder:[c2.qti.dv.decoder]`、
  `DumpInput ... c2.qti.dv.decoder_171`）。
- 自定义 GL 效果（sharpen/CAS/contrast/ITM）：默认关闭（`VideoEnhancer.install(on...)` 仅在用户开启增强时调用）。
- surface 类型：项目与 webhtv 均为 texture_view（`player_texture_view.xml` vs `view_wall_video.xml`）。
- webhtv 全仓没有 `setColorTransformInfo`/`DefaultSurfaceColorTransform` 用法。

## 5. 验证建议（A/B）

1. 在 webhtv 侧（或本项目 MPV 路）强制该 DV P5 源通过 webhtv 的 Exo DV5 管线
   （`exo_dovi_renderer` 原生 lib 就位、route 为 RPU passthrough + libplacebo reshape），
   截图对比《八仙》第 3/5 集同帧 — 测"缺 DV 色彩管线 = 失调"。
2. 项目侧，给 Exo 渲染器列表补上 webhtv 的 `ExoDv5GpuRenderer`（或直接复用 `exo_dovi_renderer`
   管线）后，对比颜色是否恢复（这是落地修复的方向）。
3. 同时补 DV 格式的 ColorInfo（webhtv `asHdr10` 的做法）做对照。

## 6. 关键证据索引

- 项目日志（`/tmp/opencode/dv-run3.log`）：`supportsFormat mime=video/dolby-vision codecs=dvhe.05.08 3840x1608 enabled=true native=true accept=true` → `createDecoder dvhe.05.08 3840x1608` → `videoFormat ... transfer=null space=null range=null dvProfile=5` → `rendered=1 frames=7 dovi=7`。
- 项目默认 Exo run（`/tmp/opencode/e1_logcat.txt`，09:47 起）：DV 源解码由 `c2.qti.dv.decoder` 完成，但 `videoFormat` 仍 `transfer=null space=null range=null`。
- webhtv 源码：`/tmp/webhtv-main/app/src/main/java/com/fongmi/android/tv/player/exo/{ExoUtil,ExoDv5GpuRenderer,ExoDv5GpuRendererFactory,ExoDv5GpuMappingPolicy,ExoDv5VideoSink,ExoDv5Native,DolbyVisionP81ExtractorsFactory}.java`、
  `/tmp/webhtv-main/app/src/main/cpp/exo_dovi_renderer.cpp`、`/tmp/webhtv-main/app/src/main/cpp/CMakeLists.txt`。
- 项目代码：`/home/ubuntu/iDuanJu/android/app/src/main/java/com/iduanju/jiebudiao/ui/player/{DecoderCaps,PlayerWindow,PlayerTech,VideoEnhanceEffect}.kt`。
