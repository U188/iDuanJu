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

    /** Cancel in-flight actions and clear transient state so the next open starts clean. */
    fun resetOnClose() {
        viewModelScope.coroutineContext[kotlinx.coroutines.Job]?.children?.forEach { it.cancel() }
        closeRequested = false; busy = false; fields = emptyList(); v2StateJson = "{}"
        message = null; formStarted = false; fieldErrors.clear()
    }

    fun initOnce(isLoggedIn: Boolean) { if (!inited) { inited = true; loggedIn = isLoggedIn } }
}
