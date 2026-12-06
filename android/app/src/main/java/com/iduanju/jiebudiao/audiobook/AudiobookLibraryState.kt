package com.iduanju.jiebudiao.audiobook

import com.iduanju.jiebudiao.core.plugin.Audiobook
import com.iduanju.jiebudiao.core.plugin.AudiobookProgress
import org.json.JSONArray
import org.json.JSONObject

internal data class AudiobookFavorite(val book: Audiobook, val updatedAtMs: Long) {
    fun toJSON() = JSONObject().put("book", book.toJSON()).put("updatedAtMs", updatedAtMs)
}

/** Collections merge together with their deletion clocks. Missing fields are an old backup, not a deletion. */
internal data class AudiobookLibraryState(
    val history: List<AudiobookProgress> = emptyList(),
    val historyDeleted: Map<String, Long> = emptyMap(),
    val historyClearedAt: Long = 0,
    val favorites: List<AudiobookFavorite> = emptyList(),
    val favoriteDeleted: Map<String, Long> = emptyMap(),
    val listened: Map<String, Map<String, Long>> = emptyMap(),
) {
    fun historyDeletion(key: String) = maxOf(historyClearedAt, historyDeleted[key] ?: 0)

    fun merge(other: AudiobookLibraryState): AudiobookLibraryState {
        val deleted = mergeClocks(historyDeleted, other.historyDeleted)
        val cleared = maxOf(historyClearedAt, other.historyClearedAt)
        val favDeleted = mergeClocks(favoriteDeleted, other.favoriteDeleted)
        val progress = (history + other.history).groupBy { it.book.key }.values.map { versions ->
            versions.maxWith(compareBy<AudiobookProgress> { it.updatedAtMs }.thenBy { it.toJSON().toString() })
        }.filter { it.updatedAtMs > maxOf(cleared, deleted[it.book.key] ?: 0) }
            .sortedWith(compareByDescending<AudiobookProgress> { it.updatedAtMs }.thenBy { it.book.key }).take(100)
        val saved = (favorites + other.favorites).groupBy { it.book.key }.values.map { versions ->
            versions.maxWith(compareBy<AudiobookFavorite> { it.updatedAtMs }.thenBy { it.toJSON().toString() })
        }.filter { it.updatedAtMs > (favDeleted[it.book.key] ?: 0) }
            .sortedWith(compareByDescending<AudiobookFavorite> { it.updatedAtMs }.thenBy { it.book.key })
        val heard = (listened.keys + other.listened.keys).associateWith { key ->
            mergeClocks(listened[key].orEmpty(), other.listened[key].orEmpty())
        }
        return AudiobookLibraryState(progress, deleted, cleared, saved, favDeleted, heard)
    }

    fun save(progress: AudiobookProgress, sessionStartedAt: Long): AudiobookLibraryState {
        // A background tick from a session opened before deletion must not restore the row.
        if (sessionStartedAt <= historyDeletion(progress.book.key)) return this
        return merge(AudiobookLibraryState(history = listOf(progress)))
    }

    fun deleteHistory(key: String, at: Long) = copy(
        history = history.filterNot { it.book.key == key },
        historyDeleted = historyDeleted + (key to maxOf(at, historyDeleted[key] ?: 0)),
    )

    fun clearHistory(at: Long) = copy(history = emptyList(), historyClearedAt = maxOf(at, historyClearedAt))

    fun setFavorite(book: Audiobook, selected: Boolean, at: Long): AudiobookLibraryState = if (selected) {
        merge(AudiobookLibraryState(favorites = listOf(AudiobookFavorite(book, at))))
    } else copy(favorites = favorites.filterNot { it.book.key == book.key },
        favoriteDeleted = favoriteDeleted + (book.key to maxOf(at, favoriteDeleted[book.key] ?: 0)))

    fun markListened(book: Audiobook, chapterId: String, at: Long): AudiobookLibraryState {
        if (chapterId.isBlank()) return this
        val chapters = listened[book.key].orEmpty()
        return copy(listened = listened + (book.key to (chapters + (chapterId to maxOf(at, chapters[chapterId] ?: 0)))))
    }

    fun latestTimestamp(): Long = maxOf(historyClearedAt, history.maxOfOrNull { it.updatedAtMs } ?: 0,
        historyDeleted.values.maxOrNull() ?: 0, favorites.maxOfOrNull { it.updatedAtMs } ?: 0,
        favoriteDeleted.values.maxOrNull() ?: 0, listened.values.maxOfOrNull { it.values.maxOrNull() ?: 0 } ?: 0)

    fun toPrefs(): Map<String, String> = linkedMapOf(
        "history" to JSONArray(history.map { it.toJSON() }).toString(),
        "historyMeta" to JSONObject().put("deleted", JSONObject(historyDeleted)).put("clearedAt", historyClearedAt).toString(),
        "favorites" to JSONArray(favorites.map { it.toJSON() }).toString(),
        "favoriteMeta" to JSONObject(favoriteDeleted).toString(),
        "listened" to JSONObject().apply { listened.forEach { (key, chapters) -> put(key, JSONObject(chapters)) } }.toString(),
    )

    companion object {
        const val PREFS = "idj_audiobook"
        val KEYS = setOf("history", "historyMeta", "favorites", "favoriteMeta", "listened")
        private fun mergeClocks(a: Map<String, Long>, b: Map<String, Long>) =
            (a.keys + b.keys).associateWith { maxOf(a[it] ?: 0, b[it] ?: 0) }
        private fun clocks(o: JSONObject): Map<String, Long> = o.keys().asSequence()
            .mapNotNull { key -> o.optLong(key).takeIf { it > 0 }?.let { key to it } }.toMap()

        fun fromPrefs(values: Map<String, String?>): AudiobookLibraryState {
            fun obj(key: String) = runCatching { JSONObject(values[key] ?: "{}") }.getOrDefault(JSONObject())
            fun rows(key: String): List<JSONObject> = runCatching {
                val a = JSONArray(values[key] ?: "[]")
                (0 until a.length()).mapNotNull(a::optJSONObject)
            }.getOrDefault(emptyList())
            val meta = obj("historyMeta")
            val heard = obj("listened")
            return AudiobookLibraryState(
                history = rows("history").mapNotNull(AudiobookProgress::fromJSON),
                historyDeleted = clocks(meta.optJSONObject("deleted") ?: JSONObject()),
                historyClearedAt = meta.optLong("clearedAt").coerceAtLeast(0),
                favorites = rows("favorites").mapNotNull { row ->
                    val book = row.optJSONObject("book")?.let(Audiobook::fromJSON) ?: return@mapNotNull null
                    AudiobookFavorite(book, row.optLong("updatedAtMs").coerceAtLeast(0))
                },
                favoriteDeleted = clocks(obj("favoriteMeta")),
                listened = heard.keys().asSequence().associateWith { clocks(heard.optJSONObject(it) ?: JSONObject()) },
            ).merge(AudiobookLibraryState())
        }
    }
}
