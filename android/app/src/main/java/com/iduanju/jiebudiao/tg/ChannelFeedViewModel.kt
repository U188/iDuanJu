package com.iduanju.jiebudiao.tg

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Runs [ChannelFeedPage] refreshes in [viewModelScope] so a rotation mid-refresh neither cancels
 * the request nor desyncs the pull-to-refresh indicator. Feed data itself lives in TGStore.
 */
class ChannelFeedViewModel : ViewModel() {
    var refreshing by mutableStateOf(false)

    fun launch(block: suspend CoroutineScope.() -> Unit): Job = viewModelScope.launch(block = block)
}
