# Android 音乐登录修复

汽水音乐插件通过 `PluginLoginDialog` 路由到宿主的 `MusicSourceLoginDialog`。本次修复宿主，不需要重新导入插件。

## 二维码

原 `LocalQrCode` 只支持 QR Version 4/5、最多 106 个 UTF-8 字节。汽水登录链接的固定部分已达 89 字节，实测 35 字符 token 拼接后的内容为 124 字节；接口成功时也会因图片编码返回 null 而一直显示转圈。

现在使用 ZXing Core 3.5.3 在本机编码，自动选择 QR 版本，保留完整 UTF-8 内容及四模块静区。汽水二维码分别处理请求失败、编码失败、等待扫码、已扫码、过期及拒绝；过期/失败提供刷新入口，不继续显示加载转圈。错误信息不包含响应正文、token 或 Cookie。

## 网页登录

`music.douyin.com` 返回 `width=device-width, initial-scale=1, minimum-scale=1, maximum-scale=1, user-scalable=no`。仅设置 `useWideViewPort` / `loadWithOverviewMode` 不足以适配桌面布局。

`MusicLoginViewport` 根据页面实际宽度生成桌面 viewport，允许手势缩放；首次加载或窗口宽度变化后按 WebView 实际宽度适配。viewport 更新会异步布局，因此在 150/500/1000ms 三次有界校正中比较 `visualViewport.width` 与页面宽度，避免过早读取原生缩放比例而重复缩放。监听网页重新写入 viewport，避免单页应用再次锁住缩放，但不持续重置用户手势。界面增加「适应页面」「展开网页 / 收起网页」，网页区域使用剩余高度并适配键盘。离开网页登录时销毁对应 WebView。

## 验证入口

```sh
cd android
./gradlew :app:testDebugUnitTest --tests '*MusicLoginTest'
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest
```

`MusicLoginTest` 覆盖超过旧容量的链接、长 token、UTF-8 解码一致性，以及接口异常与缺失字段。

`MusicLoginSmokeTest` 在独立测试包中调用实际登录组件，验证官方二维码渲染和刷新、真实网页登录适配、展开模式，以及固定 1440px 页面/动态 viewport 改写/手动放大后复位。适配宽度须连续稳定至少 1.5 秒，不能仅靠某一帧通过。测试不扫码、不输入账号或密码，不替用户确认授权。

2026-12-04 验证完成：4 项 JVM 回归及 1 项真机插桩测试通过。官方二维码实际内容为 124 字节，刷新后二维码可重新解码为新会话；普通窗口、展开窗口及 1440px 测试页面的可见宽度/内容宽度分别为 0.9997、1.0003、1.0004。完整 APK 与测试 APK 均构建通过，已保留数据覆盖安装到 `com.iduanju.jiebudiao.audiobooktest`（版本代码 116，`1.0.12-android-audiobook-test-r5`）。原版 `com.iduanju.jiebudiao` 的版本与更新时间未变。实际扫码确认及授权后账号同步未由测试执行。
