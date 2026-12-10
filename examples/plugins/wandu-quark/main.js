const SITE_BASES = [
  'https://www.wogg.net',
  'https://woggpan.888484.xyz',
  'https://edgeong.wogg.333232.xyz',
  'https://wogg.xxooo.cf',
  'https://woggpan.xxooo.cf',
];
const QUARK_API = 'https://drive-pc.quark.cn/1/clouddrive';
const QUARK_PREVIEW = [
  ['https://drive.quark.cn/1/clouddrive', 'h5', 'https://vt.quark.cn'],
  ['https://drive.quark.cn/1/clouddrive', 'pc', 'https://pan.quark.cn'],
  ['https://drive-h.quark.cn/1/clouddrive', 'h5', 'https://pan.quark.cn'],
];
const SITE_UA = 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/135.0.0.0 Safari/537.36';
const QUARK_UA = 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36';
const VIDEO_EXT = /\.(mp4|mkv|avi|ts|m2ts|flv|wmv|mov|rmvb|rm|webm|m4v|mpg|mpeg|iso|m3u8)$/i;
const shareTokens = new Map();

function decodeHtml(value) {
  return String(value || '')
    .replace(/&#(\d+);/g, (_, n) => String.fromCharCode(Number(n)))
    .replace(/&#x([\da-f]+);/gi, (_, n) => String.fromCharCode(parseInt(n, 16)))
    .replace(/&nbsp;|&#160;/gi, ' ')
    .replace(/&amp;/gi, '&').replace(/&lt;/gi, '<').replace(/&gt;/gi, '>')
    .replace(/&quot;/gi, '"').replace(/&#39;|&apos;/gi, "'");
}

function cleanText(value) {
  return decodeHtml(String(value || '').replace(/<script\b[^>]*>[\s\S]*?<\/script>/gi, ' ')
    .replace(/<style\b[^>]*>[\s\S]*?<\/style>/gi, ' ').replace(/<[^>]*>/g, ' '))
    .replace(/[\t\r\n ]+/g, ' ').trim();
}

function attr(tag, name) {
  const escaped = name.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
  const match = new RegExp('(?:^|\\s)' + escaped + '\\s*=\\s*(?:"([^"]*)"|\'([^\']*)\'|([^\\s>]+))', 'i').exec(tag);
  return decodeHtml(match ? (match[1] || match[2] || match[3] || '') : '');
}

function absolute(base, href) {
  if (!href) return '';
  if (/^https?:\/\//i.test(href)) return href;
  if (href.startsWith('//')) return 'https:' + href;
  return base.replace(/\/$/, '') + '/' + href.replace(/^\//, '');
}

function cardItems(html, base) {
  const text = String(html || '');
  const starts = [];
  const openTag = /<([a-z][\w:-]*)\b[^>]*>/gi;
  let match;
  while ((match = openTag.exec(text)) !== null) {
    const className = attr(match[0], 'class').split(/\s+/);
    if (className.includes('module-item') || className.includes('module-search-item')) starts.push({ index: match.index, end: openTag.lastIndex });
  }
  const cards = starts.length ? starts.map((item, index) => text.slice(item.index, starts[index + 1]?.index || text.length)) : [text];
  const result = [];
  const seen = new Set();
  for (const card of cards) {
    const linkMatch = /<a\b[^>]*>/i.exec(card);
    if (!linkMatch) continue;
    const href = attr(linkMatch[0], 'href');
    const idMatch = /\/(?:index\.php\/)?vod(?:detail|\/detail|\/play)\/(?:id\/)?(\d+)/i.exec(href);
    if (!idMatch || seen.has(idMatch[1])) continue;
    const titleMatch = /<[^>]*class\s*=\s*(["'])[^"']*\b(?:module-item-title|video-name)\b[^"']*\1[^>]*>([\s\S]*?)<\//i.exec(card);
    const headingMatch = /<h[23]\b[^>]*>[\s\S]*?<a\b[^>]*>([\s\S]*?)<\/a>[\s\S]*?<\/h[23]>/i.exec(card);
    const title = cleanText((titleMatch && titleMatch[2]) || (headingMatch && headingMatch[1]) || attr(linkMatch[0], 'title'));
    if (!title) continue;
    const imgMatch = /<img\b[^>]*>/i.exec(card);
    const image = imgMatch && (attr(imgMatch[0], 'data-src') || attr(imgMatch[0], 'data-original') || attr(imgMatch[0], 'src'));
    const remarkMatch = /<[^>]*class\s*=\s*(["'])[^"']*\b(?:module-item-text|module-item-note|video-serial)\b[^"']*\1[^>]*>([\s\S]*?)<\//i.exec(card);
    result.push({ id: idMatch[1], title, cover: absolute(base, image), remarks: cleanText(remarkMatch && remarkMatch[2]) });
    seen.add(idMatch[1]);
  }
  return result;
}

function query(values) {
  return Object.keys(values).map(key => encodeURIComponent(key) + '=' + encodeURIComponent(values[key] == null ? '' : String(values[key]))).join('&');
}

async function requestJson(url, options) {
  const response = await host.http.request(Object.assign({
    url,
    timeout: 18000,
    headers: { 'User-Agent': QUARK_UA, Accept: 'application/json, text/plain, */*', Referer: 'https://pan.quark.cn/' },
  }, options || {}));
  if (!response || response.status < 200 || response.status >= 300) {
    throw host.error('E_HTTP', '夸克接口返回 HTTP ' + (response && response.status));
  }
  if (response.body && typeof response.body === 'object') return response.body;
  try { return JSON.parse(String(response.body || '')); }
  catch (_) { throw host.error('E_PARSE', '夸克接口返回内容无法解析'); }
}

async function siteRequest(path) {
  const saved = Number(host.storage.get('siteBaseIndex')) || 0;
  let lastError;
  for (let attempt = 0; attempt < SITE_BASES.length; attempt++) {
    const index = (saved + attempt) % SITE_BASES.length;
    const base = SITE_BASES[index];
    try {
      const response = await host.http.get(base + path, {
        timeout: 12000,
        responseType: 'text',
        headers: { 'User-Agent': SITE_UA, Referer: base + '/' },
      });
      if (!response || response.status < 200 || response.status >= 400 || !response.body) {
        throw host.error('E_HTTP', '玩偶站返回 HTTP ' + (response && response.status));
      }
      host.storage.set('siteBaseIndex', index);
      return { base, html: String(response.body) };
    } catch (error) {
      lastError = error;
    }
  }
  throw host.error('E_NETWORK', '玩偶站候选域名均无法访问：' + String((lastError && lastError.message) || '网络错误'));
}

function parseShare(raw) {
  const match = /https?:\/\/pan\.quark\.cn\/s\/([\w-]+)(?:\?[^\s"'<>]*)?/i.exec(String(raw || '').replace(/&amp;/g, '&'));
  if (!match) return null;
  const pwdMatch = /[?&](?:pwd|passcode)=([\w-]+)/i.exec(match[0]);
  return { url: match[0], pwdId: match[1], passcode: pwdMatch ? pwdMatch[1] : '' };
}

async function getShareToken(share) {
  const cached = shareTokens.get(share.pwdId);
  if (cached) return cached;
  const data = await requestJson(QUARK_API + '/share/sharepage/token?' + query({ __t: Date.now() }), {
    method: 'POST',
    body: JSON.stringify({ pwd_id: share.pwdId, passcode: share.passcode || '' }),
    headers: { 'Content-Type': 'application/json; charset=utf-8' },
  });
  const token = data && data.code === 0 && data.data && data.data.stoken;
  if (!token) throw host.error('E_NOT_FOUND', '夸克分享无效或提取码错误');
  shareTokens.set(share.pwdId, token);
  return token;
}

async function listVideos(share, limit) {
  const stoken = await getShareToken(share);
  const output = [];
  const visit = async (folderId, folderToken, depth) => {
    if (depth > 12 || output.length >= limit) return;
    for (let page = 1; page <= 100 && output.length < limit; page++) {
      const params = {
        pr: 'ucpro', fr: 'pc', pwd_id: share.pwdId, stoken, pdir_fid: folderId,
        force: 0, _fetch_banner: 0, _fetch_share: 0, _fetch_total: 1,
        _sort: 'file_type:asc,file_name:asc', share_fid_token: folderToken || '',
        _page: page, _size: 50,
      };
      const data = await requestJson(QUARK_API + '/share/sharepage/detail?' + query(params));
      if (!data || data.code !== 0) throw host.error('E_HTTP', '读取夸克分享目录失败');
      const items = (data.data && data.data.list) || [];
      for (const item of items) {
        if (item.dir || item.file_type === 0) {
          await visit(item.fid || '0', item.share_fid_token || '', depth + 1);
          if (output.length >= limit) break;
          continue;
        }
        const name = String(item.file_name || '');
        if ((item.file || item.file_type === 1) && ((item.category === 1 || item.category === 2) || VIDEO_EXT.test(name))) {
          output.push({
            pwdId: share.pwdId,
            stoken,
            fid: String(item.fid || ''),
            fidToken: String(item.share_fid_token || ''),
            name,
            size: Number(item.size) || 0,
          });
        }
        if (output.length >= limit) break;
      }
      const metadata = data.metadata || {};
      const size = Number(metadata._size) || 50;
      const count = Number(metadata._count) || items.length;
      const total = Number(metadata._total) || items.length;
      if (count < size || page * size >= total || !items.length) break;
    }
  };
  await visit('0', '', 0);
  return output;
}

function episodeLabel(file, index) {
  const name = String(file.name || '').trim();
  const dot = name.lastIndexOf('.');
  const ext = dot > 0 ? name.slice(dot + 1).toUpperCase() : '';
  const title = dot > 0 ? name.slice(0, dot) : name;
  const size = file.size >= 1073741824 ? (file.size / 1073741824).toFixed(1) + 'G' : file.size > 0 ? Math.round(file.size / 1048576) + 'M' : '';
  return [title || String(index), size, ext].filter(Boolean).join(' · ');
}

function findField(html, selectorClass) {
  const escaped = selectorClass.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
  const match = new RegExp('<([a-z][\\w:-]*)\\b[^>]*class\\s*=\\s*(["\'])[^"\']*\\b' + escaped + '\\b[^"\']*\\2[^>]*>([\\s\\S]*?)<\\/\\1>', 'i').exec(html);
  return match ? cleanText(match[3]) : '';
}

async function resolveDownloads(episode) {
  const streams = [];
  const seen = new Set();
  const push = (url, headers, name) => {
    if (!url || !/^https?:\/\//i.test(url) || seen.has(url)) return;
    seen.add(url);
    const format = /\.m3u8(?:[?#]|$)/i.test(url) ? 'hls' : 'mp4';
    streams.push({
      name,
      url,
      format,
      headers: Object.assign({
        'User-Agent': QUARK_UA,
        Accept: '*/*',
        Referer: 'https://vt.quark.cn/',
        Origin: 'https://vt.quark.cn',
      }, headers || {}),
      // Quark may throttle a single anonymous file connection. Hosts without
      // parallel Range support safely ignore this declaration.
      ...(format === 'mp4' ? { proxy: { parallelRange: { connections: 16, blockBytes: 1048576 } } } : {}),
    });
  };
  const baseParams = {
    fid: episode.fid,
    fid_token: episode.fidToken,
    fr: 'h5',
    pr: 'ucpro',
    pwd_id: episode.pwdId,
    stoken: episode.stoken,
  };

  const previewRequest = async ([base, fr, site]) => {
    const params = Object.assign({}, baseParams, {
      fr,
      resolution: 'low,normal,high,super,2k,4k',
      supports: 'fmp4,m3u8,dolby_vision',
    });
    try {
      const data = await requestJson(base + '/share/sharepage/video_preview?' + query(params), {
        timeout: 7000,
        headers: { Referer: site + '/', Origin: site, 'x-clouddrive-st': 'null' },
      });
      if (data.code !== 0) return;
      const playUrl = data.data && data.data.play_info && data.data.play_info.url;
      if (playUrl && /^https?:\/\//i.test(playUrl)) {
        push(playUrl, { Referer: site + '/', Origin: site }, '夸克预览');
      }
      const candidates = [];
      const walk = value => {
        if (typeof value === 'string' && /^https?:\/\//i.test(value)) candidates.push(value);
        else if (Array.isArray(value)) value.forEach(walk);
        else if (value && typeof value === 'object') Object.keys(value).forEach(key => walk(value[key]));
      };
      walk(data.data || {});
      const direct = candidates.find(url => /drive\.quark\.cn|dl-c-/i.test(url) && !/\.m3u8(?:[?#]|$)/i.test(url));
      if (direct) push(direct, { Referer: site + '/', Origin: site }, '夸克备用');
    } catch (_) {}
  };

  const originalRequest = async () => {
    try {
      const data = await requestJson('https://drive.quark.cn/1/clouddrive/share/sharepage/rich_text/preview?' + query(baseParams), {
        timeout: 7000,
        headers: {
          Accept: 'application/json, text/plain, */*',
          Referer: 'https://vt.quark.cn/',
          Origin: 'https://vt.quark.cn',
          'x-clouddrive-st': 'null',
        },
      });
      const direct = data.data && data.data.download_url;
      if (direct) push(direct, {}, '夸克原文件');
    } catch (_) {}
  };

  const downloadRequest = async () => {
    try {
      const data = await requestJson(QUARK_API + '/file/download?pr=pc&fr=pc', {
        method: 'POST',
        timeout: 7000,
        body: JSON.stringify({ fids: [episode.fid], fids_token: [episode.fidToken], pwd_id: episode.pwdId, stoken: episode.stoken }),
        headers: { 'Content-Type': 'application/json; charset=utf-8' },
      });
      const item = data && data.data && data.data[0];
      if (item && item.download_url) push(item.download_url, { Referer: 'https://pan.quark.cn/' }, '夸克下载');
    } catch (_) {}
  };

  // The original file can use host-side parallel Range, while the preview
  // endpoint remains a compatible HLS fallback. Fetch both in the same phase
  // so one slow endpoint does not serialize the other.
  await Promise.all([previewRequest(QUARK_PREVIEW[0]), originalRequest(), downloadRequest()]);

  // Prefer the MP4 original so compatible hosts can use parallel Range. HLS
  // remains immediately available as the next stream when that route fails.
  streams.sort((a, b) => Number(a.format !== 'mp4') - Number(b.format !== 'mp4'));

  if (!streams.some(stream => stream.format === 'mp4') && !streams.some(stream => stream.format === 'hls')) {
    await Promise.all(QUARK_PREVIEW.slice(1).map(previewRequest));
  }

  if (!streams.length) throw host.error('E_NOT_FOUND', '夸克未返回可播放直链');
  return streams;
}

export default {
  async home() {
    const result = await siteRequest('/');
    const categoryMatches = [];
    const seen = new Set();
    const regex = /href\s*=\s*(["'])\/(?:vodtype|vodshow)\/(\d+)[^"']*\1[^>]*title\s*=\s*(["'])([^"']+)\3/gi;
    let match;
    while ((match = regex.exec(result.html)) !== null) {
      const id = decodeHtml(match[2]);
      const name = cleanText(match[4]);
      if (!id || !name || seen.has(id) || /更多|全部/.test(name)) continue;
      categoryMatches.push({ id, name });
      seen.add(id);
    }
    return { categories: categoryMatches.slice(0, 16), items: cardItems(result.html, result.base).slice(0, 60) };
  },

  async category(arg) {
    const id = String(arg.id || '').trim();
    const page = Math.max(1, parseInt(arg.page, 10) || 1);
    if (!id) throw host.error('E_PARSE', '缺少分类 id');
    const filters = arg.filters || {};
    const area = encodeURIComponent(filters.area || '');
    const sort = encodeURIComponent(filters.by || '');
    const genre = encodeURIComponent(filters.class || '');
    const year = encodeURIComponent(filters.year || '');
    const path = (area || sort || genre || year)
      ? '/vodshow/' + encodeURIComponent(id) + '-' + area + '-' + sort + '-' + genre + '-----' + page + '---' + year + '.html'
      : '/vodtype/' + encodeURIComponent(id) + (page > 1 ? '/page/' + page : '') + '.html';
    const result = await siteRequest(path);
    const items = cardItems(result.html, result.base);
    return { items, page, hasMore: items.length > 0 };
  },

  async search(arg) {
    const keyword = String(arg.keyword || '').trim();
    const page = Math.max(1, parseInt(arg.page, 10) || 1);
    if (!keyword) return { items: [], page, hasMore: false };
    const result = await siteRequest('/vodsearch/-------------.html?wd=' + encodeURIComponent(keyword) + '&submit=');
    const items = cardItems(result.html, result.base);
    return { items, page, hasMore: items.length > 0 };
  },

  async detail(arg) {
    const rawId = String(arg.id || '').trim();
    if (!rawId) throw host.error('E_PARSE', '缺少剧集 id');
    const directShare = parseShare(rawId);
    const result = directShare ? null : await siteRequest('/voddetail/' + encodeURIComponent(rawId) + '.html');
    const html = result ? result.html : '';
    const titleTag = /<title\b[^>]*>([\s\S]*?)<\/title>/i.exec(html);
    const pageTitle = /<h1\b[^>]*class\s*=\s*(["'])[^"']*page-title[^"']*\1[^>]*>([\s\S]*?)<\/h1>/i.exec(html);
    const title = cleanText((pageTitle && pageTitle[2]) || findField(html, 'module-info-heading') || findField(html, 'module-info-title') || cleanText(titleTag && titleTag[1]) || rawId);
    const titlePattern = title.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
    const coverTag = new RegExp("<img\\b[^>]*alt\\s*=\\s*([\"'])" + titlePattern + "\\1[^>]*>", 'i').exec(html)
      || /<img\b[^>]*class\s*=\s*(["'])[^"']*(?:module-item-pic|module-info-poster)[^"']*\1[^>]*>/i.exec(html)
      || /<img\b[^>]*>/i.exec(html);
    const cover = result && coverTag ? absolute(result.base, attr(coverTag[0], 'data-src') || attr(coverTag[0], 'data-original') || attr(coverTag[0], 'src')) : '';
    const desc = findField(html, 'video-info-content') || findField(html, 'module-info-introduction-content') || findField(html, 'vod_content');
    const shares = [];
    if (directShare) shares.push(directShare);
    const clipboard = /data-clipboard-text\s*=\s*(["'])(.*?)\1/gi;
    let match;
    while ((match = clipboard.exec(html)) !== null) {
      const share = parseShare(decodeHtml(match[2]));
      if (share && !shares.some(item => item.pwdId === share.pwdId)) shares.push(share);
    }
    const fallback = /https?:\/\/pan\.quark\.cn\/s\/[\w-]+(?:\?[^\s"'<>]*)?/gi;
    while ((match = fallback.exec(html)) !== null) {
      const share = parseShare(decodeHtml(match[0]));
      if (share && !shares.some(item => item.pwdId === share.pwdId)) shares.push(share);
    }
    const lines = [];
    for (const share of shares.slice(0, 8)) {
      const episodes = await listVideos(share, 500);
      if (!episodes.length) continue;
      lines.push({
        name: '夸克 ' + episodes.length + ' 集',
        episodes: episodes.map((episode, index) => ({ id: JSON.stringify(episode), name: episodeLabel(episode, index + 1) })),
      });
    }
    if (!lines.length) throw host.error('E_NOT_FOUND', '详情页没有可用的夸克视频分享');
    return { id: rawId, title, cover, desc, lines };
  },

  async play(arg) {
    let episode;
    try { episode = JSON.parse(String(arg.episodeId || '')); }
    catch (_) { throw host.error('E_PARSE', '分集播放参数无效'); }
    if (!episode || !episode.pwdId || !episode.fid || !episode.fidToken || !episode.stoken) {
      throw host.error('E_PARSE', '缺少夸克分集信息');
    }
    const streams = await resolveDownloads(episode);
    if (!streams.length) throw host.error('E_PARSE', '夸克返回了无效播放地址');
    return { streams };
  },
};
