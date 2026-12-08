package com.iduanju.jiebudiao.ui.home

import com.iduanju.jiebudiao.plugin.PluginStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Built-in type big-categories: one top-bar entry per collapsible type, plugins as subcategories. */
class HomeTypeGroupTest {
    private fun pluginPage(id: String, type: String) = HomePageRef(
        key = "plugin:$id",
        rawLabel = id,
        target = PluginStore.Installed(
            id = id, name = id, type = type, adult = false, version = "1.0.0", enabled = true, origin = "manual",
        ),
        kind = HomePageKind.PLUGIN,
    )

    private fun pages() = listOf(
        pluginPage("s1", "shortdrama"),
        pluginPage("l1", "live"),
        pluginPage("v1", "video"),
        pluginPage("s2", "shortdrama"),
        pluginPage("l2", "live"),
        pluginPage("c1", "comic"),
        pluginPage("v2", "video"),
        pluginPage("s3", "shortdrama"),
    )

    @Test
    fun collapsibleTypesGroupTogetherAndOthersStayFlat() {
        val groups = buildTypeGroups(pages(), excludedKeys = emptySet())
        assertEquals(listOf("s1", "s2", "s3"), groups[HomeTypeGroup.SHORTDRAMA]?.map { it.key.removePrefix("plugin:") })
        assertEquals(listOf("l1", "l2"), groups[HomeTypeGroup.LIVE]?.map { it.key.removePrefix("plugin:") })
        // Below the 2-plugin threshold a type stays a flat source; video is never grouped.
        assertTrue("comic" !in groups.keys.map { it.type })
        assertTrue("video" !in groups.keys.map { it.type })
    }

    @Test
    fun excludedPagesDoNotCountTowardGrouping() {
        // s3 claimed by a user folder: shortdrama still groups s1+s2. Excluding s2 too leaves a single flat page.
        val oneLeft = buildTypeGroups(pages(), excludedKeys = setOf("plugin:s2", "plugin:s3"))
        assertTrue("shortdrama" !in oneLeft.keys.map { it.type })
        val stillGrouped = buildTypeGroups(pages(), excludedKeys = setOf("plugin:s3"))
        assertEquals(2, stillGrouped[HomeTypeGroup.SHORTDRAMA]?.size)
    }

    @Test
    fun groupTokenRanksByEarliestMemberUnlessPinned() {
        val members = mapOf("type:live" to listOf("plugin:l1", "plugin:l2"))
        // No persisted order: raw order preserved.
        assertEquals(
            listOf("type:live", "cms:x"),
            orderTopTokens(listOf("type:live", "cms:x"), emptyList(), members),
        )
        // Group inherits its earliest member's persisted position (l1 is 2nd).
        assertEquals(
            listOf("cms:x", "type:live", "plugin:v1"),
            orderTopTokens(
                listOf("type:live", "cms:x", "plugin:v1"),
                listOf("cms:x", "plugin:l1", "plugin:l2", "plugin:v1"),
                members,
            ),
        )
        // A pinned group token (written first by pinTopBarToken) keeps the front position.
        assertEquals(
            listOf("type:live", "cms:x"),
            orderTopTokens(
                listOf("cms:x", "type:live"),
                listOf("type:live", "cms:x", "plugin:l1"),
                members,
            ),
        )
    }
}
