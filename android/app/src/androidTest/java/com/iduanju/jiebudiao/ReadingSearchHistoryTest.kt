package com.iduanju.jiebudiao

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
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
import java.io.File

class ReadingSearchHistoryTest {
    @get:Rule val ui = createEmptyComposeRule()
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private val prefs get() = context.getSharedPreferences("idj_search_history", Context.MODE_PRIVATE)
    private var saved = emptyMap<String, String?>()

    @Before fun preserveHistory() {
        saved = listOf("novel", "audiobook").associateWith { prefs.getString(it, null) }
    }

    @After fun restoreHistory() {
        prefs.edit().apply {
            saved.forEach { (key, value) -> if (value == null) remove(key) else putString(key, value) }
        }.commit()
    }

    @Test fun novelSearchHistoryCanBeReusedRemovedAndCleared() = verifyHistory("novel", "novel")

    @Test fun audiobookSearchHistoryCanBeReusedRemovedAndCleared() = verifyHistory("audiobook", "audiobook/search")

    private fun verifyHistory(module: String, route: String) {
        val other = if (module == "novel") "audiobook" else "novel"
        val first = if (module == "novel") "三体" else "有声小说"
        val second = if (module == "novel") "流浪地球" else "主播"
        prefs.edit().putString(module, JSONArray(listOf(first, second)).toString())
            .putString(other, JSONArray(listOf("另一个模块的记录")).toString()).commit()
        ActivityScenario.launch<MainActivity>(Intent(context, MainActivity::class.java).putExtra("route", route)).use { scenario ->
            openSearch(module)
            ui.onNodeWithTag("${module}History:$first").assertIsDisplayed()
            ui.onNode(hasSetTextAction()).performTextReplacement("  新搜索词  ")
            ui.onNode(hasSetTextAction()).performImeAction()
            ui.waitUntil(10_000) { entries(module).firstOrNull() == "新搜索词" }
            ui.onNode(hasSetTextAction()).assertTextContains("新搜索词")
            ui.onNode(hasSetTextAction()).performTextReplacement("")
            ui.onNodeWithTag("${module}History:新搜索词").assertIsDisplayed()
            ui.onNodeWithTag("${module}History:$first").performClick()
            ui.waitUntil(10_000) { entries(module).firstOrNull() == first }
            ui.onNode(hasSetTextAction()).assertTextContains(first)
            ui.onNode(hasSetTextAction()).performTextReplacement("")
            scenario.recreate()
            openSearch(module)
            ui.onNodeWithTag("${module}History:$first").assertIsDisplayed()
            ui.onNodeWithTag("${module}History:新搜索词").assertIsDisplayed()
            screenshot(module)
            ui.onNodeWithTag("${module}HistoryEdit").performClick()
            ui.onNodeWithTag("${module}History:$first").performClick()
            ui.onNodeWithTag("${module}History:$first").assertDoesNotExist()
            ui.onNodeWithTag("${module}HistoryClear").performClick()
            ui.onNodeWithTag("${module}History").assertDoesNotExist()
            assertTrue(entries(module).isEmpty())
            assertEquals(listOf("另一个模块的记录"), entries(other))
        }
    }

    private fun openSearch(module: String) {
        if (module == "novel") {
            ui.waitUntil(15_000) { ui.onAllNodesWithTag("novel.shelf").fetchSemanticsNodes().isNotEmpty() }
            ui.onNodeWithContentDescription("搜书").performClick()
        }
        ui.waitUntil(15_000) { ui.onAllNodesWithTag("${module}History").fetchSemanticsNodes().isNotEmpty() }
    }

    private fun entries(module: String): List<String> {
        val rows = JSONArray(prefs.getString(module, "[]"))
        return (0 until rows.length()).map { rows.getString(it) }
    }

    private fun screenshot(module: String) {
        ui.waitForIdle()
        val image = requireNotNull(instrumentation.uiAutomation.takeScreenshot())
        try {
            File(context.getExternalFilesDir(null), "search-history-$module.png").outputStream().use {
                image.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
        } finally { image.recycle() }
    }
}
