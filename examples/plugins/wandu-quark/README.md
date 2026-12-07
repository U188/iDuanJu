# 玩偶夸克短剧插件

`com.iduanju.wandu.quark` 是一个独立的 `idjplugin`，把原来的玩偶 TVBox Python 源适配到 iDuanJu 的 JavaScript 插件契约。

它提供：

- 玩偶站候选域名故障切换；
- 首页分类、分类分页和关键词搜索；
- 详情页提取夸克分享链接；
- 递归读取夸克分享目录中的视频文件并按集展示；
- 播放时调用夸克匿名预览/下载接口获取临时直链，并附带播放器所需请求头。

插件不需要修改 App 宿主源码，也不把 Python 运行时打进插件。原 Python 源中的本地 Range 代理依赖线程、本地监听和分块缓存，JS 插件只保留播放时实时换取直链的部分。

运行测试：

```bash
node --test examples/plugins/wandu-quark/main.test.mjs
```

打包：

```bash
python3 /home/ubuntu/iDuanJu-plugins/tools/pack-plugins.py /tmp/wandu-quark-output /tmp/wandu-quark-source
```

其中 `/tmp/wandu-quark-source/wandu-quark/` 放置本目录的 `manifest.json` 和 `main.js`。生成的 `.idjplugin` 可在 App 的插件管理中导入。
