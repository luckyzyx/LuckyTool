package com.luckyzyx.luckytool.ui.compose.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import com.luckyzyx.luckytool.R

/**
 * 搜索条下方的内联排序和筛选面板。展开时只改变高度，标题和选项始终在原位。
 *
 * 用内联面板而不是底部弹层：弹层要额外一次开合、盖住列表，改个排序还得先关掉；
 * 面板展开时列表跟着让位，调完直接能看到结果。
 *
 * 选中态都由调用方持有，本函数不缓存任何状态；[filterContent] 为 null 时不出筛选段。
 * 排序方向合并在排序片上：选中的片在标签右侧带升降序箭头，[reverse] 为 true 时显示向下箭头、否则显示向上箭头；
 * 一片同时表示排序方式与方向：第一次点某片是升序，再点同一片在升序与降序之间切换；
 * 点其他片切换排序方式并回到升序。未选中的片不带箭头，方向同时写进选中片的无障碍状态描述；
 * [sortMode] 越界时不选中任何一项。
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
            PrefRowTitle(stringResource(R.string.appinfo_sort_by), maxLines = 1)
            val ascendingLabel = stringResource(R.string.appinfo_sort_ascending)
            val descendingLabel = stringResource(R.string.appinfo_sort_descending)
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = AppListHeadSpec.PanelTitleGap),
                horizontalArrangement = Arrangement.spacedBy(AppListHeadSpec.PanelChipGap),
                verticalArrangement = Arrangement.spacedBy(AppListHeadSpec.PanelChipGap),
            ) {
                sortLabels.forEachIndexed { index, label ->
                    val selected = sortMode == index
                    currentPrefStyle().FilterChip(
                        label = label,
                        selected = selected,
                        onClick = {
                            // 选中片在升序与降序间切换；点其他片换排序方式并回到升序
                            if (selected) {
                                onReverseChange()
                            } else {
                                onSortChange(index)
                                if (reverse) onReverseChange()
                            }
                        },
                        modifier = if (selected) {
                            Modifier.semantics {
                                stateDescription = if (reverse) descendingLabel else ascendingLabel
                            }
                        } else {
                            Modifier
                        },
                        enabled = enabled,
                        trailingIcon = if (selected) {
                            if (reverse) Icons.Rounded.ArrowDownward else Icons.Rounded.ArrowUpward
                        } else {
                            null
                        },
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