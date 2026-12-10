package com.iduanju.jiebudiao.ui.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class PlayerBufferingTest {
    @Test
    fun warmAndSeekUseTheSameAbsoluteRangePartition() {
        val total = 200L * 1024 * 1024
        val warm = SharedRangeBlockCache.rangeAt(0L, 512 * 1024, total - 1)!!
        assertEquals(0L, warm.start)
        assertEquals(64L * 1024 - 1, warm.end)

        val seekInsideChunk = 63_000L
        val sought = SharedRangeBlockCache.rangeAt(seekInsideChunk, 512 * 1024, total - 1)!!
        assertEquals(warm, sought)

        val medium = SharedRangeBlockCache.rangeAt(16L * 1024 * 1024, 512 * 1024, total - 1)!!
        assertEquals(16L * 1024 * 1024, medium.start)
        assertEquals(128L * 1024, medium.end - medium.start + 1)

        val large = SharedRangeBlockCache.rangeAt(64L * 1024 * 1024, 512 * 1024, total - 1)!!
        assertEquals(64L * 1024 * 1024, large.start)
        assertEquals(512L * 1024, large.end - large.start + 1)
        assertNotNull(SharedRangeBlockCache.rangeAt(total - 32, 512 * 1024, total - 1))
    }

    @Test
    fun sequentialPartitionHasNoDuplicateOrGapAtChunkSizeTransitions() {
        val total = 128L * 1024 * 1024
        var position = 0L
        var previousEnd = -1L
        repeat(3_000) {
            val block = SharedRangeBlockCache.rangeAt(position, 512 * 1024, total - 1)!!
            assertEquals("partition must be contiguous", previousEnd + 1, block.start)
            assertEquals("next position must advance", position, block.start)
            assert(block.end >= block.start)
            previousEnd = block.end
            position = block.end + 1
            if (position >= total) return
        }
        throw AssertionError("partition did not cover resource; stopped at $position")
    }

    @Test
    fun bufferingRangeIsClampedAndSeekStartsAtItsOwnPosition() {
        assertEquals(28_000L, PlaybackClock.clampBufferedStart(28_000, 45_000))
        // During a seek, the new read-ahead starts at the target, not at the old playhead.
        assertEquals(70_000L, PlaybackClock.clampBufferedStart(70_000, 90_000))
        assertEquals(100_000L, SharedRangeBlockCache.forwardBufferedStart(120_000, 150_000, 100_000))
    }
}
