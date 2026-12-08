package com.iduanju.jiebudiao.novel

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.iduanju.jiebudiao.core.novel.*

/** Source debug run for [NovelSourceDebugSheet]; survives rotation, stopped/reset when the sheet is dismissed. */
internal class NovelDebugViewModel : ViewModel() {
    var busy by mutableStateOf(false)
        private set
    val events = mutableStateListOf<LegadoTools.DebugEvent>()
    var succeeded by mutableStateOf<Boolean?>(null)
        private set
    private var job: Job? = null
    private var gen = 0
    private var started = false
    private var boundId: String? = null

    /** One shared instance per host entry: switching source resets the previous run. */
    fun bind(id: String) { if (boundId == id) return; boundId = id; reset() }

    fun startOnce(source: NovelSource, query: String) { if (!started) run(source, query) }

    fun run(source: NovelSource, query: String) {
        started = true
        job?.cancel()
        val g = ++gen
        events.clear(); succeeded = null; busy = true
        job = viewModelScope.launch {
            try {
                val report = withContext(Dispatchers.IO) {
                    LegadoTools.debug(source, query) { ev ->
                        viewModelScope.launch(Dispatchers.Main) { if (g == gen) events.add(ev) }
                    }
                }
                if (g == gen) succeeded = report.succeeded
            } finally { if (g == gen) busy = false }
        }
    }

    fun stop() { gen++; job?.cancel(); job = null; busy = false }

    fun reset() { stop(); events.clear(); succeeded = null; started = false }
}

/** Batch validation for [NovelSourceCheckSheet]; survives rotation, stopped/reset when the sheet is dismissed. */
internal class NovelCheckViewModel : ViewModel() {
    var busy by mutableStateOf(false)
        private set
    var done by mutableIntStateOf(0)
        private set
    var total by mutableIntStateOf(0)
        private set
    var started by mutableStateOf(false)
        private set
    val results = mutableStateListOf<LegadoTools.CheckResult>()
    private var job: Job? = null
    private var gen = 0

    fun start(sources: List<NovelSource>, keyword: String) {
        job?.cancel()
        val g = ++gen
        started = true
        results.clear(); done = 0; total = sources.size; busy = true
        job = viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    LegadoTools.checkBatch(
                        sources = sources,
                        keyword = keyword,
                        concurrency = 4,
                        checkContent = true,
                        isCancelled = { !isActive },
                    ) { d, t, r ->
                        viewModelScope.launch(Dispatchers.Main) { if (g == gen) { done = d; total = t; results.add(r) } }
                    }
                }
            } finally { if (g == gen) busy = false }
        }
    }

    fun stop() { gen++; job?.cancel(); job = null; busy = false }

    fun reset() { stop(); results.clear(); done = 0; total = 0; started = false }
}
