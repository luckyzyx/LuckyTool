package com.luckyzyx.luckytool.ui.compose.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.luckyzyx.luckytool.R

/**
 * 搜索条下方的内联排序和筛选面板。展开时只改变高度，标题和选项始终在原位。
 *
 * 用内联面板而不是底部弹层：弹层要额外一次开合、盖住列表，改个排序还得先关掉；
 * 面板展开时列表跟着让位，调完直接能看到结果。
 *
 * 选中态都由调用方持有，本函数不缓存任何状态；[filterContent] 为 null 时不出筛选段。
 * 反向是「怎么排」里的一个开/关，跟排序项那些互斥选项不是一类控件，所以不排在排序片的流式行里，
 * 而是做成「排序方式」标题行尾的开关；[sortMode] 越界时不选中任何一项。
 *
 * 面板本身不带外边距，间距一律取自 [AppListHeadSpec]：与搜索框之间由父容器给（见该处 KDoc），
 * 内部各段之间的留白也走同一份标准，页面里不再出现字面量。
 */
@Composable
fun AppSortFilterPanel(
    visible: Boolean,
    reverse: Boolean,
    sortMode: Int,
    sortLabels: List<String>,
    onReverseChange: () -> Unit,
    onSortChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    filterContent: (@Composable () -> Unit)? = null,
) {
    AnimatedVisibility(
        visible = visible,
        modifier = Modifier.fillMaxWidth(),
        enter = expandVertically(expandFrom = Alignment.Top),
        exit = shrinkVertically(shrinkTowards = Alignment.Top),
    ) {
        Column(modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // 标题与标签各占一半、各自单行省略：长语种（有的译文比原文长得多）不会把行尾开关挤出屏幕
                Box(Modifier.weight(1f)) {
                    PrefRowTitle(stringResource(R.string.appinfo_sort_by), maxLines = 1)
                }
                val reverseLabel = stringResource(R.string.appinfo_reverse)
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                    PrefRowSummary(reverseLabel, maxLines = 1)
                }
                Spacer(Modifier.width(AppListHeadSpec.PanelChipGap))
                currentPrefStyle().Switch(
                    checked = reverse,
                    onCheckedChange = { onReverseChange() },
                    modifier = Modifier.semantics { contentDescription = reverseLabel },
                    enabled = enabled,
                )
            }
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = AppListHeadSpec.PanelTitleGap),
                horizontalArrangement = Arrangement.spacedBy(AppListHeadSpec.PanelChipGap),
                verticalArrangement = Arrangement.spacedBy(AppListHeadSpec.PanelChipGap),
            ) {
                sortLabels.forEachIndexed { index, label ->
                    currentPrefStyle().FilterChip(
                        label = label,
                        selected = sortMode == index,
                        onClick = { onSortChange(index) },
                        modifier = Modifier,
                        enabled = enabled,
                    )
                }
            }
            if (filterContent != null) {
                Column(Modifier.padding(top = AppListHeadSpec.PanelSectionGap)) {
                    PrefRowTitle(stringResource(R.string.appinfo_filter), maxLines = 1)
                }
                Column(Modifier.padding(top = AppListHeadSpec.PanelTitleGap)) {
                    filterContent()
                }
            }
        }
    }
}
