package com.iduanju.jiebudiao.music

import org.junit.After
import org.junit.Assert.*
import org.junit.Test

class AppAudioArbiterTest {
    @After fun cleanup() {
        AppAudioArbiter.interruptionHooks.clear()
        AppAudioArbiter.musicHooks = null
        AppAudioArbiter.videoHooks = null
        AppAudioArbiter.clearPendingResume()
        AppAudioArbiter.release(AppAudioArbiter.activeOwner)
    }

    @Test fun switchingFromAudiobookCancelsPendingChapterLoad() {
        var interrupted = 0
        AppAudioArbiter.interruptionHooks[this] = AppAudioArbiter.Owner.AUDIOBOOK to { interrupted++ }
        AppAudioArbiter.claim(AppAudioArbiter.Owner.AUDIOBOOK)
        AppAudioArbiter.claim(AppAudioArbiter.Owner.AUDIOBOOK)
        assertEquals(0, interrupted)
        AppAudioArbiter.claim(AppAudioArbiter.Owner.MUSIC)
        assertEquals(1, interrupted)
        assertEquals(AppAudioArbiter.Owner.MUSIC, AppAudioArbiter.activeOwner)
    }

    @Test fun oldPlayerReleaseDuringTakeoverCannotResumeMusic() {
        var musicPlaying = true
        var resumed = 0
        AppAudioArbiter.musicHooks = object : AppAudioArbiter.MusicHooks {
            override fun isPlaying() = musicPlaying
            override fun fadeOutAndPause() { musicPlaying = false }
            override fun fadeInAndResume() { resumed++; musicPlaying = true }
        }
        AppAudioArbiter.claim(AppAudioArbiter.Owner.MUSIC, 0)
        AppAudioArbiter.claim(AppAudioArbiter.Owner.NOVEL_AUDIO, 10)
        assertFalse(musicPlaying)
        AppAudioArbiter.interruptionHooks[this] = AppAudioArbiter.Owner.NOVEL_AUDIO to {
            AppAudioArbiter.release(AppAudioArbiter.Owner.NOVEL_AUDIO, 20, true)
        }
        AppAudioArbiter.claim(AppAudioArbiter.Owner.AUDIOBOOK, 20)
        assertEquals(0, resumed)
        assertEquals(AppAudioArbiter.Owner.AUDIOBOOK, AppAudioArbiter.activeOwner)
        AppAudioArbiter.release(AppAudioArbiter.Owner.NOVEL_AUDIO, 30, true)
        assertEquals(0, resumed)
    }
}
