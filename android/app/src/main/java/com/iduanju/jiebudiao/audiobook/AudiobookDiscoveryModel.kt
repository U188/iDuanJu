package com.iduanju.jiebudiao.audiobook

import androidx.compose.runtime.*
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.iduanju.jiebudiao.core.plugin.*
import kotlinx.coroutines.*

internal data class AudioDiscoverySource(val id: String, val name: String, val version: String, val home: Boolean, val category: Boolean)
internal data class AudioDiscoveryGroup(val key: String, val title: String, val entries: List<AudiobookCategory>)

/** Accept both the novel-style flat group contract and recursively nested audiobook categories. */
internal fun audioDiscoveryGroups(categories: List<AudiobookCategory>): List<AudioDiscoveryGroup> {
    val out = linkedMapOf<String, AudioDiscoveryGroup>()
    categories.forEach { cat ->
        if (cat.group.isNotBlank()) {
            val key = "group:${cat.group}"
            out[key] = AudioDiscoveryGroup(key, cat.group, out[key]?.entries.orEmpty() + cat)
        } else {
            out["category:${cat.id}"] = AudioDiscoveryGroup("category:${cat.id}", cat.name,
                if (cat.children.isEmpty()) listOf(cat) else listOf(cat.copy(name = "全部")) + cat.children)
        }
    }
    return out.values.toList()
}

internal class AudioDiscoveryPage {
    var content by mutableStateOf<AudiobookBrowsePage?>(null)
    var busy by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    var failedMore = false
    var nextPage = 1
    var cursor: String? = null
    val cursors = mutableSetOf<String>()
    var scrollIndex = 0
    var scrollOffset = 0
}

internal class AudioDiscoverySession(val source: AudioDiscoverySource) {
    val home = AudioDiscoveryPage()
    val pages = linkedMapOf<String, AudioDiscoveryPage>()
    var groupKey by mutableStateOf("")
    var selected by mutableStateOf<AudiobookCategory?>(null)
    var trail by mutableStateOf<List<AudiobookCategory>>(emptyList())
    var homeSelected by mutableStateOf(false)
    var generation = 0
    var job: Job? = null
    var pending: AudioDiscoveryPage? = null
    val groups get() = audioDiscoveryGroups(home.content?.categories.orEmpty())
    val page get() = if (homeSelected || selected == null) home else pages.getOrPut(selected!!.id) { AudioDiscoveryPage() }
    fun cancel() {
        generation++
        job?.cancel(); job = null
        pending?.busy = false; pending = null
    }
}

/** Only the visible source loads. Cancelled or obsolete calls never publish their results. */
internal class AudiobookDiscoveryController(
    private val scope: CoroutineScope,
    private val loadHome: suspend (String) -> AudiobookBrowsePage,
    private val loadCategory: suspend (String, String, Int, String?) -> AudiobookBrowsePage,
    private val timeoutMs: Long = 30_000,
) {
    private val sessions = linkedMapOf<String, AudioDiscoverySession>()
    var active by mutableStateOf<AudioDiscoverySession?>(null); private set

    fun updateSources(sources: List<AudioDiscoverySource>) {
        sessions.keys.toList().forEach { id ->
            val session = sessions.getValue(id)
            if (sources.none { it == session.source }) {
                session.cancel(); sessions.remove(id)
                if (active === session) active = null
            }
        }
    }

    fun activate(source: AudioDiscoverySource?) {
        if (source == null) { active?.cancel(); active = null; return }
        val session = sessions.getOrPut(source.id) { AudioDiscoverySession(source) }
        if (active !== session) { active?.cancel(); active = session }
        if (session.home.content == null && session.home.error == null && !session.home.busy && source.home) bootstrap(session)
        else if (session.selected != null && session.page.content == null && session.page.error == null && !session.page.busy) load(session)
    }

    private fun bootstrap(session: AudioDiscoverySession, refresh: Boolean = false) {
        start(session, session.home, false, { loadHome(session.source.id) }) { result ->
            session.home.content = result
            // Lightweight home() may contain only categories, as the installed Fanqie source does.
            val groups = session.groups
            val previous = session.selected?.id
            fun find(nodes: List<AudiobookCategory>): AudiobookCategory? {
                for (node in nodes) { if (node.id == previous) return node; find(node.children)?.let { return it } }
                return null
            }
            val restored = find(result.categories)
            if (refresh) { session.pages.clear(); session.trail = emptyList() }
            val hasHomeContent = result.items.isNotEmpty() || result.sections.isNotEmpty()
            if (restored != null && session.source.category) session.selected = restored
            else {
                session.selected = if (!hasHomeContent && session.source.category) groups.firstOrNull()?.entries?.firstOrNull() else null
                session.homeSelected = session.selected == null
                session.groupKey = groups.firstOrNull()?.key.orEmpty()
                session.trail = emptyList()
            }
            if (!session.homeSelected && session.selected != null) load(session)
        }
    }

    fun selectGroup(group: AudioDiscoveryGroup) {
        val s = active ?: return
        s.groupKey = group.key
        s.trail = emptyList()
        group.entries.firstOrNull()?.let { select(it) }
    }

    fun select(category: AudiobookCategory, descend: Boolean = false) {
        val s = active ?: return
        if (!s.source.category) return
        s.cancel()
        if (descend) s.selected?.let { s.trail = s.trail + it } else s.trail = emptyList()
        s.selected = category; s.homeSelected = false
        if (s.page.content == null) load(s)
    }

    fun back(): Boolean {
        val s = active ?: return false
        val parent = s.trail.lastOrNull() ?: return false
        val trail = s.trail.dropLast(1)
        select(parent)
        s.trail = trail
        return true
    }

    fun showHome() {
        val s = active ?: return
        s.cancel(); s.homeSelected = true; s.trail = emptyList()
    }

    fun refresh() {
        val s = active ?: return
        if (s.homeSelected || s.home.content == null) bootstrap(s, refresh = true) else load(s, refresh = true)
    }

    fun retry() {
        val s = active ?: return
        if (s.home.content == null) bootstrap(s) else if (s.homeSelected) bootstrap(s, refresh = true)
        else load(s, more = s.page.failedMore, refresh = !s.page.failedMore)
    }

    fun loadMore() {
        val s = active ?: return
        if (!s.homeSelected && s.page.content?.hasMore == true && !s.page.busy && s.page.error == null) load(s, more = true)
    }

    private fun load(s: AudioDiscoverySession, more: Boolean = false, refresh: Boolean = false) {
        val category = s.selected ?: return
        val state = s.page
        if (state.busy || (!more && !refresh && state.content != null)) return
        val page = if (more) state.nextPage else 1
        val cursor = if (more) state.cursor else null
        start(s, state, more, { loadCategory(s.source.id, category.id, page, cursor) }) { result ->
            val old = state.content
            if (more && result.hasMore) {
                if (result.nextCursor != null && result.nextCursor in state.cursors) throw PluginException("E_PARSE", "书源返回了重复游标")
                if (result.items.isEmpty() || result.items.all { book -> old?.items.orEmpty().any { it.key == book.key } })
                    throw PluginException("E_PARSE", "书源分页未前进，请重试或更新听书源")
            }
            if (more && old != null) state.content = old.copy(items = (old.items + result.items).distinctBy { it.key },
                hasMore = result.hasMore, nextCursor = result.nextCursor)
            else { state.content = result; state.cursors.clear(); state.scrollIndex = 0; state.scrollOffset = 0 }
            state.nextPage = page + 1; state.cursor = result.nextCursor
            result.nextCursor?.let { state.cursors.add(it) }
            // Keep recent category pages without retaining an unbounded library of lists.
            while (s.pages.size > 24) s.pages.keys.firstOrNull { it != category.id }?.let { s.pages.remove(it) } ?: break
        }
    }

    private fun start(s: AudioDiscoverySession, state: AudioDiscoveryPage, more: Boolean,
        request: suspend () -> AudiobookBrowsePage, accept: (AudiobookBrowsePage) -> Unit) {
        s.cancel()
        val token = s.generation
        state.busy = true; state.error = null; state.failedMore = more; s.pending = state
        val job = scope.launch(start = CoroutineStart.LAZY) {
            try {
                val response = withTimeout(timeoutMs) { request() }
                ensureActive()
                if (active === s && token == s.generation) {
                    state.busy = false; s.pending = null
                    accept(response)
                }
            } catch (_: TimeoutCancellationException) {
                if (active === s && token == s.generation) state.error = "加载超时，可重试或切换听书源"
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { if (active === s && token == s.generation) state.error = audioError(e) }
            finally { if (token == s.generation) { state.busy = false; s.pending = null } }
        }
        s.job = job
        job.start()
    }
}

class AudiobookDiscoveryModel : ViewModel() {
    internal val controller = AudiobookDiscoveryController(viewModelScope,
        { id -> runInterruptible(Dispatchers.IO) { com.iduanju.jiebudiao.IdjApp.instance.plugins.audiobook(id).home() } },
        { id, cat, page, cursor -> runInterruptible(Dispatchers.IO) { com.iduanju.jiebudiao.IdjApp.instance.plugins.audiobook(id).category(cat, page, cursor) } })
}
