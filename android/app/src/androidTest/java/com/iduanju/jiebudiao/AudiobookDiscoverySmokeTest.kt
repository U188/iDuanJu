package com.iduanju.jiebudiao

import android.content.Intent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.pressBack
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File
import android.graphics.Bitmap

/** Opt-in update of the two owned QA sources; never touches the owner's production package. */
class AudiobookDiscoverySmokeTest {
    @get:Rule val ui = createEmptyComposeRule()

    @Test fun shelfDiscoverySourceSwitchAndUnifiedSearch() {
        val ins = InstrumentationRegistry.getInstrumentation()
        val app = ins.targetContext.applicationContext as IdjApp
        org.junit.Assume.assumeTrue(ins.targetContext.packageName == "com.iduanju.jiebudiao.audiobooktest")
        if (InstrumentationRegistry.getArguments().getString("updateAudiobookPlugins") == "true") {
            for (name in listOf("audiobook-ximalaya", "audiobook-lrts")) {
                val bundle = ins.context.assets.open("audiobook-qa/$name.idjplugin").bufferedReader().use { it.readText() }
                app.plugins.install(bundle, "本地听书测试")
            }
        }
        org.junit.Assume.assumeTrue(app.plugins.audiobookPlugins().any { it.id == "com.iduanju.audiobook.ximalaya" })
        ActivityScenario.launch<MainActivity>(Intent(app, MainActivity::class.java).putExtra("route", "audiobook")).use {
            ui.onNodeWithTag("audiobookLibrary").assertIsDisplayed()
            ui.onNodeWithText("最近收听").assertExists()
            screenshot("audiobook-r4-shelf")
            ui.onNodeWithText("我的收藏").performClick()
            ui.onNodeWithText("发现", useUnmergedTree = true).performClick()
            ui.onNodeWithTag("audiobookSources").assertIsDisplayed()
            ui.onNodeWithText("喜马拉雅听书", useUnmergedTree = true).performClick()
            ui.waitUntil(30_000) { runCatching { ui.onNodeWithTag("audiobookDiscoveryList").assertIsDisplayed(); true }.getOrDefault(false) }
            ui.onNodeWithText("男频", useUnmergedTree = true).performClick()
            ui.onNodeWithText("玄幻", useUnmergedTree = true).performClick()
            ui.waitUntil(30_000) { ui.onAllNodesWithText("共 ", substring = true).fetchSemanticsNodes().isNotEmpty() }
            screenshot("audiobook-r4-discovery")
            ui.onAllNodesWithText("搜索全部听书源").assertCountEquals(0)
            // A single search action replaces the former two stacked input fields.
            ui.onNodeWithContentDescription("搜索全部听书源").performClick()
            ui.onNodeWithTag("audiobookAggregateSearch").assertIsDisplayed()
            pressBack()
            ui.onNodeWithTag("audiobookSources").assertIsDisplayed()
            if (app.plugins.audiobookPlugins().any { it.id == "com.iduanju.audiobook.lrts" }) {
                ui.onNodeWithText("懒人听书", useUnmergedTree = true).performClick()
                ui.waitUntil(30_000) { runCatching { ui.onNodeWithText("有声小说", useUnmergedTree = true).assertIsDisplayed(); true }.getOrDefault(false) }
                ui.onNodeWithText("喜马拉雅听书", useUnmergedTree = true).performClick()
                ui.onNodeWithText("玄幻", useUnmergedTree = true).assertExists()
            }
            pressBack()
            ui.onNodeWithTag("audiobookLibrary").assertIsDisplayed()
            assertNotNull(app.audiobookStore.recents)
        }
    }

    private fun screenshot(name: String) {
        ui.waitForIdle()
        val ins = InstrumentationRegistry.getInstrumentation()
        val image = ins.uiAutomation.takeScreenshot() ?: error("Screenshot unavailable")
        try { File(ins.targetContext.getExternalFilesDir(null), "$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        finally { image.recycle() }
    }
}
