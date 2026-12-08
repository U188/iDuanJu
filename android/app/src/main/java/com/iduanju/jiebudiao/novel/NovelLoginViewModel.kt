package com.iduanju.jiebudiao.novel

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.iduanju.jiebudiao.core.novel.*
import kotlinx.coroutines.CoroutineScope

/**
 * Login form state for [NovelSourceLoginSheet]; login actions run in [viewModelScope] so rotation never
 * cancels them. Closing is signalled via [closeRequested] so no UI callback is captured here.
 */
internal class NovelLoginViewModel : ViewModel() {
    var loggedIn by mutableStateOf(false)
    var v2StateJson by mutableStateOf("{}")
    var fields by mutableStateOf<List<LegadoLogin.Field>>(emptyList())
    val values = mutableStateMapOf<String, String>()
    val fieldErrors = mutableStateMapOf<String, String>()
    var busy by mutableStateOf(false)
    var message by mutableStateOf<String?>(null)
    var closeRequested by mutableStateOf(false)
    var formStarted = false
    private var inited = false
    val scope: CoroutineScope get() = viewModelScope

    fun initOnce(isLoggedIn: Boolean) { if (!inited) { inited = true; loggedIn = isLoggedIn } }
}
