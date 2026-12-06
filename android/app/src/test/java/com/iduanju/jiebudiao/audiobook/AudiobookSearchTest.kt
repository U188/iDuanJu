package com.iduanju.jiebudiao.audiobook

import com.iduanju.jiebudiao.core.plugin.Audiobook
import com.iduanju.jiebudiao.core.plugin.AudiobookSearchPage
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class AudiobookSearchTest {
    private fun source(id: String, searchable: Boolean = true) = AudiobookSearchSource(id, id, "1", searchable)
    private fun page(source: String, id: String, more: Boolean = false) = AudiobookSearchPage(listOf(Audiobook(source, id, id)), more)

    @Test fun oneFailedSourceDoesNotHideOthersAndRetryKeepsPagination() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        var failed = true
        val calls = mutableListOf<Pair<String, Int>>()
        val controller = AudiobookSearchController(scope) { id, _, pageNumber ->
            calls += id to pageNumber
            if (id == "bad" && failed) error("offline")
            page(id, "book$pageNumber", pageNumber == 1)
        }
        try {
            controller.submit("故事", listOf(source("ok"), source("bad"), source("none", false)))
            val ok = controller.results[0]; val bad = controller.results[1]
            assertEquals(1, ok.items.size)
            assertNotNull(bad.error)
            assertFalse(calls.any { it.first == "none" })
            failed = false
            controller.load(bad)
            controller.load(ok)
            assertEquals(listOf("book1", "book2"), ok.items.map { it.id })
            assertEquals(1, bad.items.size)
            assertEquals(listOf("ok" to 1, "bad" to 1, "bad" to 1, "ok" to 2), calls)
        } finally { scope.cancel() }
    }

    @Test fun lateCancelledQueryCannotReplaceNewResults() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val old = CompletableDeferred<AudiobookSearchPage>()
        val controller = AudiobookSearchController(scope) { id, query, _ ->
            if (query == "old") withContext(NonCancellable) { old.await() } else page(id, query)
        }
        try {
            controller.submit("old", listOf(source("a")))
            controller.submit("new", listOf(source("a")))
            old.complete(page("a", "old"))
            yield()
            assertEquals("new", controller.query)
            assertEquals("new", controller.results.single().items.single().id)
        } finally { scope.cancel() }
    }

    @Test fun concurrencyIsBoundedAndRemovedSourcesLoseTheirResults() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val gate = CompletableDeferred<Unit>()
        var started = 0
        val controller = AudiobookSearchController(scope) { id, _, _ -> started++; gate.await(); page(id, "1") }
        try {
            controller.submit("book", (1..5).map { source("$it") })
            assertEquals(3, started)
            gate.complete(Unit)
            yield()
            assertEquals(5, started)
            controller.submit("book", listOf(source("1")))
            assertEquals(listOf("1"), controller.results.map { it.source.id })
        } finally { scope.cancel() }
    }
}
