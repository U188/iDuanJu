package com.iduanju.jiebudiao.data

import android.content.SharedPreferences
import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test
import java.lang.reflect.Proxy

class SearchHistoryStoreTest {
    @Test fun blankQueriesAreNeverRecorded() {
        val store = SearchHistoryStore(preferences(), "novel")
        store.add("")
        store.add(" \n\t ")
        assertTrue(store.entries.isEmpty())
    }

    @Test fun submittedQueriesAreTrimmedDeduplicatedAndMovedToTheFront() {
        val store = SearchHistoryStore(preferences(), "novel")
        store.add(" 三体 ")
        store.add("刘慈欣")
        store.add("三体")
        assertEquals(listOf("三体", "刘慈欣"), store.entries)
    }

    @Test fun onlyTheTwentyMostRecentQueriesAreKeptAfterRestart() {
        val prefs = preferences()
        val store = SearchHistoryStore(prefs, "novel")
        repeat(25) { index -> store.add("关键词$index") }
        assertEquals((24 downTo 5).map { "关键词$it" }, SearchHistoryStore(prefs, "novel").entries)
    }

    @Test fun removingAndClearingHistorySurviveRestart() {
        val prefs = preferences()
        val store = SearchHistoryStore(prefs, "novel")
        store.add("三体")
        store.add("流浪地球")
        store.remove(" 三体 ")
        val restored = SearchHistoryStore(prefs, "novel")
        assertEquals(listOf("流浪地球"), restored.entries)
        restored.clear()
        assertTrue(SearchHistoryStore(prefs, "novel").entries.isEmpty())
    }

    @Test fun novelAudiobookAndMusicHistoryStayIndependent() {
        val prefs = preferences()
        val novel = SearchHistoryStore(prefs, "novel")
        val audiobook = SearchHistoryStore(prefs, "audiobook")
        val music = SearchHistoryStore(prefs, "music")
        novel.add("小说关键词")
        audiobook.add("主播关键词")
        music.add("歌手关键词")
        novel.clear()
        assertTrue(SearchHistoryStore(prefs, "novel").entries.isEmpty())
        assertEquals(listOf("主播关键词"), SearchHistoryStore(prefs, "audiobook").entries)
        assertEquals(listOf("歌手关键词"), SearchHistoryStore(prefs, "music").entries)
    }

    @Test fun malformedSavedHistoryDoesNotPreventNewSearches() {
        val prefs = preferences(mutableMapOf("novel" to "not-json"))
        val store = SearchHistoryStore(prefs, "novel")
        assertTrue(store.entries.isEmpty())
        store.add("三体")
        assertEquals(listOf("三体"), SearchHistoryStore(prefs, "novel").entries)
    }

    @Test fun savedHistoryDiscardsEmptyDuplicateAndNonStringRows() {
        val rows = JSONArray().put(" 三体 ").put(42).put("").put("三体").put("刘慈欣")
        val store = SearchHistoryStore(preferences(mutableMapOf("novel" to rows.toString())), "novel")
        assertEquals(listOf("三体", "刘慈欣"), store.entries)
    }

    private fun preferences(data: MutableMap<String, String> = mutableMapOf()): SharedPreferences =
        Proxy.newProxyInstance(javaClass.classLoader, arrayOf(SharedPreferences::class.java)) { _, method, args ->
            when (method.name) {
                "getString" -> data[args!![0]] ?: args[1]
                "edit" -> {
                    val pending = mutableMapOf<String, String>()
                    Proxy.newProxyInstance(javaClass.classLoader, arrayOf(SharedPreferences.Editor::class.java)) { proxy, edit, values ->
                        when (edit.name) {
                            "putString" -> { pending[values!![0] as String] = values[1] as String; proxy }
                            "apply" -> { data.putAll(pending); null }
                            else -> error("Unexpected editor operation ${edit.name}")
                        }
                    }
                }
                else -> error("Unexpected preferences operation ${method.name}")
            }
        } as SharedPreferences
}
