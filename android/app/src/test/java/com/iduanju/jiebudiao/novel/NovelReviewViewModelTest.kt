package com.iduanju.jiebudiao.novel

import com.iduanju.jiebudiao.core.novel.LegadoReview
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Guards the shared-instance binding: one ViewModel serves every chapter of a host entry, so
 * bind() must be a no-op for the same source+chapter but reset all loaded state for a new one,
 * otherwise the previous chapter's reviews leak into the next chapter.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class NovelReviewViewModelTest {
    @Before fun setMain() { Dispatchers.setMain(UnconfinedTestDispatcher()) }
    @After fun resetMain() { Dispatchers.resetMain() }

    @Test
    fun bindSameKeyKeepsLoadedStateAndNewKeyRebindsClean() {
        val vm = NovelReviewViewModel()
        vm.bind("source-1/chapter-1")
        assertTrue(vm.busy)
        assertNull(vm.summary)

        // Seed a loaded state as loadOnce() would leave it.
        vm.summary = LegadoReview.Summary(counts = mapOf(0 to 3), paraData = mapOf(0 to "tok"))
        vm.selectedPara = 0
        vm.detail = LegadoReview.DetailPage(items = emptyList())
        vm.busy = false
        vm.error = "old error"

        vm.bind("source-1/chapter-1")
        assertNotNull("same-key bind must not wipe the loaded summary", vm.summary)
        assertEquals(0, vm.selectedPara)
        assertNotNull(vm.detail)
        assertFalse(vm.busy)
        assertEquals("old error", vm.error)

        vm.bind("source-1/chapter-2")
        assertNull("new chapter must not show the previous chapter's summary", vm.summary)
        assertNull(vm.selectedPara)
        assertNull(vm.detail)
        assertNull(vm.error)
        assertTrue("new chapter starts in the loading state", vm.busy)

        // Binding a different source under the same chapter title is also a new key.
        vm.selectedPara = 7
        vm.bind("source-2/chapter-2")
        assertNull(vm.selectedPara)
    }
}
