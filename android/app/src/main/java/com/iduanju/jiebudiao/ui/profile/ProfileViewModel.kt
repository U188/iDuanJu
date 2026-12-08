package com.iduanju.jiebudiao.ui.profile

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CoroutineScope

/**
 * Runs [ProfileScreen] actions (backup/restore, update check, account sync/logout, maintenance rows) in
 * [viewModelScope] so a rotation never cancels a half-written backup. Work must only capture the
 * application context, never the Activity.
 */
class ProfileViewModel : ViewModel() {
    var message by mutableStateOf<String?>(null)
    var backupBusy by mutableStateOf(false)
    val scope: CoroutineScope get() = viewModelScope
}
