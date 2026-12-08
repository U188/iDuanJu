package com.iduanju.jiebudiao.novel

import com.iduanju.jiebudiao.core.plugin.PluginNovelReview
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Guards the shared-instance binding for plugin novel reviews: bind() is a no-op for the same
 * plugin/book/chapter, but for a new one it must cancel the in-flight load and clear every piece
 * of the previous chapter's state so stale comments never render under the new chapter.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PluginNovelReviewViewModelTest {
    @Before fun setMain() { Dispatchers.setMain(UnconfinedTestDispatcher()) }
    @After fun resetMain() { Dispatchers.resetMain() }

    private fun review(id: String) = PluginNovelReview(
        id = id, author = "甲", avatar = "", rating = null, content = "内容$id", likes = 0, createdAtMs = 0L,
    )

    @Test
    fun bindSameKeyKeepsStateAndNewKeyCancelsAndClears() = runBlocking {
        val vm = PluginNovelReviewViewModel()
        vm.bind("plugin/book/chapter-1")
        vm.paragraphs = listOf(Triple(0, "第一段", 2))
        vm.paragraphsKey = "chapter-1"
        vm.selectedPara = 0
        vm.paraComments = listOf(review("c1"))
        vm.reviews = listOf(review("c2"))
        vm.busy = false
        vm.error = "old error"
        vm.loadedKey = "plugin/book/chapter-1"
        val genBefore = vm.gen

        vm.bind("plugin/book/chapter-1")
        assertEquals("same-key bind must keep loaded paragraphs", listOf(Triple(0, "第一段", 2)), vm.paragraphs)
        assertEquals(listOf(review("c1")), vm.paraComments)
        assertFalse(vm.busy)
        assertEquals("old error", vm.error)
        assertEquals("plugin/book/chapter-1", vm.loadedKey)
        assertEquals(genBefore, vm.gen)

        // An in-flight load for chapter-1 must not survive switching to chapter-2.
        val gate = CompletableDeferred<Unit>()
        val cancelled = CompletableDeferred<Unit>()
        val job = vm.scope.launch {
            try {
                gate.await()
            } catch (e: CancellationException) {
                cancelled.complete(Unit)
                throw e
            }
        }
        vm.loadJob = job

        vm.bind("plugin/book/chapter-2")

        withTimeout(5_000) { cancelled.await() }
        job.join()
        assertTrue("in-flight load for the old chapter must be cancelled", job.isCancelled)
        assertTrue(vm.paragraphs.isEmpty())
        assertEquals("", vm.paragraphsKey)
        assertEquals(0, vm.selectedPara)
        assertTrue(vm.paraComments.isEmpty())
        assertTrue(vm.reviews.isEmpty())
        assertNull(vm.error)
        assertTrue("new chapter starts in the loading state", vm.busy)
        assertNull("loadedKey must be cleared so the new chapter reloads", vm.loadedKey)
        assertEquals(genBefore + 1, vm.gen)
    }
}
