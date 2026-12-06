package com.iduanju.jiebudiao.audiobook

import org.junit.Assert.*
import org.junit.Test

class ChapterCompletionTrackerTest {
    @Test fun naturalEndIsRecordedOnceIncludingLastChapterAndSleepTimerEnd() {
        val tracker = ChapterCompletionTracker()
        tracker.begin("last-chapter")
        assertTrue(tracker.end("last-chapter", true))
        assertFalse(tracker.end("last-chapter", true))
    }

    @Test fun seekToEndAndPausedEndDoNotCount() {
        val tracker = ChapterCompletionTracker()
        tracker.begin("one")
        tracker.seek(100, 100)
        assertFalse(tracker.end("one", true))
        tracker.seek(10, 100)
        assertFalse(tracker.end("one", false))
        assertTrue(tracker.end("one", true))
    }

    @Test fun oldChapterEventsAfterManualSwitchDoNotCount() {
        val tracker = ChapterCompletionTracker()
        tracker.begin("one")
        tracker.begin("two")
        assertFalse(tracker.end("one", true))
        assertFalse(tracker.end(null, true))
        assertTrue(tracker.end("two", true))
    }
}
