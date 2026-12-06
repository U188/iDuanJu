package com.iduanju.jiebudiao

import android.content.Intent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.iduanju.jiebudiao.core.plugin.AudiobookDirectory
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.Rule
import java.io.File

/** Opt-in external plugin smoke test; no source or media is bundled into the app. */
class AudiobookPluginLiveTest {
    @get:Rule val ui = createEmptyComposeRule()
    private val ins = InstrumentationRegistry.getInstrumentation()

    private fun <T> onMain(block: () -> T): T {
        var value: Result<T>? = null
        ins.runOnMainSync { value = runCatching(block) }
        return value!!.getOrThrow()
    }

    private fun await(message: String, timeoutMs: Long = 30_000, condition: () -> Boolean) {
        val end = android.os.SystemClock.elapsedRealtime() + timeoutMs
        while (!condition()) {
            check(android.os.SystemClock.elapsedRealtime() < end) { message }
            Thread.sleep(150)
        }
    }

    @Test fun externalPluginSearchPagesPlaybackAndResume() {
        val args = InstrumentationRegistry.getArguments()
        val bundlePath = args.getString("audiobookBundle")
        org.junit.Assume.assumeTrue("Requires an explicitly supplied external audiobook bundle", !bundlePath.isNullOrBlank())
        val app = ins.targetContext.applicationContext as IdjApp
        val bookId = requireNotNull(args.getString("audiobookBookId"))
        val keyword = requireNotNull(args.getString("audiobookQuery"))
        val installed = app.plugins.install(File(bundlePath!!).readText(), "本地听书测试")
        assertEquals("audiobook", installed.type)
        val plugin = app.plugins.audiobook(installed.id)
        val results = plugin.search(keyword, 1)
        assertTrue("Expected book must come from the real search result", results.items.any { it.id == bookId })
        val book = plugin.detail(bookId)
        var directory = AudiobookDirectory()
        directory = directory.append(plugin.chapters(bookId, directory))
        val firstPage = directory
        assertTrue("Fixture selection must have a second page", firstPage.hasMore)
        directory = directory.append(plugin.chapters(bookId, directory))
        assertTrue(directory.chapters.size > firstPage.chapters.size)
        assertEquals(directory.chapters.size, directory.chapters.map { it.id }.toSet().size)
        val first = firstPage.chapters.first()
        val second = firstPage.chapters[1]
        val audio = plugin.play(bookId, first.id)
        assertTrue(audio.url.startsWith("https://"))
        val evidence = JSONObject().put("pluginId", installed.id).put("version", installed.version)
            .put("searchCount", results.items.size).put("bookId", book.id).put("title", book.title)
            .put("firstPageCount", firstPage.chapters.size).put("twoPageCount", directory.chapters.size)
            .put("mediaHost", java.net.URI(audio.url).host)
        val player = app.audiobookPlayer
        ActivityScenario.launch<MainActivity>(Intent(app, MainActivity::class.java).putExtra("route", "audiobook")).use {
            try {
                onMain { player.start(book, first, firstPage) }
                await("Media session not created: ${onMain { player.error }}") { onMain { player.mediaSession != null || player.error != null } }
                onMain { player.mediaSession?.player?.volume = 0f }
                await("First chapter did not advance") { onMain { player.playing && player.positionMs > 1500 } }
                onMain { player.seek(30_000) }
                await("Seek failed") { onMain { player.positionMs >= 30_000 } }
                onMain { player.pause() }
                val saved = onMain { app.audiobookStore.progress(book) }
                assertNotNull(saved)
                assertEquals(first.id, saved!!.chapterId)
                assertTrue(saved.positionMs >= 30_000)
                evidence.put("savedPositionMs", saved.positionMs)
                onMain { player.start(book, directory = firstPage) }
                await("Resume failed") { onMain { player.playing && player.chapterId == first.id && player.positionMs >= saved.positionMs } }
                onMain { player.showPlayer = false }
                ui.onNodeWithTag("audiobookMiniPlayer").assertIsDisplayed()
                ui.onNodeWithTag("audiobookMiniPrevious").assertIsDisplayed().assertIsNotEnabled()
                ui.onNodeWithTag("audiobookMiniNext").assertIsDisplayed().performClick()
                await("Next chapter failed") { onMain { player.playing && player.chapterId == second.id && player.positionMs > 500 } }
                evidence.put("nextChapterId", second.id)
                ui.onNodeWithTag("audiobookMiniPrevious").performClick()
                await("Previous chapter failed") { onMain { player.playing && player.chapterId == first.id && player.positionMs > 500 } }
                ui.onNodeWithTag("audiobookMiniPrevious").assertIsNotEnabled()
                evidence.put("miniPlayerPreviousNext", "passed").put("result", "passed")
            } finally {
                onMain { player.stop() }
                File(app.getExternalFilesDir(null), "audiobook-plugin-live-result.json").writeText(evidence.toString(2))
            }
        }
    }
}
