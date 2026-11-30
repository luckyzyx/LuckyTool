package com.luckyzyx.luckytool.ui.compose.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.luckyzyx.luckytool.R

/**
 * 应用列表头部下方的内联排序/筛选面板，由搜索框漏斗按钮开合（是否显示由调用方套 AnimatedVisibility）。
 *
 * 用内联面板而不是底部弹层：弹层要额外一次开合、盖住列表，改个排序还得先关掉；
 * 面板展开时列表跟着让位，调完直接能看到结果。
 *
 * 选中态都由调用方持有，本函数不缓存任何状态；[filterContent] 为 null 时不出筛选段。
 * 反向与排序项折行排在一起——两者都是「怎么排」；[sortMode] 越界时不选中任何一项。
 *
 * 面板本身不带外边距，间距一律取自 [AppListHeadSpec]：与搜索框之间由父容器给（见该处 KDoc），
 * 内部各段之间的留白也走同一份标准，页面里不再出现字面量。
 */
@Composable
fun AppSortFilterPanel(
    reverse: Boolean,
    sortMode: Int,
    sortLabels: List<String>,
    onReverseChange: () -> Unit,
    onSortChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    filterContent: (@Composable () -> Unit)? = null,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
    ) {
        PrefRowTitle(stringResource(R.string.appinfo_sort_by), maxLines = 1)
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
                    enabled = true,
                )
            }
            currentPrefStyle().FilterChip(
                label = stringResource(R.string.appinfo_reverse),
                selected = reverse,
                onClick = onReverseChange,
                modifier = Modifier,
                enabled = true,
            )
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