package com.luckyzyx.luckytool.ui.compose.pages

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.FlowRowOverflow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.composables.icons.lucide.R as LucideR
import com.itos.coui.chip.Chip
import com.itos.coui.icon.Icon as CouiIcon
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text as CouiText
import com.itos.coui.theme.CouiTheme
import com.luckyzyx.luckytool.R
import com.luckyzyx.luckytool.ui.compose.components.coui.CouiIconButton
import com.luckyzyx.luckytool.ui.theme.LocalUiMode
import com.luckyzyx.luckytool.ui.theme.UiMode

/** 沿用 Metric 分区搜索的两行折叠布局，按可用宽度决定是否需要展开入口。 */
@OptIn(ExperimentalLayoutApi::class)
@Suppress("DEPRECATION")
@Composable
internal fun SearchHistory(
    keywords: List<String>,
    onSelect: (String) -> Unit,
    onRemove: (String) -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (keywords.isEmpty()) return
    var expanded by remember { mutableStateOf(false) }
    val coui = LocalUiMode.current == UiMode.Coui
    val secondary = if (coui) CouiTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurfaceVariant
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.search_history),
                modifier = Modifier.weight(1f).padding(start = 8.dp),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                lineHeight = 22.sp,
                color = secondary,
            )
            val clear = stringResource(R.string.search_history_clear)
            val trash = painterResource(LucideR.drawable.lucide_ic_trash)
            if (coui) {
                CouiIconButton(onClick = onClear, contentDescription = clear, modifier = Modifier.size(32.dp)) {
                    CouiIcon(painter = trash, contentDescription = null, modifier = Modifier.size(18.dp), tint = secondary)
                }
            } else {
                IconButton(onClick = onClear, modifier = Modifier.size(32.dp)) {
                    Icon(trash, clear, Modifier.size(18.dp), tint = secondary)
                }
            }
        }
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            maxLines = if (expanded) Int.MAX_VALUE else 2,
            overflow = FlowRowOverflow.expandOrCollapseIndicator(
                minRowsToShowCollapse = 3,
                expandIndicator = { HistoryToggle(false) { expanded = true } },
                collapseIndicator = { HistoryToggle(true) { expanded = false } },
            ),
        ) {
            keywords.forEach { term ->
                key(term) {
                    HistoryChip(onClick = { onSelect(term) }) {
                        Row(
                            modifier = Modifier.widthIn(max = 200.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val label = Modifier.weight(1f, fill = false)
                            val remove = stringResource(R.string.search_history_remove, term)
                            val close = painterResource(LucideR.drawable.lucide_ic_x)
                            val target = Modifier.padding(start = 4.dp)
                                .clickable(role = Role.Button) { onRemove(term) }
                                .padding(vertical = 8.dp, horizontal = 2.dp)
                                .size(14.dp)
                            if (coui) {
                                CouiText(modifier = label, text = term, kind = CouiTextKind.Chip)
                                CouiIcon(modifier = target, painter = close, contentDescription = remove, tint = secondary)
                            } else {
                                Text(term, label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Icon(close, remove, target, tint = secondary)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryChip(onClick: () -> Unit, label: @Composable () -> Unit) {
    if (LocalUiMode.current == UiMode.Coui) {
        Chip(onClick = onClick, label = label)
    } else {
        AssistChip(onClick = onClick, label = label)
    }
}

@Composable
private fun HistoryToggle(expanded: Boolean, onClick: () -> Unit) {
    HistoryChip(onClick) {
        val icon = painterResource(
            if (expanded) LucideR.drawable.lucide_ic_chevron_up else LucideR.drawable.lucide_ic_chevron_down,
        )
        val description = stringResource(
            if (expanded) R.string.search_history_collapse else R.string.search_history_expand,
        )
        if (LocalUiMode.current == UiMode.Coui) {
            CouiIcon(painter = icon, contentDescription = description, modifier = Modifier.size(18.dp))
        } else {
            Icon(icon, description, Modifier.size(18.dp))
        }
    }
}
