package com.iduanju.jiebudiao.novel

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import com.iduanju.jiebudiao.ui.components.*
import com.iduanju.jiebudiao.data.SearchHistoryStore
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iduanju.jiebudiao.core.novel.*
import com.iduanju.jiebudiao.ui.theme.IdjThemeColors
import kotlinx.coroutines.flow.first


/**
 * Keep rendering out of the state/effect setup method. Inlining the whole library into NovelScreen
 * produces a very large DEX method whose register moves fail ART verification on Android 15.
 * These deliberately non-inline composition boundaries also keep the library layout in its own method.
 */
@Composable
internal fun NovelScreenBody(content: @Composable () -> Unit) = content()

@Composable
internal fun NovelLibraryLayout(modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier = modifier, content = content)
}

internal val Blanks=Regex("\\s+")

/** 书源 picker of the rank page: a menu, or a searchable sheet once a collection would make the menu thousands of rows. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SourcePicker(open: Boolean, sources: List<NovelSource>, enabledCount: Int, selected: String, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    if (enabledCount <= 24) {
        GlassMenu(open, onDismiss) { sources.filter { it.enabled }.forEach { sc -> GlassMenuItem(sc.name, selected = sc.id == selected) { onPick(sc.id) } } }
        return
    }
    if (!open) return
    val enabled = remember(enabledCount) { sources.filter { it.enabled } }
    var filter by remember { mutableStateOf("") }
    val shown = remember(enabled, filter) { val f = filter.trim(); if (f.isEmpty()) enabled else enabled.filter { it.name.contains(f, ignoreCase = true) } }
    val state = rememberLazyListState((enabled.indexOfFirst { it.id == selected } - 2).coerceAtLeast(0))
    GlassBottomSheet(onDismiss, title = "选择书源", contentPadding = PaddingValues(horizontal = 16.dp)) {
        GlassSearchField(filter, { filter = it }, Modifier.padding(bottom = 8.dp), placeholder = "搜索书源")
        LazyColumn(Modifier.fillMaxWidth().height(androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.dp * 0.58f), state = state) {
            items(shown, key = { it.id }, contentType = { "source" }) { sc -> SelectRow(sc.name, sc.id == selected) { onPick(sc.id) } }
        }
    }
}

/** Own scope: typing recomposes the search page only, never the whole [NovelScreen]. */
@Composable
internal fun ColumnScope.NovelSearchPage(
    query: () -> String,
    onQuery: (String) -> Unit,
    results: NovelSearchResults,
    history: SearchHistoryStore,
    list: LazyListState,
    pinned: Boolean,
    enabledSources: Int,
    error: String?,
    onSubmit: () -> Unit,
    onBack: () -> Unit,
    onSources: () -> Unit,
    onOpen: (String, NovelHit) -> Unit,
) {
    val c = IdjThemeColors
    val inFlight = results.running && results.finished < results.total
    val showHistory = query().isBlank()
    Box(Modifier.fillMaxWidth().dsPinned(pinned).statusBarsPadding()) {
        NovelSearchTopBar(
            value = query(),
            enabledSources = enabledSources,
            onValue = onQuery,
            onSubmit = onSubmit,
            onBack = onBack,
            onSources = onSources,
        )
    }
    error?.let { Text(it, color = c.danger, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp)) }
    if (results.total > 0 && !showHistory) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(top = 4.dp, bottom = 2.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (inFlight) Box(Modifier.size(6.dp).clip(CircleShape).background(c.accent))
                Text(
                    if (inFlight) "正在搜索 ${results.finished} / ${results.total} 个书源 · ${results.groups.size} 本"
                    else "共 ${results.groups.size} 本 · 已搜索 ${results.finished}/${results.total} 个书源",
                    color = c.secondary,
                    fontSize = 12.sp,
                )
                Spacer(Modifier.weight(1f))
                if (results.failures > 0) Text("${results.failures} 个失败", color = c.accentWarm, fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
                if (inFlight) {
                    Text(
                        "停止",
                        color = c.danger,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clip(CircleShape).clickable { results.stop() }.padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
            }
            if (inFlight) {
                Spacer(Modifier.height(7.dp))
                DSProgressBar(results.finished.toFloat() / results.total)
            }
        }
    }
    LazyColumn(state = list, modifier = Modifier.weight(1f).imePadding(), contentPadding = PaddingValues(top = 4.dp, bottom = 36.dp)) {
        if (showHistory && history.entries.isNotEmpty()) {
            item(key = "search-history") {
                SearchHistorySection(history.entries, "novel", onPick = { term -> onQuery(term); onSubmit() },
                    onRemove = history::remove, onClear = history::clear, modifier = Modifier.padding(horizontal = 18.dp))
            }
        } else if (showHistory || results.groups.isEmpty()) {
            if (inFlight && !showHistory) items(6, key = { "skeleton$it" }, contentType = { "skeleton" }) { RowSkeleton(Modifier.padding(horizontal = 18.dp, vertical = 5.dp)) }
            else item(key = "empty") {
                EmptyNovel(
                    if (results.total > 0 && !showHistory) "没有找到书籍" else "搜索你的下一本书",
                    "输入书名或作者，同时搜索已启用的书源，相同书籍会自动合并。",
                )
            }
        }
        itemsIndexed(if (showHistory) emptyList() else results.groups, key = { _, m -> m.first.source.id + "|" + m.first.book.url }, contentType = { i, _ -> if (i == 0) "lead" else "book" }) { index, match ->
            val edition = match.first
            if (index > 0) Hairline(Modifier.padding(start = if (index == 1) 18.dp else 89.dp, end = 18.dp))
            NovelSearchRow(
                book = edition.book,
                query = query(),
                sourceName = edition.source.name,
                sourceCount = match.editions.size,
                lead = index == 0,
            ) { onOpen(edition.source.id, edition.book) }
        }
    }
}

/** One sheet for every import path; results stay in the sheet as a banner (iOS NovelImportSheet). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NovelImportSheet(
    text: MutableState<String>,
    busy: Boolean,
    result: String?,
    error: String?,
    onFile: () -> Unit,
    onDismiss: () -> Unit,
    onImport: () -> Unit,
) {
    val c = IdjThemeColors
    val context = LocalContext.current
    fun paste() {
        val clip = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        text.value = clip.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
    }
    GlassBottomSheet(onDismiss, Modifier.testTag("novel.import.sheet"), contentPadding = PaddingValues(0.dp)) {
        // Inside the sheet's own window: the keyboard of this field, not of the page behind.
        val keyboard = LocalSoftwareKeyboardController.current
        val focus = LocalFocusManager.current
        Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("导入书籍与书源", color = c.text, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            RoundIconButton(Icons.Rounded.Close, "关闭", onClick = onDismiss)
        }
        Column(Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            ImportLabel("书籍")
            ImportGroup { ImportRow(Icons.Rounded.MenuBook, "导入本地书籍", "TXT · UTF-8 / GB18030 / UTF-16", onFile) }
            ImportLabel("书源")
            GlassTextField(
                text.value, { text.value = it }, placeholder = "粘贴书源网址或 JSON", singleLine = false, maxLines = 3, minHeight = 48.dp,
                trailing = { MiniButton("粘贴", ::paste) },
            )
            GlassButton(
                if (busy) "正在导入…" else "导入书源", Modifier.padding(top = 10.dp).fillMaxWidth(), size = ButtonSize.Large, icon = Icons.Rounded.Add,
                enabled = busy || text.value.isNotBlank(), loading = busy,
            ) {
                focus.clearFocus()
                keyboard?.hide()
                onImport()
            }
            Spacer(Modifier.height(10.dp))
            ImportGroup {
                ImportRow(Icons.Rounded.ContentPaste, "从剪贴板导入", onClick = ::paste)
                Hairline()
                ImportRow(Icons.Rounded.FolderOpen, "从文件导入书源", onClick = onFile)
            }
            result?.let { ImportBanner(it, ok = true) }
            error?.let { ImportBanner(it, ok = false) }
            Text(
                "支持 Legado 文本、有声、漫画/图文、下载、视频书源、单文件 .js 书源与 RSS 订阅。书源与阅读记录仅保存在当前设备。",
                color = c.tertiary, fontSize = 12.sp, lineHeight = 19.sp, modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 12.dp, bottom = 12.dp),
            )
        }
    }
}

@Composable
internal fun ImportLabel(text: String) =
    Text(text, color = IdjThemeColors.secondary, fontSize = 13.sp, modifier = Modifier.padding(start = 4.dp, top = 16.dp, bottom = 8.dp))

@Composable
internal fun ImportGroup(content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(IdjThemeColors.glass).padding(horizontal = 14.dp), content = content)

@Composable
internal fun ImportRow(icon: ImageVector, title: String, note: String? = null, onClick: () -> Unit) {
    val c = IdjThemeColors
    Row(
        Modifier.fillMaxWidth().pressClick(0.98f, onClick = onClick).heightIn(min = 62.dp).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        IconWell(icon, 40.dp, 12.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, color = c.text, fontSize = 16.sp, fontWeight = FontWeight.Medium)
            if (note != null) Text(note, color = c.secondary, fontSize = 12.sp)
        }
        Icon(Icons.Rounded.ChevronRight, null, Modifier.size(18.dp), tint = c.tertiary)
    }
}

@Composable
internal fun ImportBanner(text: String, ok: Boolean) {
    val c = IdjThemeColors
    val ink = if (ok) c.ok else c.accentWarm
    Row(
        Modifier.padding(top = 12.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(if (ok) c.okSoft else c.warmSoft).padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(if (ok) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline, null, Modifier.size(18.dp), tint = ink)
        Text(text, color = ink, fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
    }
}

