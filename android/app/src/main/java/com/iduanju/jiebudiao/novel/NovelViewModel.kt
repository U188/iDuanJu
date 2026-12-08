package com.iduanju.jiebudiao.novel

import com.iduanju.jiebudiao.core.novel.*
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

/**
 * Task scheduling for [NovelScreen]: shared busy/error state plus generation-scoped read and rank jobs.
 * Read/rank/prefetch are still cancelled by the screen on dispose (home pager recreates the page);
 * downloads live in [viewModelScope] so they survive configuration changes.
 */
class NovelViewModel : ViewModel() {
    var busy by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    var readGeneration by mutableIntStateOf(0)
    var readJob by mutableStateOf<Job?>(null)
    var rankGeneration by mutableIntStateOf(0)
    var rankJob by mutableStateOf<Job?>(null)

    var downloadError by mutableStateOf<String?>(null)
    var downloadBusy by mutableStateOf(false)
    var downloadDone by mutableIntStateOf(0)
    var downloadTotal by mutableIntStateOf(0)
    var downloadJob by mutableStateOf<Job?>(null)
    var prefetchJob by mutableStateOf<Job?>(null)

    var cachedCount by mutableIntStateOf(0)
    var shelfRevision by mutableIntStateOf(0)
    var alternatives by mutableStateOf<List<Pair<NovelSource, NovelHit>>>(emptyList())
    var switchBusy by mutableStateOf(false)
    var switchJob by mutableStateOf<Job?>(null)
    internal val searchResults = NovelSearchResults()

    fun submitSearch(sources: List<NovelSource>, query: String) =
        searchResults.submit(viewModelScope, sources, query)

    /** Warms the next [count] chapters after [index]; one failed neighbor must not starve the rest. */
    fun prefetchFrom(cache: NovelCache, s: NovelSource, bookUrl: String, toc: List<NovelChapter>, index: Int, count: Int) {
        prefetchJob?.cancel()
        if (count <= 0) return
        prefetchJob = viewModelScope.launch(Dispatchers.IO) {
            val active = currentCoroutineContext()
            for (i in NovelPrefetchPlan.indices(index, toc.size, count)) {
                active.ensureActive()
                try {
                    cache.load(s.id, bookUrl, toc[i].url, checkActive = { active.ensureActive() }) {
                        NovelSources.content(s, toc[i], toc.getOrNull(i + 1)?.url, bookUrl)
                    }
                } catch (e: CancellationException) { throw e } catch (_: Exception) { }
            }
        }
    }

    fun launchTask(context: CoroutineContext = EmptyCoroutineContext, block: suspend CoroutineScope.() -> Unit): Job =
        viewModelScope.launch(context, block = block)

    fun work(block: suspend () -> Unit) {
        if (busy) return
        busy = true; error = null
        viewModelScope.launch {
            try { block() } catch (e: CancellationException) { throw e } catch (e: Exception) { error = e.message ?: "操作失败" }
            finally { busy = false }
        }
    }

    // Chapter jumps always preempt any slow in-flight chapter load instead of silently dropping clicks.
    fun launchRead(block: suspend () -> Unit) {
        readJob?.cancel()
        val token = ++readGeneration
        busy = true; error = null
        readJob = viewModelScope.launch {
            try { block() } catch (e: CancellationException) { throw e } catch (e: Exception) { if (token == readGeneration) error = e.message ?: "章节读取失败" }
            finally { if (token == readGeneration) busy = false }
        }
    }

    // Rank/search jobs are cancellable and generation-scoped. An old source response (including
    // A → B → A switches) must not replace the newest filter selection or clear its busy state.
    fun rankWork(block: suspend (Int) -> Unit) {
        rankJob?.cancel(); val token = ++rankGeneration; busy = true; error = null
        rankJob = viewModelScope.launch {
            try { block(token) } catch (e: CancellationException) { throw e } catch (e: Exception) { if (token == rankGeneration) error = e.message ?: "操作失败" }
            finally { if (token == rankGeneration) busy = false }
        }
    }

    override fun onCleared() {
        rankGeneration++
        readGeneration++
        readJob?.cancel()
        rankJob?.cancel()
        prefetchJob?.cancel()
        downloadJob?.cancel()
        switchJob?.cancel()
        searchResults.stop()
    }
}
