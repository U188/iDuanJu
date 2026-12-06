package com.iduanju.jiebudiao.music

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

internal class MusicSearchController(
    private val scope: CoroutineScope,
    private val search: suspend (String) -> List<MusicTrack>,
) {
    var results by mutableStateOf<List<MusicTrack>>(emptyList())
        private set
    var searching by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    private var generation = 0
    private var job: Job? = null

    fun submit(query: String) {
        val term = query.trim()
        if (term.isEmpty()) return
        clear()
        val token = generation
        searching = true
        job = scope.launch {
            try {
                val found = search(term)
                ensureActive()
                if (token == generation) results = found
            } catch (failure: CancellationException) {
                throw failure
            } catch (_: Exception) {
                if (token == generation) error = "搜索失败，请重试"
            } finally {
                if (token == generation) searching = false
            }
        }
    }

    fun clear() {
        generation++
        job?.cancel()
        job = null
        results = emptyList()
        searching = false
        error = null
    }
}
