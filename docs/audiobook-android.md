# Android 听书模块

独立入口与音乐平级，可在「片源管理」或首页频道设置里开关；隐藏底部入口后仍可通过「我的 → 听书」进入。手机使用底栏，平板使用侧栏。

## 与原版并存的测试包

听书测试包使用独立包名 `com.iduanju.jiebudiao.audiobooktest`、名称「戒不掉·听书测试」和专用测试签名，可与 `com.iduanju.jiebudiao` 原版并存，应用数据分别存储。仅更换签名不会允许相同包名的两个应用并存。

构建时传入 `-PidjIsolatedQa=audiobook`，通过环境变量 `IDJ_AUDIOBOOK_KEYSTORE_PASSWORD` 提供密码。密钥默认路径为当前用户的 `~/.local/share/iduanju/signing/audiobook-test.jks`，别名 `audiobook-test`；可用 `-PidjAudiobookKeystore=/绝对路径` 覆盖。密钥不放入仓库，后续测试包继续使用同一密钥以便覆盖升级测试版。

```sh
./gradlew -PidjIsolatedQa=audiobook :app:assembleDebug
```

未传入该选项时，常规 Debug/Release 的包名、名称和签名配置保持原有行为。

## 使用

1. 在「我的 → 插件」导入 `type: "audiobook"` 的 `.idjplugin`（文件、链接、粘贴），插件工作台会归到「听书」。App 不内置听书源。
2. r3 首页采用小说页的「我的书架 / 发现」分层，默认打开书架：继续收听横幅、搜书/发现/听书源快捷入口和自适应封面网格。「最近收听 / 我的收藏」保留；进入管理模式后删除历史、取消收藏或清空全部历史，删除仍带同步墓碑。
3. 顶部搜索按钮统一进入搜索页，可选「全部源 / 当前插件」，按插件分组显示结果，最多同时请求三个源，各自分页、超时和重试。不再在首页叠放聚合与单源两套输入框。插件可用 manifest 的 `searchNotice` 说明搜索范围。
4. 发现仍是每个插件一个子页面，可点选或左右切换。参照当前番茄小说源，`home()` 可只返回导航：支持 `group` 分组的平面栏目及 `children` 嵌套分类；宿主自动加载第一个栏目，切换子分类按需请求 `category()`。`isRank` 为真的栏目使用小说榜单的前三名封面与排名列表，其余栏目展示封面、简介和主播。栏目名称和题材均由插件提供。
5. 按插件筛选、进详情和续听都可在书架完成。清空历史针对所有插件，包括隐藏记录；收藏与已听章节保留。源停用或移除后默认隐藏相关书，可选择显示并前往插件管理。
6. 详情页显示作者、主播、简介、收藏按钮和分页目录。选择章节或点击「继续收听」。正倒序只改变展示顺序，连播保持章节原始顺序。
7. 播放页与音乐共用全屏播放器外壳（封面动效、展开/收起、下拉与系统返回手势），音乐专属的歌词、音质、换源和队列入口替换为章节目录、倍速、前后 15 秒和听书睡眠定时。收起后是同一套迷你胶囊，含上一章、播放/暂停、下一章；章节边界与加载中禁用对应按钮。
8. 最近收听按书记录章节 ID 与毫秒位置。每 5 秒及暂停、切章时保存；重启后从最近收听恢复。恢复时重新解析音频地址，不持久化签名 URL。
9. 章节自然播完才记录「已听完」，包括最后一章和「本章结束」定时；手动切章、暂停和直接拖到末尾不会标记。详情目录与播放器目录都显示勾选、次要文字颜色和已听数量。旧版本没有已听集合，不从旧进度推断已听章节。

发现页只加载当前可见源。切源、离开发现或插件停用时取消请求，迟到结果不会串入另一个源；插件版本更新清除对应缓存。每源最多保留 24 个栏目页与各自滚动位置。首次加载显示骨架，刷新失败保留已有内容；到达列表底部加载下一页，失败在原页重试，重复内容/游标报告错误。旧插件内嵌的 `sections/items` 仍可作为推荐页展示。

历史、收藏和已听章节均按插件＋书籍隔离。历史和收藏删除采用时间戳墓碑，清空历史同时记录全局删除时间；恢复旧备份不会使旧记录回弹。已听章节按章节 ID 合并并保留。删除播放中的历史后，该播放会话的自动保存不会重新添加记录，用户再次主动开始或恢复收听后才产生新历史。上述状态随 Android 完整备份/WebDAV 合并，尚无 iOS/桌面端对应契约。

听书源协议见 [idj1 规范 §6.7](plugins/SPEC_ZH.md#67-听书插件type-audiobookandroid)。当前只有 Android 宿主支持此类型；网页脚本、音乐插件、阅读 JSON 源不可直接当作听书插件导入。

## 代码分工

- `android/core/.../plugin/PluginAudiobook.kt`：插件契约、首页/分类解析、目录合并、进度序列化、媒体地址规则。
- `android/app/.../audiobook/`：插件子页面、详情页、进度存储、Media3 控制器与后台服务；全屏播放器复用音乐模块外壳。
- `android/app/.../music/AudioPlayerComponents.kt`：音乐与听书共用的胶囊、展开/下拉关闭、播放控件和进度条。
- `AppAudioArbiter`：听书、音乐、视频与小说朗读的切换，取消旧模块尚未完成的取链。
- `AudiobookLibraryState` / `AudiobookStore`：历史、收藏、删除墓碑及已听章节的原子持久化与合并；`ChapterCompletionTracker` 排除拖到末尾产生的结束事件。
- `AudiobookSearchController`：查询取消、并发限制、源独立分页与错误状态。
- `AudiobookDiscoveryController`：导航优先的按需加载、切源取消、分页/刷新状态、旧页缓存和版本失效；独立于 UI 可进行并发回归。
- `AppBackup` / `SyncPrefKeys`：历史、收藏、已听和墓碑共同合并，倍速继续参与普通设置同步。

### 多插件示例

`iDuanJu-plugins/packages/` 下有两个可直接导入的听书源：`audiobook-ximalaya.idjplugin`（喜马拉雅，1.2.0）和 `audiobook-lrts.idjplugin`（懒人听书，1.1.0）。两者均改为 `home()` 不发网络请求，只返回栏目，进入栏目时才加载书籍。同时启用后，「发现」出现两个插件子页面，可点顶部标签或左右滑动切换。旧的历史、收藏及进度按原插件 ID 保留。

两个插件都由插件自己决定分类与分区内容，宿主不内置题材。懒人听书的官方搜索接口需登录，插件改为在真实公开分类列表中按标题/作者/主播筛选，不使用登录接口、不伪造结果。

插件源码与回归脚本在 `iDuanJu-plugins/sources/audiobook-{ximalaya,lrts}/`：

```sh
node --test iDuanJu-plugins/sources/audiobook-ximalaya/main.test.mjs
node --test iDuanJu-plugins/sources/audiobook-lrts/main.test.mjs
python3 ../iDuanJu-plugins/tools/pack-plugins.py
```

2026-12-04 实网验证：懒人听书插件 `home()` 返回 10 个分类和 4 个各有 10 本书的分区；`category(t-11)` 20 本；搜索「玄幻」命中真实书籍；《天医凤九》目录 20 章且可继续分页；首章取链后 Range 请求返回 HTTP 206 / 1024 字节。未做设备安装或界面操作验证。已有用户只需导入新插件，无需更新 APK。

## 验证

```sh
cd android
./gradlew :core:test --tests '*PluginAudiobookTest' --tests '*PluginNovelTest'
./gradlew :app:testDebugUnitTest --tests 'com.iduanju.jiebudiao.audiobook.*' --tests '*AppAudioArbiterTest' --tests '*ConfigSyncAdapterTest'
./gradlew :app:assembleDebug
```

核心测试包含真实 JavaScript 执行与宿主桥接，不连接第三方音频站。设备验收应另外覆盖：

| 场景 | 预期 |
|---|---|
| 导入、禁用、移除听书插件 | 源列表更新；播放源停用后停止；历史保留但隐藏不可用源 |
| 书架 → 发现 → 分类 → 切源 → 返回 | 首个分类自动加载，切源不串数据，回到栏目保留列表位置 |
| 刷新失败、第二页失败、快速切源 | 保留旧内容并局部重试；旧请求结果不能覆盖新页 |
| 全部源搜索、当前源搜索、一个源超时 | 分组结果独立显示、分页和重试；旧查询不能覆盖新查询 |
| 添加/取消收藏，返回书架与重启 | 收藏状态立即刷新并保留，取消收藏后旧备份不会恢复 |
| 删除历史、清空全部历史、恢复旧备份 | 删除不回弹，收藏与已听记录保留；播放中的自动保存不撤销删除 |
| 自然播完、手动切章、直接拖到末尾 | 只有自然结束增加已听标记；最后一章及本章结束定时同样记录 |
| 超过一页目录，最后一章自动连播 | 自动加载下一页，按章节 ID 前进，不受倒序展示影响 |
| 暂停后杀进程、重新进入 | 保留书籍/章节/位置，点击续听后重新取链 |
| 熄屏、切到其他应用、耳机媒体键 | 继续播放；通知/锁屏可暂停和切章；点击通知回到听书 |
| 拔耳机、音频焦点被其他应用占用 | 按 Media3 音频焦点策略暂停，不意外外放 |
| 听书与音乐/视频/TTS 互相切换 | 旧音频及未完成取链被中断，无双重播放 |
| 定时结束、本章结束定时 | 暂停并保留进度；本章结束模式不自动播下一章 |
| 无网、签名 URL 失效、目录分页重复 | 明确提示；过期流最多重新解析一次，手动可重试 |
| MP3/M4A/HLS 与跨 CDN 跳转 | 每次请求检查域名和公网地址，请求头/Cookie 按插件隔离 |

第三方站源与锁屏/后台体验须在设备上验证，编译及 JVM 测试不替代这些验收。

### 当前构建环境说明

2026-12-04 验证：听书核心与 JS 桥接 8 项、小说回归 9 项、音频协调 2 项、配置同步 8 项，共 27 项测试通过；Debug APK 构建通过。未运行设备安装、界面操作或第三方源播放验证。

2026-12-04 的 ARM64 Ubuntu 环境中，系统 `aapt2 2.19-debian` 无法读取 Android 35 资源表；本次构建通过命令行 `android.aapt2FromMavenOverride` 指向 QEMU 下运行的 Android SDK 36 `aapt2` 完成，未修改仓库 Gradle 配置。普通 x86_64 Android 构建环境不需要这一替代工具。

`lintDebug` 在 `RememberInCompositionDetector` 内抛出 `IncompatibleClassChangeError`（`KaSimpleVariableAccessCall` 的 class/interface 不匹配），未生成完整 lint 报告；未关闭该检查器或扩大项目 lint 基线。

### Android 15 小说入口闪退修复

2026-12-04 在 PKG110 / Android 15 设备上，底部「小说」入口触发 `VerifyError`，ART 拒绝 `NovelScreenKt.NovelScreen` 的寄存器移动（`copy1 v1<-v258`，`IdjColors`）。将页面渲染和书架布局放入非 inline 的 Compose 函数边界，减少单一方法的字节码和寄存器压力。

使用同一听书测试包名和签名覆盖更新，未清理数据。设备测试 `NovelEntrySmokeTest.bottomNavigationOpensNovelAndRankPage` 通过：底部小说 → 书架 → 排行榜 → 返回书架；随后冷启动小说路由也正常显示。原版 `com.iduanju.jiebudiao` 的版本和更新时间保持不变。
