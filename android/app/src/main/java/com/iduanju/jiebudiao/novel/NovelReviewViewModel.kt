package com.iduanju.jiebudiao.novel

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.iduanju.jiebudiao.core.novel.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Paragraph reviews for [NovelReviewSheet]; one instance per source+chapter, survives rotation. */
internal class NovelReviewViewModel : ViewModel() {
    // internal set: unit tests seed loaded state to verify bind() rebind semantics (no public setter).
    var summary by mutableStateOf<LegadoReview.Summary?>(null)
        internal set
    var selectedPara by mutableStateOf<Int?>(null)
        internal set
    var detail by mutableStateOf<LegadoReview.DetailPage?>(null)
        internal set
    var busy by mutableStateOf(true)
        internal set
    var error by mutableStateOf<String?>(null)
        internal set
    private var started = false
    private var job: Job? = null
    private var gen = 0
    private var boundKey: String? = null

    /** One shared instance per host entry: a new source/chapter cancels old work and starts clean. */
    fun bind(key: String) {
        if (boundKey == key) return
        boundKey = key
        gen++; job?.cancel(); job = null
        summary = null; selectedPara = null; detail = null; busy = true; error = null; started = false
    }

    fun loadOnce(source: NovelSource, chapter: NovelChapter, bookUrl: String, bookName: String) {
        if (started) return
        started = true
        val g = ++gen
        job = viewModelScope.launch {
            busy = true; error = null
            try {
                val s = withContext(Dispatchers.IO) { LegadoReview.summary(source, chapter, bookUrl, bookName) }
                if (g != gen) return@launch
                summary = s
                val first = s.counts.keys.sorted().firstOrNull()
                selectedPara = first
                if (first != null) {
                    val d = withContext(Dispatchers.IO) { LegadoReview.detail(source, chapter, first, s.paraData[first].orEmpty(), 1, bookUrl, bookName) }
                    if (g == gen) detail = d
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { if (g == gen) error = e.message ?: "段评加载失败" }
            finally { if (g == gen) busy = false }
        }
    }

    fun select(source: NovelSource, chapter: NovelChapter, idx: Int, bookUrl: String, bookName: String) {
        selectedPara = idx
        job?.cancel()
        val g = ++gen
        job = viewModelScope.launch {
            busy = true
            try {
                val d = withContext(Dispatchers.IO) { LegadoReview.detail(source, chapter, idx, summary?.paraData?.get(idx).orEmpty(), 1, bookUrl, bookName) }
                if (g == gen) detail = d
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { if (g == gen) error = e.message }
            finally { if (g == gen) busy = false }
        }
    }
}
