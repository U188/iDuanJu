package com.iduanju.jiebudiao.music

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Owns [MusicSettingsScreen] side effects (account sync, plugin/subscription refresh, NAS fetch)
 * so they survive configuration changes instead of dying with the composition.
 */
class MusicSettingsViewModel : ViewModel() {
    var toast by mutableStateOf<String?>(null)

    fun notify(msg: String) {
        toast = msg
        viewModelScope.launch {
            delay(2200)
            if (toast == msg) toast = null
        }
    }

    fun launch(block: suspend CoroutineScope.() -> Unit): Job = viewModelScope.launch(block = block)
}
