package com.iduanju.jiebudiao.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iduanju.jiebudiao.ui.theme.IdjThemeColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SearchHistorySection(
    entries: List<String>,
    tag: String,
    onPick: (String) -> Unit,
    onRemove: (String) -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
    textColor: Color = IdjThemeColors.text,
    secondaryColor: Color = IdjThemeColors.secondary,
    chipColor: Color = IdjThemeColors.glass,
) {
    if (entries.isEmpty()) return
    var editing by rememberSaveable(tag) { mutableStateOf(false) }
    Column(modifier.fillMaxWidth().testTag("${tag}History")) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("搜索历史", color = textColor, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            if (editing) TextButton(onClick = { onClear(); editing = false }, modifier = Modifier.testTag("${tag}HistoryClear")) {
                Text("清空", color = secondaryColor)
            }
            TextButton(onClick = { editing = !editing }, modifier = Modifier.testTag("${tag}HistoryEdit")) {
                Text(if (editing) "完成" else "编辑", color = secondaryColor)
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            entries.forEach { term ->
                key(term) {
                    Row(
                        Modifier.widthIn(max = 260.dp).clip(CircleShape).background(chipColor)
                            .clickable(role = Role.Button, onClickLabel = if (editing) "删除 $term" else "搜索 $term") {
                                if (editing) onRemove(term) else onPick(term)
                            }
                            .heightIn(min = 40.dp).testTag("${tag}History:$term").padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(term, color = textColor, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false))
                        if (editing) {
                            Spacer(Modifier.width(6.dp))
                            Icon(Icons.Default.Cancel, null, tint = secondaryColor, modifier = Modifier.size(14.dp))
                        }
                    }
                }
            }
        }
    }
}
