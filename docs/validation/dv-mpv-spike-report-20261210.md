# MPV Spike 真机结果报告（任务 #17/#12 续，组长据原始日志整理）

> 数据来源：`evidence/dv-20261210/logs/mpv-p5-logcat.txt`、`mpv-p5-run2-logcat.txt`、
> `mpv-sdr-logcat.txt`、`mpv-p5-thermal.txt`、`mpv-p5-run2-thermal.txt`；
> 截图 `D2-S1-mpv-p5-3912.png`、`D2-S6-mpv-sdr.png`。设备 PKG110，构建为 Theo 的
> edde746 libmpv arm64 调试 harness（`debug.idj.mpvlane=1`，release 不受影响）。
> 标记约定：**已测** = 日志/截图实证；**待补** = Theo 需按代码侧说明。

## 1. 颜色（P5）

- 同时间点（39:12）对比：Exo/TextureView 版人物面部发绿、白胡子荧光绿
  （`D2-S1-badge-dvp5.png`）；MPV 版肤色、衣袍、背景正常（`D2-S1-mpv-p5-3912.png`）。**已测：偏色消除。**
- SDR 样本在 MPV 下画面与字幕正常（`D2-S6-mpv-sdr.png`）。**已测。**

## 2. 路径与色彩空间（run2 日志）

- 路由行：`route dvCandidates=[c2.qti.dv.decoder] nativeP5=true dolby_vision=true reshape=false vo=gpu-next`（**已测**）
- `vo=gpu-next`（libplacebo v7.360.1 / API v360，GLES 3.2，Adreno 750）；`hwdec-current=mediacodec-copy`；输出侧 `video-out-params primaries=bt.709 gamma=bt.1886`。
- ** caveat（待补说明）**：本轮 `reshape=false`，即在原生 DV 设备上走硬解直出分支，颜色正确不能单独证明非 DV 设备上的 libplacebo reshape→SDR 分支。强制 `reshape=true` 同帧测试待跑（需 Henry 确认占用设备）。
- 解码输出尺寸：日志显示 `Video source: 1920x800`、`reconfig to 1920x800 nv12 bt.709... crop=1920x800`，源为 3840x1608。**待补**：Theo 说明是解码输出缩放还是显示面尺寸所致（查 harness 的 surface 尺寸配置与 mediacodec-copy 配置）。

## 3. 帧率与连续性

- `estimated-vf-fps=24.000`，libplacebo 测得源 24.038 / 显示 23.952 fps。
- frame-drop-count：t=1–26s 为 0；t=27s 跳至 14；t=39s 跳至 27（decoder-frame-drop 始终 0）。
- **墙钟推进不均匀（已测，修正此前口径）**：run2 前 44 秒墙钟内 time-pos 仅从 2290.0 推进到 2312.1（约 22 秒媒体），期间在 2297.708、2300.833、2307.333 各冻结约 4 秒。冻结与掉帧跳变同步出现，疑似取流停顿后追赶丢帧。**待补**：Theo 对照日志中 demux/cache 与网络行定位是夸克 range 取流停顿还是 mpv cache 配置。

## 4. 温度与内存

- run2（90s）：电池 34.0→34.4°C，CPU 温度约 41–57°C 区间波动，无降频档触发；PSS 194MB→277MB 后平台化。
- run1（90s）：电池读数恒定 40.9°C（疑 dumpsys 电池温度缓存值），CPU 约 44–55°C；PSS 约 363–375MB。
- 结论：90 秒窗口内无热失控；长时间连播未测。

## 5. 结论与待办

- 已证：PKG110 上 MPV 车道可正确播放 DV P5（颜色对、标称帧率满、温升小）。
- 未证：非 DV 设备 reshape 分支；长时间播放稳定性；MKV 容器之外的源；PiP/旋转/铺满在 MPV 车道下的行为。
- 待补（Theo）：①强制 reshape=true 同帧测试；②1920x800 解释；③冻结根因（已有新证据，见第 6 节：取流约 100 KB/s）；④harness 代码整理提交（本地）。

## 6. MpvMediaPlayer 原页内播放（347d13e）真机复测

设备 PKG110，《八仙》第 5 集 4K 原文件，从首页「继续播放」起播，实验开关 `stv.player.experimentalMpv` 只在测试期间打开，测完已从备份恢复。

### 6.1 功能

- MPV 直接在原播放页里跑（`PlayerSession.active` 在 Exo 和 MPV 之间切换），进度条、手势、暂停、跳转、倍速用的都是同一套控件。
- 同时只有一个播放器：`route nativeP5=true` 每次起播只出现一次；旧的单独播放页 `MpvPlayerActivity` 已删除。
- 进度能写回：退出后 `library.xml` 里记的是 `sec=15.417`，和日志最后的 `pos=15.417` 一致。

### 6.2 起播（三轮排查）

- 现象：起播位置停住 15 秒以上才开始走。
- 排除一：surface 挂上太晚。改成等 surface 到了再 `loadfile`（最多等 1.5 秒）之后，日志显示 `surface=true`，但起播还是慢。`hevc_mediacodec: Both surface and native_window are NULL` 这条报错照样出现，硬解后来也正常起来了（`hwdec=mediacodec-copy`），所以它不是根因，来源待查。
- 排除二：mpv 被暂停。日志显示 `pause=false`、`pwr=true`。
- 根因：精确跳转（hr-seek）。`seeking=true` 一直不变，mpv 要从前一个关键帧（约 11.458 秒）一路下载、解码到 15.417 秒才出画面，按约 100 KB/s 算要十几秒。
- 修复：加上 `hr-seek=no`。起播（从 load 到 `seeking=false`）从 15 秒以上降到约 4.4 秒，从关键帧 11.167 秒开始播。代价是接着播时会早几秒；拖进度条不受影响。

### 6.3 卡顿

- `cache-speed` 一直在 95–110 KB/s（约 0.8 Mbps），4K 原文件需要几 MB/s。
- 播一会儿停一会儿：`waitCache=true` 时缓存只有 0–1 秒；丢帧 0–2，`decoder-frame-drop` 为 0，硬解正常。
- 结论：卡顿是线路取流太慢，不是解码或代码问题。这和第 3 节 run2 的冻结现象一致。

### 6.4 诊断日志

每秒一条 `IDJ-MPV diag`，包括 pos、cache、waitCache、drop、decDrop、cache-speed、分辨率、hwdec、core-idle、pause、seeking、playWhenReady。

### 6.5 还没做

- MPV 下选音轨和字幕；
- 设置页里的实验开关入口（现在只能用 adb 写 SharedPreferences）；
- 画质增强（VideoEnhancer）只支持 Exo；
- NULL surface 报错的来源；
- 换更快的线路复测卡顿；长时间连播。
