package com.iduanju.jiebudiao

import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.iduanju.jiebudiao.core.plugin.AudiobookDirectory
import com.iduanju.jiebudiao.music.DirectMusicCoil
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.request.SuccessResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File

class AudiobookCoverTest {
    @get:Rule val ui = createEmptyComposeRule()

    @Test fun pluginCoverLoadsThroughSharedMusicLoaderAndFullPlayerDisplaysArtwork() {
        val ins = InstrumentationRegistry.getInstrumentation()
        val app = ins.targetContext.applicationContext as IdjApp
        org.junit.Assume.assumeTrue(ins.targetContext.packageName == "com.iduanju.jiebudiao.audiobooktest")
        val source = app.plugins.audiobook("com.iduanju.audiobook.ximalaya")
        val book = source.detail("3196")
        assertTrue(book.cover.startsWith("idjimg://"))
        val request = ImageRequest.Builder(app).data(book.cover).size(300).allowHardware(false)
            .memoryCachePolicy(CachePolicy.DISABLED).diskCachePolicy(CachePolicy.DISABLED).build()
        val result = runBlocking { DirectMusicCoil.get(app).execute(request) }
        assertTrue("The shared music loader must decode a plugin reference: $result", result is SuccessResult)
        val directory = AudiobookDirectory().append(source.chapters(book.id, AudiobookDirectory()))
        ActivityScenario.launch<MainActivity>(Intent(app, MainActivity::class.java).putExtra("route", "audiobook")).use {
            try {
                // Set up the real player overlay then pause before its IO work returns; this test emits no audio.
                ins.runOnMainSync { app.audiobookPlayer.start(book, directory.chapters.first(), directory); app.audiobookPlayer.pause() }
                ui.waitUntil(20_000) { runCatching { ui.onNodeWithTag("audiobookPlayerCover", useUnmergedTree = true).assertIsDisplayed(); true }.getOrDefault(false) }
                ui.waitUntil(20_000) {
                    runCatching {
                        val bitmap = ui.onNodeWithTag("audiobookPlayerCover", useUnmergedTree = true).captureToImage().asAndroidBitmap()
                        val colors = HashSet<Int>()
                        for (x in 0 until bitmap.width step 8) for (y in 0 until bitmap.height step 8) colors += bitmap.getPixel(x, y)
                        colors.size > 200
                    }.getOrDefault(false)
                }
                val image = ins.uiAutomation.takeScreenshot() ?: error("Screenshot unavailable")
                try { File(app.getExternalFilesDir(null), "audiobook-r4-player.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) } }
                finally { image.recycle() }
            } finally { ins.runOnMainSync { app.audiobookPlayer.stop() } }
        }
    }
}
