---
name: iDuanJu idj1 Plugin Authoring
description: Write, review, debug, or package plugins for this repository's iDuanJu idj1 format, including video, comic, music, live, short-drama, and novel plugins.
---

# iDuanJu idj1 插件编写

用于本仓库 `.idjplugin` / idj1 插件的新建、修改、审查、调试与打包。开始具体任务时，先阅读仓库规范 `docs/plugins/SPEC_ZH.md`；按需阅读对应示例和实现。规范文档是接口契约的主要来源，但其中的日期/草案状态可能过时；遇到与当前宿主实现不一致的地方，检查 iOS、Android、PC 三端实现及测试，并明确指出差异，不要把过时的状态描述当成事实。

## 工作步骤

1. 确认插件类型、目标宿主、站点和用户有权访问的内容；优先参考 `examples/plugins/` 中同类型插件。
2. 阅读 `docs/plugins/SPEC_ZH.md` 对应章节，按要求实现 `manifest.json`、单文件入口脚本及必需能力。
3. 仅声明确实需要的权限；核对所有请求、重定向、图片和媒体 CDN 主机都在相应白名单中。
4. 保持插件只使用宿主 `host.*` 能力，不尝试绕过沙箱或实现宿主已有的播放器/阅读器行为。
5. 使用仓库实际存在的 harness/打包脚本进行校验；先检查脚本用法和项目依赖，不要假定文档中的工具、命令或类型定义文件仍然存在。
6. 适当运行相关测试，并汇报改动、检查结果、无法验证的限制。

## 必须遵守的格式与安全约束

- 插件为 idj1；`.idjplugin` 是 JSON 包（`manifest` + `files`），不是 ZIP。入口 JS 为单文件，不支持 `import`；包内只放入口脚本。
- manifest 声明 schema、稳定且唯一的反向域名 `id`、name/version、author、type、显式 adult、minAppVersion、entry、权限、capabilities 和打包完整性。版本升级必须递增，已发布插件不得随意更改 id。
- 域名权限按最小授权原则配置：`permissions.http` 仅列请求域名，`permissions.media` 覆盖播放器/图片实际 CDN；不要用通配全域、IP、端口或未使用权限。CF、storage、login、cookieShare 等仅在确有需求时声明。
- 网络只能通过 `host.http`；不使用 `fetch`、XHR、WebSocket、`eval`、`new Function`、动态导入、`window`、`document`、文件系统或其他插件数据。宿主会执行权限和公网地址检查，不要设计规避方式。
- 对外导出 `export default { ... }`，各函数收一个对象参数，返回符合规范的普通对象（可 async）。列表项的 `id`/`title` 不得为空；地址使用绝对 HTTP(S) URL；章节/分集按旧到新排序。
- 解析失败应抛 `host.error('E_PARSE', '可读原因')`，不能把失败伪装成空列表。按实际情况使用规范错误码。
- 视频/短剧至少支持 `detail` 与 `play`；漫画至少 `detail` 与 `pages`；小说至少 `detail`、`chapters`、`content`；音乐至少 `play`。其他接口和返回字段以规范为准。
- 严禁绕过登录、付费、会员、访问控制或 DRM；小说评论/段评只读。不得伪造权限、会话、身份或授权内容。

## 类型特有注意事项

- 视频/短剧：插件只返回媒体 URL、格式、必要请求头和规范允许的原生代理声明；不要实现播放器。确认播放地址及所有图片/CDN 使用正确权限域名。
- 漫画：章节列表、图片 URL、请求头与图片 transform 应符合规范；不要返回占位封面或静默吞掉解析错误。
- 小说：目录按旧到新；正文返回有效的 `paragraphs` 或 `text`，空正文应报解析错误；VIP 内容不可绕过。缓存、预取和进度节流由宿主管理。
- 音乐：遵循规范定义的 `Track` 与播放返回结构，播放 URL 必须属于媒体/HTTP 白名单。先确认用户要的是自包含插件还是外部音源联动；用户明确要求单个/独立插件时，默认由同一个 idj1 插件提供目录并实现 `play()` 取链，不能依赖外部洛雪 `.js` 音源或 `lxPlatform`。

### 音乐目录与洛雪音源联动

- 仅当用户要求洛雪联动或源脚本明确是目录插件的补充解析源时，才研究 `lxPlatform`：检查 `STV/Music/MusicLXSource.swift`、`STV/Music/MusicProviders.swift`、Android `MusicLXSource.kt` / `MusicProviders.kt` 及测试，确认实际路由、传入字段和失败回退。不得仅凭规范或外部插件 README 推断宿主必定委托。
- 洛雪 `.js` 遵循 `globalThis.lx` / `EVENT_NAMES` 事件协议，与 idj1 插件的 `host.*` / `export default` 沙箱契约不同；不能原样放进 `.idjplugin`。若用户要一个独立插件，应把需要的目录 API 和取链逻辑分别改写到同一插件的 `search` / `charts` / `playlists` / `playlistDetail` / `play` 中，所有播放都在插件内解析并返回 URL；不得暗中设置 `lxPlatform` 或要求额外安装音源。
- `lxPlatform` 只声明曲目播放解析源，不会自动生成目录、搜索结果、歌单或“听书”能力。目录来源必须有独立可验证 API；无接口的子分类只能作为明确标注的空占位，不能伪造可播放项目。
- 对外部参考 `.idjplugin`，检查实际 bundle 的 manifest、入口代码、接口请求和宿主兼容性后再借鉴；链接可变、接口可能失效或依赖特定宿主版本。按最小权限原则自行整理白名单，不照抄过宽的 `media` 域名。

## 校验与打包

规范建议的验证入口是 `docs/plugins/SPEC_ZH.md` §8 的 `harness/idj.mjs validate` / `test`。执行前确认 `harness/` 是否存在；若缺失，查找仓库现有替代工具与 `scripts/pack-plugins.py` 的参数。打包后检查 manifest、完整性哈希及最终包结构；不要手工伪造或沿用已变更脚本的哈希。

涉及音乐播放委托时，除检查插件本身外，还要核对宿主的音源路由与失败回退。自包含音乐插件则确认曲目 ID 能由 `play()` 识别，返回地址有效并符合域名权限。网络 API 即时可访问不等于 App 沙箱下所有重定向、媒体 CDN 和播放链路已通过验证。

相关资料：
- 主规范：`docs/plugins/SPEC_ZH.md`
- 示例插件：`examples/plugins/`
- 打包工具：`scripts/pack-plugins.py`
- Android/iOS/PC 宿主实现分别位于 `android/`、`STV/`、`desktop/rust/`。
