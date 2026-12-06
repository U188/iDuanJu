//! idj1 standalone audiobook plugin runtime.

use crate::models::{AudiobookAudio, AudiobookChapter, AudiobookItem, InstalledPlugin};
use crate::security::is_safe_playback_url;
use crate::state::CoreEngine;
use serde_json::{json, Value};
use std::collections::HashSet;

fn text(v: Option<&Value>, max: usize) -> String {
    match v {
        Some(Value::String(s)) => s.trim().chars().take(max).collect(),
        Some(Value::Number(n)) => n.to_string(),
        _ => String::new(),
    }
}

fn chapter_rows(v: Option<&Value>) -> Vec<AudiobookChapter> {
    let mut seen = HashSet::new();
    v.and_then(Value::as_array).into_iter().flatten().take(5000).filter_map(|row| {
        let id = text(row.get("id"), 4096);
        let title = text(row.get("title"), 300);
        if id.is_empty() || title.is_empty() || !seen.insert(id.clone()) { return None; }
        Some(AudiobookChapter {
            id,
            title,
            duration_ms: row.get("durationMs").and_then(Value::as_i64).unwrap_or(0).max(0),
            is_vip: row.get("isVip").and_then(Value::as_bool).unwrap_or(false),
        })
    }).collect()
}

fn book(engine: &CoreEngine, plugin: &InstalledPlugin, row: &Value) -> Option<AudiobookItem> {
    let id = text(row.get("id"), 4096);
    let title = text(row.get("title"), 300);
    if id.is_empty() || title.is_empty() { return None; }
    let cover_raw = text(row.get("cover"), 2000);
    let cover = if cover_raw.is_empty() || !crate::security::DomainPolicy::new(&plugin.manifest.permissions.http).allows_url(&cover_raw) || !is_safe_playback_url(&cover_raw, true) {
        String::new()
    } else {
        engine.proxy_image_if_needed(plugin, &cover_raw, row.get("coverHeaders"), None)
    };
    Some(AudiobookItem {
        id,
        plugin_id: plugin.id.clone(),
        title,
        author: text(row.get("author"), 200),
        narrator: text(row.get("narrator"), 200),
        cover,
        desc: text(row.get("desc").or_else(|| row.get("intro")), 4000),
        chapter_count: row.get("chapterCount").and_then(Value::as_i64).unwrap_or(0).max(0) as i32,
    })
}

fn books(engine: &CoreEngine, plugin: &InstalledPlugin, v: Option<&Value>) -> Vec<AudiobookItem> {
    let mut seen = HashSet::new();
    v.and_then(Value::as_array).into_iter().flatten().take(200).filter_map(|row| {
        let b = book(engine, plugin, row)?;
        seen.insert(b.id.clone()).then_some(b)
    }).collect()
}

impl CoreEngine {
    async fn audiobook_plugin(&self, pid: &str) -> Result<InstalledPlugin, (String, String)> {
        let (plugin, _, _) = self.load_plugin_bundle(pid)?;
        if plugin.manifest.kind != crate::models::PluginType::Audiobook {
            return Err(("E_UNSUPPORTED".into(), "插件不是听书类型".into()));
        }
        Ok(plugin)
    }

    pub(crate) async fn run_audiobook_home(&self, pid: &str) -> Result<Value, (String, String)> {
        let plugin = self.audiobook_plugin(pid).await?;
        let raw = self.novel_call(pid, "home", json!({})).await?;
        Ok(json!({ "categories": raw.get("categories").cloned().unwrap_or_else(|| json!([])), "items": books(self, &plugin, raw.get("items")), "sections": raw.get("sections").cloned().unwrap_or_else(|| json!([])), "hasMore": raw.get("hasMore").and_then(Value::as_bool).unwrap_or(false), "nextCursor": raw.get("nextCursor") }))
    }

    pub(crate) async fn run_audiobook_category(&self, pid: &str, id: &str, page: i32, cursor: Option<String>) -> Result<Value, (String, String)> {
        let plugin = self.audiobook_plugin(pid).await?;
        let mut arg = json!({"id": id, "page": page.max(1)});
        if let Some(c) = cursor.filter(|s| !s.is_empty()) { arg["cursor"] = json!(c); }
        let raw = self.novel_call(pid, "category", arg).await?;
        Ok(json!({"items": books(self, &plugin, raw.get("items")), "hasMore": raw.get("hasMore").and_then(Value::as_bool).unwrap_or(false), "nextCursor": raw.get("nextCursor")}))
    }

    pub(crate) async fn run_audiobook_search(&self, pid: &str, keyword: &str, page: i32) -> Result<Value, (String, String)> {
        let plugin = self.audiobook_plugin(pid).await?;
        let raw = self.novel_call(pid, "search", json!({"keyword": keyword.trim(), "page": page.max(1)})).await?;
        Ok(json!({"items": books(self, &plugin, raw.get("items")), "hasMore": raw.get("hasMore").and_then(Value::as_bool).unwrap_or(false)}))
    }

    pub(crate) async fn run_audiobook_detail(&self, pid: &str, id: &str) -> Result<Value, (String, String)> {
        let plugin = self.audiobook_plugin(pid).await?;
        let raw = self.novel_call(pid, "detail", json!({"id": id})).await?;
        let b = book(self, &plugin, &raw).ok_or(("E_PARSE".into(), "插件没有返回有效书籍".into()))?;
        Ok(json!({"book": b, "chapters": chapter_rows(raw.get("chapters"))}))
    }

    pub(crate) async fn run_audiobook_chapters(&self, pid: &str, id: &str, page: i32, cursor: Option<String>) -> Result<Value, (String, String)> {
        self.audiobook_plugin(pid).await?;
        let mut arg = json!({"id": id, "page": page.max(1)});
        if let Some(c) = cursor.filter(|s| !s.is_empty()) { arg["cursor"] = json!(c); }
        let raw = self.novel_call(pid, "chapters", arg).await?;
        Ok(json!({"chapters": chapter_rows(raw.get("chapters")), "hasMore": raw.get("hasMore").and_then(Value::as_bool).unwrap_or(false), "nextCursor": raw.get("nextCursor")}))
    }

    pub(crate) async fn run_audiobook_play(&self, pid: &str, book_id: &str, chapter_id: &str) -> Result<Value, (String, String)> {
        let plugin = self.audiobook_plugin(pid).await?;
        let raw = self.novel_call(pid, "play", json!({"bookId": book_id, "chapterId": chapter_id})).await?;
        let url = text(raw.get("url"), 3000);
        if !is_safe_playback_url(&url, true) || !crate::security::DomainPolicy::new(&plugin.manifest.permissions.http).allows_url(&url) {
            return Err(("E_PERMISSION".into(), "听书音频地址未通过域名或公网校验".into()));
        }
        let headers: std::collections::HashMap<String, String> = raw.get("headers").and_then(Value::as_object).map(|o| o.iter().filter_map(|(k,v)| Some((k.clone(), text(Some(v), 500)))).collect()).unwrap_or_default();
        let proxied = self.proxy.register_stream(crate::proxy::ProxyTicket { url: url.clone(), headers: headers.clone(), format: "audio".into(), ..Default::default() });
        Ok(json!(AudiobookAudio { url, proxied_url: Some(proxied), headers, format: text(raw.get("format"), 30) }))
    }
}
