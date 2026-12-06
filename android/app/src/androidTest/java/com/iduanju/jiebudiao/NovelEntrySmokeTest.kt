package com.iduanju.jiebudiao

import android.content.Intent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.pressBack
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test

/** Exercises ART verification and Compose rendering, which JVM compilation cannot validate. */
class NovelEntrySmokeTest {
    @get:Rule val ui = createEmptyComposeRule()

    @Test fun bottomNavigationOpensNovelAndRankPage() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val intent = Intent(context, MainActivity::class.java)
        ActivityScenario.launch<MainActivity>(intent).use {
            ui.onAllNodesWithText("小说").onLast().performClick()
            ui.waitUntil(15_000) {
                runCatching { ui.onNodeWithTag("novel.shelf").assertIsDisplayed(); true }.getOrDefault(false)
            }
            ui.onNodeWithTag("novel.shelf").assertIsDisplayed()
            ui.onNodeWithText("排行榜").performClick()
            ui.onNodeWithText("小说榜单").assertIsDisplayed()
            pressBack()
            ui.onNodeWithTag("novel.shelf").assertIsDisplayed()
        }
    }
}
