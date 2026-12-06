package com.iduanju.jiebudiao

import android.content.Context
import android.content.Intent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONArray
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class MusicDramaSearchHistoryTest {
    @get:Rule val ui = createEmptyComposeRule()
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private val app get() = context.applicationContext as IdjApp
    private var savedMusic: String? = null
    private var savedVideo = emptyMap<String, String?>()

    @Before fun preserveHistory() {
        savedMusic = context.getSharedPreferences("idj_search_history", Context.MODE_PRIVATE).getString("music", null)
        val library = context.getSharedPreferences("library", Context.MODE_PRIVATE)
        savedVideo = listOf("search", "searchMeta").associateWith { library.getString(it, null) }
    }

    @After fun restoreHistory() {
        context.getSharedPreferences("idj_search_history", Context.MODE_PRIVATE).edit().apply {
            if (savedMusic == null) remove("music") else putString("music", savedMusic)
        }.commit()
        context.getSharedPreferences("library", Context.MODE_PRIVATE).edit().apply {
            savedVideo.forEach { (key, value) -> if (value == null) remove(key) else putString(key, value) }
        }.commit()
        instrumentation.runOnMainSync { app.library.reloadFromPrefs() }
    }

    @Test fun musicHistoryCanBeSearchedAgainAndDeleted() {
        context.getSharedPreferences("idj_search_history", Context.MODE_PRIVATE).edit()
            .putString("music", JSONArray(listOf("历史歌曲", "历史歌手")).toString()).commit()
        ActivityScenario.launch<MainActivity>(Intent(context, MainActivity::class.java).putExtra("route", "music")).use {
            ui.onNodeWithTag("musicHistory:历史歌手").performScrollTo().performClick()
            ui.onNode(hasSetTextAction()).assertTextContains("历史歌手")
            ui.onNode(hasSetTextAction()).performTextReplacement("")
            ui.onNodeWithTag("musicHistory:历史歌手").performScrollTo().assertIsDisplayed()
            val saved = context.getSharedPreferences("idj_search_history", Context.MODE_PRIVATE).getString("music", "[]")
            assertEquals("历史歌手", JSONArray(saved).getString(0))
            ui.onNodeWithTag("musicHistoryEdit").performClick()
            ui.onNodeWithTag("musicHistory:历史歌曲").performClick()
            ui.onNodeWithTag("musicHistory:历史歌曲").assertDoesNotExist()
            ui.onNodeWithTag("musicHistoryClear").performClick()
            ui.onNodeWithTag("musicHistory").assertDoesNotExist()
        }
    }

    @Test fun videoHistoryPersistsAfterSubmitAndClearingInput() {
        instrumentation.runOnMainSync { app.library.addSearch("历史短剧") }
        ActivityScenario.launch<MainActivity>(Intent(context, MainActivity::class.java).putExtra("route", "search")).use {
            ui.onNodeWithText("历史短剧").performScrollTo().assertIsDisplayed()
            ui.onNode(hasSetTextAction()).performTextReplacement("  新短剧关键词  ")
            ui.onNode(hasSetTextAction()).performImeAction()
            ui.runOnIdle { assertEquals("新短剧关键词", app.library.searchHistory.first()) }
            ui.onNode(hasSetTextAction()).performTextReplacement("")
            ui.onNodeWithText("新短剧关键词").performScrollTo().assertIsDisplayed()
            ui.runOnIdle {
                app.library.reloadFromPrefs()
                assertEquals("新短剧关键词", app.library.searchHistory.first())
            }
        }
    }
}
