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
 * Owns [TDLibSettingsScreen] side effects (login steps, chat refresh, sensitive toggle, logout)
 * and their busy/note state so they survive configuration changes.
 */
class TDLibSettingsViewModel : ViewModel() {
    var busy by mutableStateOf(false)
    var note by mutableStateOf<String?>(null)

    fun launch(block: suspend CoroutineScope.() -> Unit): Job = viewModelScope.launch(block = block)
}
