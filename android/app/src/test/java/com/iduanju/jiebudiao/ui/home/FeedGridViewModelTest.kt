package com.iduanju.jiebudiao.ui.home

import com.iduanju.jiebudiao.core.hongguo.HGPage
import com.iduanju.jiebudiao.core.hongguo.HGSeries
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Guards the scope fix for the feed grid: switching category must cancel the old category's
 * request (one shared ViewModel per site), and a pull-to-refresh must reset the saved scroll
 * position kept in the bucket.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class FeedGridViewModelTest {
    @Before fun setMain() { Dispatchers.setMain(UnconfinedTestDispatcher()) }
    @After fun resetMain() { Dispatchers.resetMain() }

    private fun series(id: String) = HGSeries(seriesId = id, title = id)

    @Test
    fun refreshReplacesItemsAndResetsScrollPosition() = runBlocking {
        val bucket = FeedGridCache.Bucket(
            items = mutableListOf(series("old")),
            page = 3, hasMore = true, loaded = true, firstIndex = 42, firstOffset = 99,
        )
        val vm = FeedGridViewModel()
        vm.bind(bucket)

        vm.more(
            load = { cat, page ->
                assertEquals("", cat)
                assertEquals("refresh must reload page 1", 1, page)
                HGPage(listOf(series("new-1"), series("new-2")), hasMore = false)
            },
            cat = "",
            reset = true,
        )

        assertEquals("refresh must zero the saved scroll index", 0, bucket.firstIndex)
        assertEquals("refresh must zero the saved scroll offset", 0, bucket.firstOffset)
        assertEquals(listOf("new-1", "new-2"), vm.items.map { it.seriesId })
        assertEquals(listOf("new-1", "new-2"), bucket.items.map { it.seriesId })
        assertEquals(2, vm.page)
        assertEquals(2, bucket.page)
        assertFalse(vm.hasMore)
        assertFalse(bucket.hasMore)
        assertTrue(bucket.loaded)
        assertFalse(vm.loading)
        assertFalse(vm.refreshing)
        assertNull(vm.error)
    }

    @Test
    fun switchingCategoryCancelsOldRequestAndReseeds() = runBlocking {
        val bucketA = FeedGridCache.Bucket(items = mutableListOf(series("a-1")), page = 2, hasMore = true, loaded = true)
        val bucketB = FeedGridCache.Bucket(items = mutableListOf(series("b-1")), page = 4, hasMore = false, loaded = true)
        val vm = FeedGridViewModel()
        vm.bind(bucketA)

        // load() is a blocking (non-suspend) call like a real network fetch, run on Dispatchers.IO:
        // gate it with a latch instead of a Deferred so cancellation must do its work at the
        // withContext boundary, exactly as in production.
        val started = java.util.concurrent.CountDownLatch(1)
        val release = java.util.concurrent.CountDownLatch(1)
        val job = vm.launch {
            vm.more(
                load = { _, _ ->
                    started.countDown()
                    release.await(10, java.util.concurrent.TimeUnit.SECONDS)
                    HGPage(listOf(series("a-late")), hasMore = true)
                },
                cat = "a",
            )
        }
        assertTrue("load must start", started.await(5, java.util.concurrent.TimeUnit.SECONDS))
        assertTrue(vm.loading)

        // Switching category reuses the same ViewModel; the old request must be cancelled.
        vm.bind(bucketB)
        assertTrue("old category request must be cancelled on switch", job.isCancelled)

        // Let the blocked fetch finally return; its late result must be discarded.
        release.countDown()
        job.join()
        assertEquals(listOf("b-1"), vm.items.map { it.seriesId })
        assertEquals(4, vm.page)
        assertFalse(vm.hasMore)
        assertFalse(vm.loading)
        assertFalse(vm.refreshing)
        assertNull(vm.error)
        // The cancelled load must not have polluted either bucket.
        assertEquals(listOf("a-1"), bucketA.items.map { it.seriesId })
        assertEquals(listOf("b-1"), bucketB.items.map { it.seriesId })
    }

    @Test
    fun bindSameBucketIsNoOpAndBindNewBucketReseeds() {
        val bucketA = FeedGridCache.Bucket(items = mutableListOf(series("a-1")), page = 2, hasMore = true, loaded = true)
        val bucketB = FeedGridCache.Bucket(items = mutableListOf(series("b-1")), page = 5, hasMore = false, loaded = true)
        val vm = FeedGridViewModel()
        vm.bind(bucketA)
        vm.page = 9
        vm.error = "stale"

        vm.bind(bucketA)
        assertEquals("rebinding the same bucket must keep in-flight paging state", 9, vm.page)
        assertEquals("stale", vm.error)

        vm.bind(bucketB)
        assertEquals(listOf("b-1"), vm.items.map { it.seriesId })
        assertEquals(5, vm.page)
        assertFalse(vm.hasMore)
        assertNull(vm.error)
        assertFalse(vm.loading)
        assertFalse(vm.refreshing)
    }
}
