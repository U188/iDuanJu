package com.iduanju.jiebudiao.tg

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.iduanju.jiebudiao.IdjApp
import com.iduanju.jiebudiao.core.tg.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * State for [TGBotSheet]'s /start round-trip so a rotation mid-request keeps the reply.
 * [reset] is called when the sheet is dismissed so reopening starts clean.
 */
class TGBotSheetViewModel : ViewModel() {
    var replies by mutableStateOf<List<TGPost>>(emptyList())
    var running by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    private var job: Job? = null

    fun start(link: TGBotLink) {
        if (running) return
        running = true
        error = null
        job = viewModelScope.launch {
            try {
                replies = IdjApp.instance.tdlib.startBot(link)
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                error = t.message ?: "发送失败"
            } finally {
                running = false
            }
        }
    }

    fun reset() {
        job?.cancel()
        job = null
        replies = emptyList()
        running = false
        error = null
    }
}
