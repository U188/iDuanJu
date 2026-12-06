package com.iduanju.jiebudiao.debug

import com.iduanju.jiebudiao.core.cms.CMSCategory
import com.iduanju.jiebudiao.core.hongguo.HGEpisode
import com.iduanju.jiebudiao.core.hongguo.HGFilterOption
import com.iduanju.jiebudiao.core.hongguo.HGFilterRow
import com.iduanju.jiebudiao.core.hongguo.HGPage
import com.iduanju.jiebudiao.core.hongguo.HGPanel
import com.iduanju.jiebudiao.core.hongguo.HGSeries
import com.iduanju.jiebudiao.core.hongguo.HGSeriesDetail
import com.iduanju.jiebudiao.ui.player.PlayerFixture
import com.iduanju.jiebudiao.ui.tv.source.TvBoard
import com.iduanju.jiebudiao.ui.tv.source.TvSource
import com.iduanju.jiebudiao.ui.tv.source.TvSourceRepo

/**
 * Debug-only 电视端夹具片源「本地样例」：没有任何已安装插件时出现在首页、搜索与找剧，
 * 榜单、筛选、搜索全部固定；详情 48 集，播放走 PlayerSession 已有的本地彩条分支。不依赖线上片源。
 */
object TvFixture {
    const val SOURCE_ID = "ui-tv"
    const val SOURCE_NAME = "本地样例"
    const val EPISODE_COUNT = 48
    private const val ALL_OPTION = "all"
    private const val BASELINE_VIDEO_ASSET = "player_landscape_baseline.mp4"

    private val titles = listOf("样例短剧·壹", "样例短剧·贰", "样例短剧·叁", "样例短剧·肆", "样例短剧·伍", "样例短剧·陆", "样例短剧·柒", "样例短剧·捌")
    private val genres = listOf("都市", "悬疑", "古装", "都市", "悬疑", "都市", "古装", "悬疑")
    private val years = listOf("2025", "2024", "2025", "2024", "2025", "2025", "2024", "2025")

    fun seriesId(index: Int): String = PlayerFixture.TV_PREFIX + (index + 1)

    fun shows(): List<HGSeries> = titles.indices.map { i ->
        HGSeries(
            seriesId = seriesId(i), title = titles[i], subtitle = "全${EPISODE_COUNT}集",
            episodeCount = EPISODE_COUNT, playCount = 9_000_000L - i * 700_000L, tags = listOf(genres[i], years[i]),
        )
    }

    fun detail(sid: String): HGSeriesDetail {
        val index = sid.removePrefix(PlayerFixture.TV_PREFIX).toIntOrNull()?.minus(1)?.coerceIn(0, titles.lastIndex) ?: 0
        return HGSeriesDetail(
            seriesId = sid, title = titles[index], desc = "本地样例简介：用于检查电视端详情、选集与续播的固定数据，不代表真实片源。",
            author = SOURCE_NAME, totalEps = EPISODE_COUNT, tags = listOf(genres[index], "本地样例"), source = SOURCE_NAME,
            episodes = (1..EPISODE_COUNT).map { HGEpisode(it, "fixture-$it", 60, "第 $it 集") },
        )
    }

    fun search(keyword: String): List<HGSeries> = shows().filter { keyword.isBlank() || it.title.contains(keyword) || it.tags.any { g -> g.contains(keyword) } }

    private fun filterRows(): List<HGFilterRow> = listOf(
        HGFilterRow("genre", "类型", 0, options(listOf("全部") + genres.distinct())),
        HGFilterRow("year", "年份", 0, options(listOf("全部") + years.distinct())),
    )

    private fun options(labels: List<String>): List<HGFilterOption> = labels.map { HGFilterOption(if (it == "全部") ALL_OPTION else it, it) }

    private fun filtered(filterIds: List<String>): List<HGSeries> {
        val picks = filterIds.filter { it.isNotEmpty() && it != ALL_OPTION }.toSet()
        return shows().filter { s -> picks.isEmpty() || s.tags.any { it in picks } }
    }

    fun install() {
        TvSourceRepo.installFixtureLoader { listOf(FixtureSource()) }
        PlayerFixture.detailProvider = ::detail
        // 电视端夹具用 Baseline Profile 的视频：Android 5/6 模拟器的软解（OMX.google.h264.decoder）不支持原片的 High Profile
        PlayerFixture.videoAsset = BASELINE_VIDEO_ASSET
    }

    private class FixtureSource : TvSource(SOURCE_ID, SOURCE_NAME) {
        override val categories = listOf(CMSCategory("hot", "热播榜", isRank = true), CMSCategory("new", "新剧榜", isRank = true))
        override val boards = listOf(TvBoard("hot", "热播榜"), TvBoard("new", "新剧榜"))

        override suspend fun rank(boardId: String, page: Int, offset: Int?, sessionId: String?, seenIds: List<String>): HGPage {
            val all = shows().sortedByDescending { it.playCount }
            val list = if (boardId == "new") all.filter { years[titles.indexOf(it.title)] == "2025" } else all
            return page(list, offset ?: 0)
        }

        override suspend fun filterPanel(genre: String): HGPanel = HGPanel(filterRows())

        override suspend fun filteredList(filterIds: List<String>, offset: Int, sessionId: String?, seenIds: List<String>): HGPage =
            page(filtered(filterIds), offset)

        override suspend fun search(keyword: String, page: Int): HGPage = HGPage(this@TvFixture.search(keyword), hasMore = false)

        override suspend fun suggestions(keyword: String): List<HGSeries> = this@TvFixture.search(keyword).take(8)

        private fun page(list: List<HGSeries>, offset: Int): HGPage {
            val end = (offset + PAGE_SIZE).coerceAtMost(list.size)
            return HGPage(list.subList(offset.coerceIn(0, list.size), end), hasMore = end < list.size, nextOffset = if (end < list.size) end else null)
        }
    }

    private const val PAGE_SIZE = 12
}
