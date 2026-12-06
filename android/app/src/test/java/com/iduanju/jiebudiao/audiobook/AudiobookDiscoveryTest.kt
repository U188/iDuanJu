package com.iduanju.jiebudiao.audiobook

import com.iduanju.jiebudiao.core.plugin.*
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class AudiobookDiscoveryTest {
    private val source = AudioDiscoverySource("com.test.audio", "源 A", "1", true, true)
    private val categories = listOf(AudiobookCategory("editor", "主编推荐", group = "书城"),
        AudiobookCategory("new", "最近更新", group = "书城"), AudiobookCategory("rank", "热榜", group = "排行榜", isRank = true))
    private fun page(id: String, more: Boolean = false, cursor: String? = null) = AudiobookBrowsePage(
        items = listOf(Audiobook(source.id, id, id)), hasMore = more, nextCursor = cursor)

    @Test fun fanqieStyleGroupsBootstrapFirstListAndSwitchWithoutRefetchingCachedPages() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val calls = mutableListOf<String>()
        val controller = AudiobookDiscoveryController(scope,
            { calls += "home:$it"; AudiobookBrowsePage(categories = categories) },
            { id, cat, pageNumber, _ -> calls += "$id:$cat:$pageNumber"; page(cat) })
        try {
            controller.activate(source)
            val s = controller.active!!
            assertEquals(listOf("书城", "排行榜"), s.groups.map { it.title })
            assertEquals("editor", s.page.content!!.items.single().id)
            controller.selectGroup(s.groups.last())
            assertEquals("rank", s.selected!!.id)
            assertTrue(s.selected!!.isRank)
            controller.selectGroup(s.groups.first())
            assertEquals(3, calls.size)
            controller.activate(null)
            controller.activate(source)
            assertEquals(3, calls.size)
        } finally { scope.cancel() }
    }

    @Test fun cancelledSourceCannotPublishLateHomeAndDoesNotLoadOffscreenCategories() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val old = CompletableDeferred<AudiobookBrowsePage>()
        val requests = mutableListOf<String>()
        val controller = AudiobookDiscoveryController(scope,
            { id -> if (id == source.id) withContext(NonCancellable) { old.await() } else AudiobookBrowsePage(categories = categories) },
            { id, _, _, _ -> requests += id; page(id) })
        try {
            controller.activate(source)
            val next = source.copy(id = "com.test.next")
            controller.activate(next)
            old.complete(AudiobookBrowsePage(categories = categories))
            yield()
            assertEquals(next, controller.active!!.source)
            assertEquals(listOf(next.id), requests)
        } finally { scope.cancel() }
    }

    @Test fun paginationRetryKeepsRowsAndCursorAndDetectsStalledSource() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        var fail = true
        val requests = mutableListOf<Pair<Int, String?>>()
        val controller = AudiobookDiscoveryController(scope, { AudiobookBrowsePage(categories = categories) },
            { _, _, p, cursor ->
                requests += p to cursor
                if (p == 2 && fail) error("temporary offline")
                when (p) { 1 -> page("1", true, "cursor-a"); 2 -> page("2", true, "cursor-b"); else -> page("2", true, "cursor-b") }
            })
        try {
            controller.activate(source)
            controller.loadMore()
            val state = controller.active!!.page
            assertNotNull(state.error)
            assertEquals(listOf("1"), state.content!!.items.map { it.id })
            fail = false
            controller.retry()
            assertEquals(listOf("1", "2"), state.content!!.items.map { it.id })
            assertEquals(listOf(1 to null, 2 to "cursor-a", 2 to "cursor-a"), requests)
            controller.loadMore()
            assertNotNull(state.error)
            assertEquals(2, state.content!!.items.size)
        } finally { scope.cancel() }
    }

    @Test fun refreshFailurePreservesCachedItemsAndUpgradeInvalidatesSourceSession() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        var failed = false
        var homeCalls = 0
        val controller = AudiobookDiscoveryController(scope,
            { homeCalls++; AudiobookBrowsePage(categories = categories) },
            { _, _, _, _ -> if (failed) error("offline") else page("book") })
        try {
            controller.activate(source)
            val old = controller.active!!
            failed = true
            controller.refresh()
            assertEquals("book", old.page.content!!.items.single().id)
            assertNotNull(old.page.error)
            val updated = source.copy(version = "2")
            controller.updateSources(listOf(updated))
            assertNull(controller.active)
            failed = false
            controller.activate(updated)
            assertNotSame(old, controller.active)
            assertEquals(2, homeCalls)
            controller.updateSources(emptyList())
            assertNull(controller.active)
        } finally { scope.cancel() }
    }

    @Test fun legacyHomeContentAndNestedCategoriesRemainUsable() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val child = AudiobookCategory("child", "玄幻")
        val root = AudiobookCategory("root", "男频", listOf(child))
        val controller = AudiobookDiscoveryController(scope,
            { page("featured").copy(categories = listOf(root)) },
            { _, id, _, _ -> page(id) })
        try {
            controller.activate(source)
            val s = controller.active!!
            assertTrue(s.homeSelected)
            assertEquals("featured", s.page.content!!.items.single().id)
            controller.selectGroup(s.groups.single())
            assertEquals("root", s.selected!!.id)
            controller.select(child, descend = true)
            assertEquals("child", s.selected!!.id)
            assertTrue(controller.back())
            assertEquals("root", s.selected!!.id)
            controller.showHome()
            assertEquals("featured", s.page.content!!.items.single().id)
        } finally { scope.cancel() }
    }
}
