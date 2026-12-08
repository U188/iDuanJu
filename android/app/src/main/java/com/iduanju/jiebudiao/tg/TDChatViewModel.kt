package com.iduanju.jiebudiao.tg

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.iduanju.jiebudiao.IdjApp
import com.iduanju.jiebudiao.core.tg.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * Paged history/search state for [TDChatScreen]. Lives per chat so rotation keeps the loaded
 * pages and in-flight requests instead of restarting from page one.
 */
class TDChatViewModel : ViewModel() {
    val posts = mutableStateListOf<TGPost>()
    var activeQuery by mutableStateOf("")
    var loading by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    var hasMore by mutableStateOf(true)
    private var loaded = false

    fun ensureLoaded(chatId: Long) {
        if (loaded) return
        loaded = true
        loadPage(chatId, reset = true)
    }

    fun loadPage(chatId: Long, reset: Boolean) {
        if (loading) return
        loading = true
        error = null
        val query = activeQuery
        viewModelScope.launch {
            try {
                val td = IdjApp.instance.tdlib
                val cursor = if (reset) 0 else (posts.minOfOrNull { it.msgId } ?: 0)
                val batch = if (query.isBlank()) {
                    td.history(chatId, "td$chatId", before = cursor)
                } else {
                    td.search(chatId, "td$chatId", query, before = cursor)
                }
                if (reset) posts.clear()
                val seen = posts.mapTo(HashSet()) { it.id }
                val fresh = batch.filter { seen.add(it.id) }
                posts.addAll(fresh)
                hasMore = fresh.isNotEmpty()
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                error = t.message ?: "加载失败"
            } finally {
                loading = false
            }
        }
    }
}
