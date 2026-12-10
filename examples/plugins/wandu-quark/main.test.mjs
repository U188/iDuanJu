import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import vm from 'node:vm';
import { test } from 'node:test';

const source = readFileSync(new URL('./main.js', import.meta.url), 'utf8');

function plugin(respond) {
  const calls = [];
  const storage = new Map();
  const host = {
    error: (code, message) => Object.assign(new Error(message), { code }),
    storage: {
      get: key => storage.get(key),
      set: (key, value) => storage.set(key, value),
      remove: key => storage.delete(key),
    },
    http: {
      request: async request => {
        calls.push(request);
        return respond(request);
      },
      get: async (url, options = {}) => host.http.request(Object.assign({}, options, { url, method: 'GET' })),
      post: async (url, body, options = {}) => host.http.request(Object.assign({}, options, { url, body, method: 'POST' })),
    },
  };
  const instance = vm.runInNewContext(source.replace('export default {', 'globalThis.plugin = {'), { host });
  return { instance, calls };
}

test('search returns normalized Wogg cards and follows the configured base host', async () => {
  const { instance, calls } = plugin(() => ({
    status: 200,
    body: '<div class="module-item"><a href="/index.php/vod/detail/id/42.html" title="短剧甲"><img data-src="/cover.jpg"></a><div class="module-item-title">短剧甲</div><div class="module-item-text">全24集</div></div>',
  }));
  const result = await instance.search({ keyword: '短剧甲', page: 1 });
  assert.match(calls[0].url, /^https:\/\/(edgeong\.wogg\.333232\.xyz|www\.wogg\.net|wogg\.xxooo\.cf|woggpan\.xxooo\.cf)\/vodsearch\//);
  assert.equal(result.items[0].id, '42');
  assert.equal(result.items[0].title, '短剧甲');
  assert.equal(result.items[0].cover, 'https://www.wogg.net/cover.jpg');
  assert.equal(result.items[0].remarks, '全24集');
});

test('current Wogg template parses voddetail search cards and vodtype categories', async () => {
  const { instance } = plugin(() => ({
    status: 200,
    body: '<a href="/vodtype/2.html" title="玩偶剧集">玩偶剧集</a><div class="module-search-item"><div class="video-cover"><div class="module-item-cover"><img class="lazyload" data-src="https://gimg0.baidu.com/a.webp"></div></div><div class="video-info"><div class="video-info-header"><a class="video-serial" href="/voddetail/134480.html">更新至第8集</a><h3><a href="/voddetail/134480.html" title="炙热的告别">炙热的告别</a></h3></div></div></div>',
  }));
  const search = await instance.search({ keyword: '炙热的告别', page: 1 });
  assert.equal(search.items[0].id, '134480');
  assert.equal(search.items[0].title, '炙热的告别');
  const home = await instance.home();
  assert.equal(home.categories.length, 1);
  assert.equal(home.categories[0].id, '2');
  assert.equal(home.categories[0].name, '玩偶剧集');
});

test('detail resolves an anonymous Quark share into playable episodes', async () => {
  const { instance } = plugin(request => {
    if (request.url.includes('/voddetail/')) return { status: 200, body: '<html><title>短剧甲</title><h1 class="page-title">短剧甲</h1><div class="video-info-content">剧情简介</div><span data-clipboard-text="https://pan.quark.cn/s/share123"></span></html>' };
    if (request.url.includes('/share/sharepage/token')) return { status: 200, body: { code: 0, data: { stoken: 'st-1' } } };
    if (request.url.includes('/share/sharepage/detail')) return { status: 200, body: { code: 0, data: { list: [{ fid: 'file-1', file_name: '第01集.mp4', size: 1024, category: 1, file: true, share_fid_token: 'ft-1' }] }, metadata: { _size: 50, _count: 1, _total: 1 } } };
    throw new Error('Unexpected request: ' + request.url);
  });
  const detail = await instance.detail({ id: '42' });
  assert.equal(detail.title, '短剧甲');
  assert.equal(detail.desc, '剧情简介');
  assert.equal(detail.lines.length, 1);
  assert.equal(detail.lines[0].episodes[0].name, '第01集 · 0M · MP4');
  assert.equal(JSON.parse(detail.lines[0].episodes[0].id).fid, 'file-1');
});

test('play requests a fresh anonymous Quark URL and returns media headers', async () => {
  const { instance, calls } = plugin(request => {
    if (request.url.includes('/file/download')) return { status: 200, body: { code: 0, data: [{ download_url: 'https://dl-c.example.com/video.mp4', file_name: '第01集.mp4', size: 2048 }] } };
    throw new Error('Unexpected request: ' + request.url);
  });
  const stream = await instance.play({ episodeId: JSON.stringify({ pwdId: 'share123', stoken: 'st-1', fid: 'file-1', fidToken: 'ft-1', name: '第01集.mp4' }) });
  const downloadRequest = calls.find(request => request.url.includes('/file/download'));
  assert.equal(downloadRequest.method, 'POST');
  assert.match(downloadRequest.url, /drive-pc\.quark\.cn\/1\/clouddrive\/file\/download/);
  assert.equal(stream.streams[0].url, 'https://dl-c.example.com/video.mp4');
  assert.equal(stream.streams[0].format, 'mp4');
  assert.equal(stream.streams[0].headers.Referer, 'https://pan.quark.cn/');
  assert.deepEqual(JSON.parse(JSON.stringify(stream.streams[0].proxy)), { parallelRange: { connections: 16, blockBytes: 1048576 } });
});

test('play accepts the current Quark HLS video_preview response', async () => {
  const { instance, calls } = plugin(request => {
    if (request.url.includes('/share/sharepage/video_preview')) {
      return { status: 200, body: { code: 0, data: { play_info: { url: 'https://video-play-zb.drive.quark.cn/share/video/preview/media.m3u8?auth_key=x' } } } };
    }
    throw new Error('Unexpected request: ' + request.url);
  });
  const stream = await instance.play({ episodeId: JSON.stringify({ pwdId: 'share123', stoken: 'st-1', fid: 'file-1', fidToken: 'ft-1', name: '第01集.mp4' }) });
  assert.ok(calls.some(request => request.url.includes('/share/sharepage/video_preview')));
  assert.equal(stream.streams[0].format, 'hls');
  assert.match(stream.streams[0].url, /media\.m3u8/);
});

test('play keeps HLS as fallback while resolving the download URL concurrently', async () => {
  const { instance } = plugin(request => {
    if (request.url.includes('/share/sharepage/video_preview')) {
      return { status: 200, body: { code: 0, data: { play_info: { url: 'https://video-play-zb.drive.quark.cn/share/video/media.m3u8?auth_key=x' } } } };
    }
    if (request.url.includes('/file/download')) {
      return { status: 200, body: { code: 0, data: [{ download_url: 'https://dl-c.example.com/download.mp4' }] } };
    }
    if (request.url.includes('/rich_text/preview')) return { status: 200, body: { code: 200, data: {} } };
    throw new Error('Unexpected request: ' + request.url);
  });
  const result = await instance.play({ episodeId: JSON.stringify({ pwdId: 'share123', stoken: 'st-1', fid: 'file-1', fidToken: 'ft-1', name: '第01集.mp4' }) });
  assert.equal(result.streams.length, 2);
  assert.equal(result.streams[0].url, 'https://dl-c.example.com/download.mp4');
  assert.equal(result.streams[0].format, 'mp4');
  assert.equal(result.streams[1].format, 'hls');
});

test('play resolves original and preview concurrently and prefers the parallel-range MP4', async () => {
  const { instance, calls } = plugin(request => {
    if (request.url.includes('/share/sharepage/rich_text/preview')) {
      return { status: 200, body: { code: 0, data: { download_url: 'https://dl-c.example.com/original.mp4' } } };
    }
    if (request.url.includes('/share/sharepage/video_preview')) {
      return { status: 200, body: { code: 0, data: { play_info: { url: 'https://video-play-zb.drive.quark.cn/share/video/media.m3u8?auth_key=x' } } } };
    }
    throw new Error('Unexpected request: ' + request.url);
  });
  const result = await instance.play({ episodeId: JSON.stringify({ pwdId: 'share123', stoken: 'st-1', fid: 'file-1', fidToken: 'ft-1', name: '第01集.mkv' }) });
  assert.equal(result.streams.length, 2);
  assert.equal(result.streams[0].url, 'https://dl-c.example.com/original.mp4');
  assert.equal(result.streams[0].format, 'mp4');
  assert.deepEqual(JSON.parse(JSON.stringify(result.streams[0].proxy.parallelRange)), { connections: 16, blockBytes: 1048576 });
  assert.match(result.streams[1].url, /video-play-zb\.drive\.quark\.cn/);
  assert.equal(result.streams[1].format, 'hls');
  assert.equal(result.streams[1].headers.Origin, 'https://vt.quark.cn');
  assert.ok(calls.some(request => request.url.includes('/share/sharepage/video_preview')));
  assert.ok(calls.some(request => request.url.includes('/share/sharepage/rich_text/preview')));
});

test('play starts the original-file and primary preview requests in the same phase', async () => {
  const calls = [];
  let release;
  const gate = new Promise(resolve => { release = resolve; });
  const { instance } = plugin(async request => {
    if (request.url.includes('/share/sharepage/video_preview') || request.url.includes('/share/sharepage/rich_text/preview')) {
      calls.push(request.url);
      if (calls.length === 2) release();
      await gate;
      if (request.url.includes('/rich_text/preview')) return { status: 200, body: { code: 0, data: { download_url: 'https://dl-c.example.com/original.mp4' } } };
      return { status: 200, body: { code: 0, data: { play_info: { url: 'https://video-play-zb.drive.quark.cn/share/video/media.m3u8?auth_key=x' } } } };
    }
    throw new Error('Unexpected request: ' + request.url);
  });
  const result = await instance.play({ episodeId: JSON.stringify({ pwdId: 'share123', stoken: 'st-1', fid: 'file-1', fidToken: 'ft-1', name: '第01集.mp4' }) });
  assert.equal(calls.length, 2);
  assert.deepEqual(JSON.parse(JSON.stringify(result.streams.map(stream => stream.format))), ['mp4', 'hls']);
});
