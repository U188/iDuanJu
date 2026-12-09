# MPV P5 Spike 正式报告（#17）— 2026-12-10

分支：`mpv-spike`，harness 提交 `6fc0606`（本地，未推送）。本报告只基于已有日志，未重跑已跑用例。

## 原始证据
- run1：`docs/validation/evidence/dv-20261210/logs/mpv-p5-logcat.txt`，thermal：`mpv-p5-thermal.txt`
- run2：`docs/validation/evidence/dv-20261210/logs/mpv-p5-run2-logcat.txt`，thermal：`mpv-p5-run2-thermal.txt`
- SDR：`docs/validation/evidence/dv-20261210/logs/mpv-sdr-logcat.txt`
- 截图：`D2-S1-mpv-p5-3912.png`、`D2-S6-mpv-sdr.png`

## 结论汇总
| 项 | run1 | run2 |
|---|---|---|
| 源 | 4K 3840x1608 | 1080P · 原文件 1920x800 |
| fps | container/estimated 60 | container/estimated 24 |
| vo / hwdec | gpu-next / mediacodec-copy | gpu-next / mediacodec-copy |
| 色彩 | nv12 bt.709/bt.709/srgb | nv12 bt.709/bt.709/bt.1886 |
| decoder-frame-drop | 0 | 0 |
| frame-drop (vo) | 0 | 0→54（见要点2） |

温度数据见上列 thermal 原始文件，本报告不另行转述。

## 复核要点

### (1) 颜色分支：reshape 尚未证明
run2 route 行（line 5）：`nativeP5=true dolby_vision=true reshape=false vo=gpu-next`。本轮颜色正确依赖原生 `c2.qti.dv.decoder` 硬解直出，libplacebo reshape（SDR 输出）分支**未被验证**，不满足全量接入通用性门槛。

已在 harness 增加强制开关（不改 GpuVoPolicy 逻辑，只把 nativeP5 当作 false 传入策略函数）：
```
adb shell setprop debug.idj.mpvlane 1
adb shell setprop debug.idj.mpvlane.pause 2352000
adb shell setprop debug.idj.mpvlane.reshape 1
```
期望 route 行：`nativeP5=true forceReshape=true dolby_vision=false reshape=true`。同帧（39:12）截图与 D2-S1 对比。**状态：待真机执行。**

### (2) frame-drop 0→14 与 time-pos 冻结
- 冻结点（time-pos 停 3–9 s）：2297.708、2300.833、2307.333、2312.125、2315.792、2319.500、2323.708、2326.583 … 均在 pause 之前；截图暂停在 line 204（`paused at 2352000ms pos=2352.083`），之后的长冻结才是截图暂停。
- 每次恢复 vo frame-drop 跳 ~13–14（0→14→27→41→54），decoder-frame-drop 始终 0 → 丢帧发生在 vo 追帧，不是解码。
- seek 落点：起播 2290 s，PlaybackRestart 2290.042，与冻结点不对应。
- **判断：HTTPS 取流停顿（非 seek 落点、非截图暂停）。** run2 未采集缓存属性，故为推断；harness 已加 `paused-for-cache / cache-buffering-state / demuxer-cache-duration / demuxer-cache-idle / cache-speed`，下一次运行（即要点1的 reshape 运行）即可确认。

### (3) 1920x800 vs 3840x1608
- run2 lane 行：`quality=1080P · 原文件 streams=[1080P · 原文件/, 预览片段 1440x600/]` —— run2 实际播放的是 1080P 档，不是 4K 源。
- mpv：`reconfig to 1920x800`、`Video source: 1920x800`、`Video display: 1920x800 -> 2780x1158`、scale 1.4479 —— 解码输出即 1920x800，无解码缩放；显示面 2780x1264，由 vo 上采样。
- run1 才是 3840x1608@60。**因此 run2 的 24fps/丢帧结论仅适用于 1080P 档，4K 性能以 run1 为准。**

## 未决
1. reshape=true 同帧颜色测试（要点1）。
2. 带缓存统计的复测确认取流停顿（要点2，与1合并一次跑）。
3. 全量接入前：AGP/compileSdk 升至 36、Kotlin 对齐 2.4（目前 debug 用 bypass，见 build.gradle.kts 注释）。

## 环境备注
本机构建需 `-Pandroid.aapt2FromMavenOverride=/home/ubuntu/android-sdk-pinned/aapt2-host/aapt2`：全局 `~/.gradle/gradle.properties` 指向的 `/usr/bin/aapt2` 是 Debian 2.19，无法读取 android-35 rev2 的 android.jar。
