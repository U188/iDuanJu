package com.iduanju.jiebudiao.novel

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.rounded.*
import com.iduanju.jiebudiao.ui.components.*
import com.iduanju.jiebudiao.core.novel.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject
import java.io.File


/**
 * Parsed 书源 of the last stored JSON. A collection can be megabytes and the home pager recreates the novel page on every
 * visit, so it is parsed once, and written back off the main thread in order.
 */
internal object SourceMemo {
    private val saver = CoroutineScope(SupervisorJob() + Dispatchers.Default.limitedParallelism(1))
    private var raw: String? = null
    private var list: List<NovelSource> = emptyList()
    private var pending: List<NovelSource>? = null

    @Synchronized fun peek(text: String): List<NovelSource>? = pending ?: if (text == raw) list else null
    @Synchronized private fun put(text: String, sources: List<NovelSource>) { raw = text; list = sources }
    @Synchronized private fun pend(sources: List<NovelSource>) { pending = sources }
    @Synchronized private fun settle(sources: List<NovelSource>) { if (pending === sources) pending = null }

    fun parse(text: String): List<NovelSource> =
        peek(text) ?: runCatching { NovelSources.import(text) }.getOrDefault(emptyList()).also { put(text, it) }

    fun save(prefs: android.content.SharedPreferences, sources: List<NovelSource>): Job {
        pend(sources)
        return saver.launch {
            try {
                val text = JSONArray(sources.map { it.json }).toString()
                put(text, sources)
                prefs.edit().putString("sources", text).apply()
            } finally { settle(sources) }
        }
    }
    @Synchronized fun invalidate() { raw = null; list = emptyList(); pending = null }
}

/** [NovelCache.books] parses every saved 目录 (thousands of rows per book): reuse the result until a book.json changes. */
internal object ShelfMemo {
    private var stamp: String? = null
    private var list = java.lang.ref.SoftReference<List<NovelCache.Saved>>(null)

    @Synchronized fun invalidate() { stamp = null; list = java.lang.ref.SoftReference(null) }

    @Synchronized fun books(cache: NovelCache, root: File): List<NovelCache.Saved> {
        val now = root.listFiles().orEmpty().mapNotNull { dir ->
            File(dir, "book.json").let { f -> if (f.isFile) "${dir.name}:${f.lastModified()}:${f.length()}" else null }
        }.sorted().joinToString("|")
        list.get()?.let { if (now == stamp) return it }
        return cache.books().also { list = java.lang.ref.SoftReference(it); stamp = now }
    }

    /** Small shelves load with the first frame; a big one would freeze it. */
    fun heavy(root: File): Boolean = root.listFiles().orEmpty().sumOf { File(it, "book.json").length() } > 1_500_000L
}

/** Notifies live NovelScreen instances to reload sources, shelf & reading progress after WebDAV/.idjbackup restore. */
object NovelSyncBus {
    var revision by mutableIntStateOf(0)
        private set

    fun notifySynced() {
        SourceMemo.invalidate()
        ShelfMemo.invalidate()
        revision++
    }
}

/** Per-book novel reading progress & LWW deletion tombstones persisted in `SharedPreferences("novel")`. */
object NovelProgressStore {
    const val KEY_BOOK_PROGRESS = "bookProgress"
    const val KEY_SHELF_META = "shelfMeta"

    data class Record(
        val chapter: Int,
        val offset: Int,
        val updatedAt: Long,
        val chapterTitle: String = "",
    )

    fun readAll(prefs: android.content.SharedPreferences): MutableMap<String, Record> {
        val out = LinkedHashMap<String, Record>()
        runCatching {
            val obj = JSONObject(prefs.getString(KEY_BOOK_PROGRESS, "{}") ?: "{}")
            obj.keys().forEach { k ->
                val v = obj.optJSONObject(k) ?: return@forEach
                out[k] = Record(
                    chapter = v.optInt("chapter", 0),
                    offset = v.optInt("offset", 0),
                    updatedAt = v.optLong("updatedAt", 0L),
                    chapterTitle = v.optString("chapterTitle"),
                )
            }
        }
        return out
    }

    fun writeAll(prefs: android.content.SharedPreferences, map: Map<String, Record>) {
        val obj = JSONObject()
        map.forEach { (k, r) ->
            obj.put(
                k,
                JSONObject()
                    .put("chapter", r.chapter)
                    .put("offset", r.offset)
                    .put("updatedAt", r.updatedAt)
                    .put("chapterTitle", r.chapterTitle),
            )
        }
        prefs.edit().putString(KEY_BOOK_PROGRESS, obj.toString()).commit()
    }

    fun readDeletedBooks(prefs: android.content.SharedPreferences): MutableMap<String, Long> {
        val out = LinkedHashMap<String, Long>()
        runCatching {
            val root = JSONObject(prefs.getString(KEY_SHELF_META, "{}") ?: "{}")
            val del = root.optJSONObject("deletedBooks") ?: return@runCatching
            del.keys().forEach { k -> out[k] = del.optLong(k, 0L) }
        }
        return out
    }

    fun writeDeletedBooks(prefs: android.content.SharedPreferences, map: Map<String, Long>) {
        val trimmed = if (map.size > 400) map.entries.sortedByDescending { it.value }.take(400) else map.entries.toList()
        val del = JSONObject()
        trimmed.forEach { (k, v) -> del.put(k, v) }
        prefs.edit().putString(KEY_SHELF_META, JSONObject().put("deletedBooks", del).toString()).commit()
    }

    fun clearDeletedBook(prefs: android.content.SharedPreferences, canonicalKey: String) {
        val del = readDeletedBooks(prefs)
        if (del.remove(canonicalKey) != null) writeDeletedBooks(prefs, del)
    }

    fun record(
        prefs: android.content.SharedPreferences,
        progressKey: String,
        canonicalKey: String,
        chapter: Int,
        offset: Int,
        chapterTitle: String = "",
    ) {
        val del = readDeletedBooks(prefs)
        val prevDel = del.remove(canonicalKey) ?: 0L
        val now = maxOf(System.currentTimeMillis(), prevDel + 1L)
        val all = readAll(prefs)
        all[progressKey] = Record(chapter = chapter.coerceAtLeast(0), offset = offset.coerceAtLeast(0), updatedAt = now, chapterTitle = chapterTitle)
        writeAll(prefs, all)
        if (prevDel > 0L) writeDeletedBooks(prefs, del)
        // Plugin-served books also push the chapter position to the site's official bookshelf (throttled).
        val split = progressKey.indexOf('|')
        if (split > 0) {
            runCatching {
                com.iduanju.jiebudiao.core.novel.NovelSources.onProgress?.invoke(
                    progressKey.substring(0, split), progressKey.substring(split + 1), chapter, chapterTitle,
                )
            }
        }
    }

    fun markDeleted(
        prefs: android.content.SharedPreferences,
        progressKey: String,
        canonicalKey: String,
        addedAtMs: Long = 0L,
    ) {
        val all = readAll(prefs)
        val removed = all.remove(progressKey)
        val del = readDeletedBooks(prefs)
        val ts = maxOf(System.currentTimeMillis(), addedAtMs + 1L, (removed?.updatedAt ?: 0L) + 1L, (del[canonicalKey] ?: 0L) + 1L)
        del[canonicalKey] = ts
        writeAll(prefs, all)
        writeDeletedBooks(prefs, del)
    }
}
