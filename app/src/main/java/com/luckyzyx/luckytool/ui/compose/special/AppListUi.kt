package com.luckyzyx.luckytool.ui.compose.special

import androidx.compose.foundation.Image
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.luckyzyx.luckytool.data.AppInfo
import com.luckyzyx.luckytool.ui.compose.components.AppListItem
import com.luckyzyx.luckytool.ui.compose.components.AppSwitch
import com.luckyzyx.luckytool.ui.compose.components.PrefRowSummary
import com.luckyzyx.luckytool.ui.compose.components.PrefRowTitle
import com.luckyzyx.luckytool.ui.compose.components.currentPrefStyle

/**
 * 应用列表页（ZoomWindowPage / MultiAppPage / DarkModePage）共享的组件。
 *
 * 控件外形与配色交给样式位（[currentPrefStyle]），三个页面共用同一份状态与回调，
 * 不必各写一份行 / 搜索框。
 */


/**
 * 整页加载罩：loading 时用居中的圆形进度条顶替页面内容，否则原样显示内容。
 *
 * 页面根容器都在 LazyItemScope 里用 `fillParentMaxHeight()` 取满视口高度，宽度
 * 由罩子自己补满，进度条因此对齐页面中心；loading 期间内容不参与组合，陈旧的
 * 行也不会再响应点击。进度条由样式位按外观线画，这里只负责居中与取满宽度。
 */
@Composable
internal fun AppListLoadingContainer(
    visible: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    if (visible) {
        Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            currentPrefStyle().Progress(Modifier)
        }
    } else {
        content()
    }
}

/**
 * 应用行行首图标的边长，图标与图标槽共用这一个值。
 *
 * COUI 行的图标槽默认 24dp（CouiPageDefaults.iconSize），槽会把槽内图标量成槽宽：
 * 图标自己写着 48dp 却只画 24dp，与 Material 线差一半。行首放应用图标时把它传给
 * [AppListItem] 的 `iconSize`，槽与图标同宽才不会被压小。
 */
internal val AppRowIconSize: Dp = 48.dp

/**
 * 应用行：图标 + 应用名 + 包名 + 只读开关，整行点击切换（VirtualKey 触感 → [onToggle]）。
 *
 * 文字与开关都用行层原语：应用名 / 包名限 2 行省略，开关与整行共用 `interactionSource`，
 * 因此按压时开关的高光与整行同步。
 *
 * 行尾开关在两条线上都只显示状态、不接手势（`onCheckedChange = null`）：点击与触感由整行统一处理，
 * 开关再挂手势会与整行点击重复触发。
 */
@Composable
internal fun AppToggleRow(
    info: AppInfo,
    enabled: Boolean,
    onToggle: (Boolean) -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    AppListItem(
        onClick = {
            haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
            onToggle(!enabled)
        },
        interactionSource = interactionSource,
        iconSize = AppRowIconSize,
        headlineContent = { PrefRowTitle(info.name, maxLines = 2) },
        supportingContent = { PrefRowSummary(info.packageName, maxLines = 2) },
        leadingContent = {
            info.icon?.let { d ->
                Image(
                    remember(info) { d.toBitmap().asImageBitmap() },
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(AppRowIconSize),
                )
            }
        },
        trailingContent = {
            AppSwitch(
                checked = enabled,
                onCheckedChange = null,
                interactionSource = interactionSource,
            )
        },
    )
}

/**
 * 排序方式、方向或筛选条件变化后把列表拉回顶部。
 *
 * 列表项都带 key，Compose 在数据重排后按 key 把「第一个可见项」钉在原处：反转后屏幕上
 * 第一行还是原来那个应用，只有它下面的数据换了顺序，看起来像没生效、也和数据对不上。
 * 先滚回顶部，首行就总是排完序的首条，和 App 选择器展开时看到的观感一致。
 */
@Composable
internal fun ScrollAppListToTopOnChange(state: LazyListState, vararg keys: Any?) {
    LaunchedEffect(*keys) {
        if (state.firstVisibleItemIndex != 0 || state.firstVisibleItemScrollOffset != 0) {
            state.scrollToItem(0)
        }
    }
}

/**
 * 按排序方式与方向重排应用列表：已启用的应用整体在前，两段各自排序。
 *
 * 排序方式与方向只改顺序、不改数据来源，切换时重排内存里的这份列表即可：不重新枚举已装应用，
 * 页面因此不会闪一次加载罩，搜索词与筛选条件也留在原处。
 * 启用状态传包名集合，因为各页持有它的结构不同（字符串集合、包名到配置的映射、Intent 条目列表）。
 */
internal fun sortedAppInfos(
    appInfos: Collection<AppInfo>,
    enabledPackages: Collection<String>,
    sortMode: Int,
    reverse: Boolean,
): ArrayList<AppInfo> {
    val comparator = appInfoComparator(sortMode).let { if (reverse) it.reversed() else it }
    val enabled = ArrayList<AppInfo>()
    val others = ArrayList<AppInfo>()
    appInfos.forEach {
        if (it.packageName in enabledPackages) enabled.add(it) else others.add(it)
    }
    enabled.sortWith(comparator)
    others.sortWith(comparator)
    return ArrayList<AppInfo>(appInfos.size).apply {
        addAll(enabled)
        addAll(others)
    }
}

/**
 * 排序方式下标 → 比较器；下标与 `sort_selector_chips` 的字面顺序一一对应，越界按名称排序。
 *
 * 主键相同的行用包名兜底，得到与输入顺序无关的总序：同一排序方式在四个列表页与
 * App 选择器（[com.luckyzyx.luckytool.ui.compose.components.AppPickerDialog]）里排出来一致，
 * 反复切换方向也不会让等值行漂移。
 */
private fun appInfoComparator(sortMode: Int): Comparator<AppInfo> {
    val primary: Comparator<AppInfo> = when (sortMode) {
        1 -> compareBy { it.packageName }
        2 -> compareBy { it.size }
        3 -> compareBy { it.installTime }
        4 -> compareBy { it.lastInstallTime }
        5 -> compareBy { it.target }
        else -> compareBy { it.name }
    }
    return primary.thenBy { it.packageName }
}
