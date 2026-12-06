package com.iduanju.jiebudiao.music

import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class MusicSearchControllerTest {
    private fun track(id: String) = MusicTrack(id = id, title = id, artist = "歌手", album = "", coverURL = "", duration = 120.0,
        sourceId = MusicSourceKind.PLUGIN.id, sourceTrackId = id)

    @Test fun submitsTrimmedQueriesAndIgnoresBlankInput() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val calls = mutableListOf<String>()
        val controller = MusicSearchController(scope) { query -> calls += query; listOf(track(query)) }
        try {
            controller.submit(" \n ")
            controller.submit("  音乐  ")
            assertEquals(listOf("音乐"), calls)
            assertEquals("音乐", controller.results.single().id)
            assertFalse(controller.searching)
        } finally { scope.cancel() }
    }

    @Test fun olderRepliesCannotReplaceTheLatestHistorySearch() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val old = CompletableDeferred<List<MusicTrack>>()
        val controller = MusicSearchController(scope) { query ->
            if (query == "old") withContext(NonCancellable) { old.await() } else listOf(track(query))
        }
        try {
            controller.submit("old")
            controller.submit("new")
            old.complete(listOf(track("old")))
            yield()
            assertEquals("new", controller.results.single().id)
            assertFalse(controller.searching)
        } finally { scope.cancel() }
    }

    @Test fun clearingInputPreventsLateResultsFromReappearing() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val pending = CompletableDeferred<List<MusicTrack>>()
        val controller = MusicSearchController(scope) { withContext(NonCancellable) { pending.await() } }
        try {
            controller.submit("old")
            controller.clear()
            pending.complete(listOf(track("old")))
            yield()
            assertTrue(controller.results.isEmpty())
            assertFalse(controller.searching)
            assertNull(controller.error)
        } finally { scope.cancel() }
    }

    @Test fun failureStopsLoadingAndAllowsAnotherSearch() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val controller = MusicSearchController(scope) { query ->
            if (query == "bad") error("private-token") else listOf(track(query))
        }
        try {
            controller.submit("bad")
            assertFalse(controller.searching)
            assertNotNull(controller.error)
            assertFalse(controller.error.orEmpty().contains("private-token"))
            controller.submit("good")
            assertEquals("good", controller.results.single().id)
            assertNull(controller.error)
        } finally { scope.cancel() }
    }
}
