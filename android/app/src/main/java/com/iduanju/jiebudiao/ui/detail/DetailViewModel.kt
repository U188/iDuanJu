package com.iduanju.jiebudiao.ui.detail

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.iduanju.jiebudiao.core.hongguo.HGCelebrity
import com.iduanju.jiebudiao.core.hongguo.HGEpisode
import com.iduanju.jiebudiao.core.hongguo.HGSeries
import com.iduanju.jiebudiao.core.hongguo.HGSeriesDetail
import com.iduanju.jiebudiao.data.Catalog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Detail loading state; survives configuration changes so rotation does not refetch. */
class DetailViewModel(initialSid: String) : ViewModel() {
    var activeSid by mutableStateOf(initialSid)
        private set
    var detail by mutableStateOf<HGSeriesDetail?>(null)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    private var job: Job? = null

    init { load() }

    fun retry() = load()

    fun switchSource(sid: String) {
        detail = null
        error = null
        activeSid = sid
        load()
    }

    private fun load() {
        job?.cancel()
        val sid = activeSid
        job = viewModelScope.launch {
            error = null
            try {
                if (com.iduanju.jiebudiao.BuildConfig.DEBUG && sid in listOf("ui-color-bars", "ui-detail-sparse", "ui-detail-full")) {
                    detail = fixture(sid)
                } else {
                    val base = Catalog.load(sid)
                    detail = base
                    if (Catalog.isHongguo(sid) && base.cast.isEmpty() && base.tags.isEmpty()) {
                        val enriched = withContext(Dispatchers.IO) { Catalog.enrich(sid, base) }
                        if (enriched != null && detail?.seriesId == enriched.seriesId) detail = enriched
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                error = e.message ?: "加载失败"
            }
        }
    }

    private fun fixture(sid: String) = HGSeriesDetail(
        seriesId = sid, title = "本地界面测试 · 非真实片源",
        desc = "此页面使用明确标注的本地样例数据，用于检查详情页的排版、折叠、选集和滚动吸顶，不代表真实片源服务。".repeat(4),
        author = "界面验证", totalEps = 48,
        episodes = (1..48).map { HGEpisode(it, "fixture-$it", 60, "测试第 $it 集") },
        tags = listOf("本地样例", "排版验证"), favoriteCount = 403000,
        rating = if (sid == "ui-detail-sparse") 0.0 else 8.6,
        ratingCount = if (sid == "ui-detail-sparse") "" else "1.2万",
        hotText = if (sid == "ui-detail-sparse") "" else "512万",
        source = "本地样例",
        relatedSeries = (1..3).map { HGSeries(seriesId = if (it == 1) sid else "sample-$it", title = "本地系列样例 $it", episodeCount = 48) },
        cast = (1..5).map { HGCelebrity(id = "sample-$it", name = "样例演员 $it", role = "饰 样例") },
    )
}
