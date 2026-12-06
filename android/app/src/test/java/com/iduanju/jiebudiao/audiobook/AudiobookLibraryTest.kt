package com.iduanju.jiebudiao.audiobook

import android.content.SharedPreferences
import com.iduanju.jiebudiao.core.plugin.Audiobook
import com.iduanju.jiebudiao.core.plugin.AudiobookProgress
import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test
import java.lang.reflect.Proxy

class AudiobookLibraryTest {
    private val book = Audiobook("com.test.one", "book/1?x=y", "故事")
    private fun progress(at: Long, b: Audiobook = book) = AudiobookProgress(b, "chapter/1", "第一章", 5000, 20000, at)

    @Test fun legacyHistorySurvivesUpgradeWithoutInventingListenedChapters() {
        val state = AudiobookLibraryState.fromPrefs(mapOf("history" to JSONArray(listOf(progress(10).copy(completed = true).toJSON())).toString()))
        assertEquals(1, state.history.size)
        assertTrue(state.favorites.isEmpty())
        assertTrue(state.listened.isEmpty())
        assertEquals(state, AudiobookLibraryState.fromPrefs(state.toPrefs()))
    }

    @Test fun deleteAndClearCannotBeUndoneByOldBackupsInEitherMergeOrder() {
        val other = book.copy(pluginId = "com.test.two")
        val old = AudiobookLibraryState(history = listOf(progress(10), progress(20, other)))
        val deleted = old.deleteHistory(book.key, 30)
        assertEquals(listOf(other), deleted.merge(old).history.map { it.book })
        assertEquals(deleted.merge(old), old.merge(deleted))
        val cleared = old.clearHistory(40)
        assertTrue(cleared.merge(deleted).history.isEmpty())
        // The clear clock also excludes rows the deleting device had never seen.
        assertTrue(cleared.merge(AudiobookLibraryState(history = listOf(progress(35, book.copy(id = "unknown"))))).history.isEmpty())
        assertEquals(listOf(book), cleared.save(progress(60), 50).merge(old).history.map { it.book })
    }

    @Test fun deletionWinsTiesAndExplicitNewListeningCanRestoreOnlyNewProgress() {
        val deleted = AudiobookLibraryState().deleteHistory(book.key, 50)
        assertTrue(deleted.merge(AudiobookLibraryState(history = listOf(progress(50)))).history.isEmpty())
        assertTrue(deleted.save(progress(100), sessionStartedAt = 20).history.isEmpty())
        assertEquals(1, deleted.save(progress(100), sessionStartedAt = 60).history.size)
    }

    @Test fun favoritesHaveIndependentDeletionClocksAndPluginIdentity() {
        val other = book.copy(pluginId = "com.test.two")
        val saved = AudiobookLibraryState().setFavorite(book, true, 10).setFavorite(other, true, 20)
        val removed = saved.setFavorite(book, false, 30).clearHistory(40)
        assertEquals(listOf(other), saved.merge(removed).favorites.map { it.book })
        val restored = removed.setFavorite(book, true, 50)
        assertEquals(listOf(book, other), restored.merge(saved).favorites.map { it.book })
        assertEquals(restored, AudiobookLibraryState.fromPrefs(restored.toPrefs()))
    }

    @Test fun listenedChaptersUnionAcrossDevicesWithoutAffectingFavoritesOrHistory() {
        val a = AudiobookLibraryState().markListened(book, "chapter/1", 10)
        val b = AudiobookLibraryState().markListened(book, "chapter/2", 20).markListened(book, "chapter/1", 30)
        val merged = a.merge(b).clearHistory(40)
        assertEquals(mapOf("chapter/1" to 30L, "chapter/2" to 20L), merged.listened[book.key])
        assertEquals(merged, AudiobookLibraryState.fromPrefs(merged.toPrefs()))
        assertEquals(a.merge(b), b.merge(a))
        assertEquals(a.merge(b), a.merge(b).merge(a))
    }

    @Test fun storePersistsMutationsAndPreDeletionPlayerTicksStayDeletedAfterReload() {
        val prefs = preferences()
        var now = 100L
        val store = AudiobookStore(prefs) { now }
        val session = store.beginListening()
        store.save(progress(100), session)
        store.toggleFavorite(book)
        store.markListened(book, "chapter/1")
        store.removeHistory(book)
        now = 200
        store.save(progress(200), session)
        store.reload()
        assertTrue(store.recents.isEmpty())
        assertTrue(store.isFavorite(book))
        assertEquals(setOf("chapter/1"), store.listenedChapters(book))
        val restarted = AudiobookStore(prefs) { now }
        restarted.save(progress(200), restarted.beginListening())
        assertEquals(1, restarted.recents.size)
        restarted.toggleFavorite(book)
        restarted.clearHistory()
        store.reload()
        assertTrue(store.recents.isEmpty())
        assertFalse(store.isFavorite(book))
        assertEquals(setOf("chapter/1"), store.listenedChapters(book))
        val staleBackup = AudiobookLibraryState(history = listOf(progress(100))).setFavorite(book, true, 100).toPrefs()
        store.mergeBackup(staleBackup)
        assertTrue(store.recents.isEmpty())
        assertFalse(store.isFavorite(book))
    }

    @Test fun remoteDeletionMergesWithLiveChangesAndBlocksTheExistingSession() {
        val prefs = preferences()
        var now = 100L
        val store = AudiobookStore(prefs) { now }
        val session = store.beginListening()
        store.save(progress(100), session)
        store.toggleFavorite(book)
        store.markListened(book, "chapter/2")
        store.mergeBackup(AudiobookLibraryState().deleteHistory(book.key, 200).markListened(book, "chapter/1", 150).toPrefs())
        now = 300
        store.save(progress(300), session)
        store.reload()
        assertTrue(store.recents.isEmpty())
        assertTrue(store.isFavorite(book))
        assertEquals(setOf("chapter/1", "chapter/2"), store.listenedChapters(book))
        store.save(progress(300), store.beginListening())
        assertEquals(1, store.recents.size)
    }

    private fun preferences(): SharedPreferences {
        val data = HashMap<String, Any?>()
        return Proxy.newProxyInstance(javaClass.classLoader, arrayOf(SharedPreferences::class.java)) { _, method, args ->
            when (method.name) {
                "getString", "getFloat" -> data[args!![0]] ?: args[1]
                "getAll" -> data.toMap()
                "edit" -> {
                    val pending = HashMap<String, Any?>()
                    Proxy.newProxyInstance(javaClass.classLoader, arrayOf(SharedPreferences.Editor::class.java)) { proxy, edit, values ->
                        when (edit.name) {
                            "putString", "putFloat" -> { pending[values!![0] as String] = values[1]; proxy }
                            "apply" -> { data.putAll(pending); null }
                            "commit" -> { data.putAll(pending); true }
                            else -> error("Unexpected editor operation ${edit.name}")
                        }
                    }
                }
                else -> error("Unexpected preferences operation ${method.name}")
            }
        } as SharedPreferences
    }
}
