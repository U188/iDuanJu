package com.iduanju.jiebudiao.music

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Guards rapid-tap behaviour in the now-playing overlay: hammering the alternatives lookup must
 * keep only the latest request's result — a slow older reply (or its failure) arriving afterwards
 * must never replace the newest one or flip the loading flag back.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MusicAltsViewModelTest {
    @Before fun setMain() { Dispatchers.setMain(UnconfinedTestDispatcher()) }
    @After fun resetMain() { Dispatchers.resetMain() }

    private fun alt(id: String) = MusicAlternative(
        id = id,
        source = MusicSourceKind.QQ,
        track = MusicTrack(id = id, title = id, artist = "歌手", sourceId = MusicSourceKind.QQ.id),
        qualityLabel = "SQ",
        entitlement = MusicEntitlement.FULL,
        streamURL = "https://example.invalid/$id",
    )

    @Test
    fun rapidReloadsKeepOnlyLatestResult() = runBlocking {
        val vm = MusicAltsViewModel()
        val oldGate = CompletableDeferred<List<MusicAlternative>>()

        // First tap: slow request that ignores cancellation, like a blocking bridge call.
        vm.load { withContext(NonCancellable) { oldGate.await() } }
        assertTrue(vm.loadingAlts)

        // Second tap: fast request wins immediately.
        vm.load { listOf(alt("new")) }
        assertEquals(listOf(alt("new")), vm.alts)
        assertFalse(vm.loadingAlts)

        // The slow older reply finally lands; it must not overwrite the latest result.
        oldGate.complete(listOf(alt("old")))
        yield()
        yield()
        assertEquals(listOf(alt("new")), vm.alts)
        assertFalse(vm.loadingAlts)
    }

    @Test
    fun staleFailureDoesNotClearLatestResult() = runBlocking {
        val vm = MusicAltsViewModel()
        val oldGate = CompletableDeferred<Unit>()

        vm.load {
            withContext(NonCancellable) { oldGate.await() }
            error("old request failed")
        }
        vm.load { listOf(alt("new")) }
        assertEquals(listOf(alt("new")), vm.alts)

        oldGate.complete(Unit)
        yield()
        yield()
        assertEquals("a stale failure must not clear the latest alternatives", listOf(alt("new")), vm.alts)
        assertFalse(vm.loadingAlts)
    }

    @Test
    fun latestFailureClearsAlternativesAndStopsLoading() {
        val vm = MusicAltsViewModel()
        vm.load { listOf(alt("old")) }
        assertEquals(listOf(alt("old")), vm.alts)

        vm.load { error("network down") }
        assertTrue("a failed latest lookup clears the previous alternatives", vm.alts.isEmpty())
        assertFalse(vm.loadingAlts)
    }
}
