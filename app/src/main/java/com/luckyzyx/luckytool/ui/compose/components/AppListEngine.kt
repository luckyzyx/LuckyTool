package com.luckyzyx.luckytool.ui.compose.components

import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.luckyzyx.luckytool.R
import com.luckyzyx.luckytool.data.AppInfo
import com.luckyzyx.luckytool.ui.theme.LocalUiMode
import com.luckyzyx.luckytool.ui.theme.UiMode

/**
 * 应用列表引擎：排序维度、头部状态、头部与列表的排版、排序 / 搜索 / 加载罩 / 行原语。
 *
 * 四个列表页（缩放窗口 / 多应用 / 深色模式 / 隐藏应用 Intent）与 App 选择器共用这一份：
 * 同一套排序语义、同一套搜索匹配（名称与包名、忽略大小写）、同一个头部（搜索条 + 可开合的排序筛选面板）、
 * 同一种行容器与列表内缩。页面只需要持有自己的数据来源与启用集合，渲染差异通过行内容与筛选片给出。
 */

/**
 * 排序维度：比较依据与排序片标签的唯一来源。
 *
 * 枚举顺序就是排序片的展示顺序，[labelRes] 就是片上的文字；页面不再各自持有一份标签数组，
 * 也就不会出现「加了排序方式但某页标签没跟上」的情况。
 */
enum class AppSortMode(
    /** 排序片标签字符串资源 */
    @StringRes val labelRes: Int,
) {
    /** 按应用名称排序 */
    Name(R.string.appinfo_app_name),
    /** 按包名排序 */
    Package(R.string.appinfo_package_name),
    /** 按应用大小排序 */
    Size(R.string.appinfo_app_size),
    /** 按安装时间排序 */
    InstallTime(R.string.appinfo_install_time),
    /** 按最后更新时间排序 */
    LastInstallTime(R.string.appinfo_last_updated_time),
    /** 按 targetSdk 版本排序 */
    Target(R.string.appinfo_target_sdk),
}

/**
 * 应用列表的头部状态：搜索词、排序方式、方向、排序筛选面板开合。
 *
 * 这四项是每个应用列表都要有的交互维度，收进一个状态对象后页面只持有它一份，
 * 派生可见列表时直接读这里的值（都是可观察状态，变了会重组），不必再各写四个变量与重排函数。
 */
@Stable
internal class AppListState {

    /** 搜索框原文，逐行匹配前经 normalizeSearchQuery 归一 */
    var query by mutableStateOf("")

    /** 当前排序维度 */
    var sortMode by mutableStateOf(AppSortMode.Name)

    /** 是否反向排序（降序）：首次点某排序片为升序，再点当前片切换；切换排序方式会回到升序 */
    var reverse by mutableStateOf(false)

    /** 排序筛选面板是否展开：入口是搜索条行尾的漏斗按钮 */
    var panelOpen by mutableStateOf(false)
}

@Composable
internal fun rememberAppListState(): AppListState = remember { AppListState() }

/**
 * 列表头：搜索条 + 由漏斗按钮开合的排序筛选面板，状态与排序片都由调用方显式给出。
 *
 * 版式由 [AppListHeadSpec] 定死（搜索框与面板之间的间距、面板内各段的间距），调用方只给横向内缩与
 * 可选的筛选段。排序维度不一定是枚举的：页面把「第几片」和片上的文字传进来即可，
 * 枚举到片的映射留在各自的包装层（应用列表见 [AppListHead]）。
 *
 * - [enabled] 为 false 时输入与按钮都不响应（加载中）。
 * - [filterContent] 为 null 时面板只有排序段。
 */
@Composable
internal fun SortFilterHead(
    query: String,
    onQueryChange: (String) -> Unit,
    sortLabels: List<String>,
    sortIndex: Int,
    onSortIndexChange: (Int) -> Unit,
    reverse: Boolean,
    onReverseChange: () -> Unit,
    panelOpen: Boolean,
    onPanelToggle: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    placeholder: String? = null,
    filterContent: (@Composable () -> Unit)? = null,
) {
    Column(modifier.fillMaxWidth()) {
        AppSearchBar(
            query = query,
            onQueryChange = onQueryChange,
            placeholder = placeholder,
            enabled = enabled,
            filterActive = panelOpen,
            onFilterClick = onPanelToggle,
        )
        AppSortFilterPanel(
            visible = panelOpen,
            modifier = Modifier.padding(top = AppListHeadSpec.FieldToPanelGap),
            reverse = reverse,
            sortMode = sortIndex,
            sortLabels = sortLabels,
            onReverseChange = onReverseChange,
            onSortChange = onSortIndexChange,
            enabled = enabled,
            filterContent = filterContent,
        )
    }
}

/**
 * 应用列表的列表头：[SortFilterHead] 绑到 [AppListState] 上，排序片由 [AppSortMode] 的枚举顺序与标签生成。
 *
 * 页面不接任何排序 / 开关回调，改写 [state] 里的字段就是全部交互。
 *
 * @param atPageTop 搜索头是否作为整页正文的第一项：为 true 且处于 COUI 线时，
 *   在搜索头上方预留 [AppListHeadSpec.PageTopGap]，让搜索条避开固定顶栏向正文延伸的模糊带；
 *   排在开关卡片等已自带顶部留白的内容之后时保持 false，避免重复留白。
 */
@Composable
internal fun AppListHead(
    state: AppListState,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    placeholder: String? = null,
    filterContent: (@Composable () -> Unit)? = null,
    atPageTop: Boolean = false,
) {
    // 页面正文从顶栏布局底边开始排，COUI 固定顶栏的背景还会向下延伸一段；
    // 首项是分组卡片时那段留白由卡片自己给，搜索头没有，这里补上，Material 线不补。
    val headModifier = if (atPageTop && LocalUiMode.current == UiMode.Coui) {
        modifier.padding(top = AppListHeadSpec.PageTopGap)
    } else {
        modifier
    }
    SortFilterHead(
        query = state.query,
        onQueryChange = { state.query = it },
        sortLabels = AppSortMode.entries.map { stringResource(it.labelRes) },
        sortIndex = state.sortMode.ordinal,
        onSortIndexChange = { index -> state.sortMode = AppSortMode.entries[index] },
        reverse = state.reverse,
        onReverseChange = { state.reverse = !state.reverse },
        panelOpen = state.panelOpen,
        onPanelToggle = { state.panelOpen = !state.panelOpen },
        modifier = headModifier,
        enabled = enabled,
        placeholder = placeholder,
        filterContent = filterContent,
    )
}

/**
 * 筛选片组：面板筛选段的唯一排版，[chips] 由页面按自己的筛选维度给出。
 *
 * 片之间的行列间距与其他面板段同源（[AppListHeadSpec]），页面里不再出现字面量。
 */
@Composable
internal fun AppFilterChips(
    chips: List<AppFilterChip>,
    modifier: Modifier = Modifier,
) {
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(AppListHeadSpec.PanelChipGap),
        verticalArrangement = Arrangement.spacedBy(AppListHeadSpec.PanelChipGap),
    ) {
        chips.forEach { chip ->
            currentPrefStyle().FilterChip(
                label = chip.label,
                selected = chip.selected,
                onClick = chip.onClick,
                modifier = Modifier,
                enabled = chip.enabled,
            )
        }
    }
}

/** 一片筛选片：标签 + 选中态 + 是否可点 + 点击回调 */
internal class AppFilterChip(
    /** 片上文字 */
    val label: String,
    /** 是否处于选中态 */
    val selected: Boolean,
    /** 点击回调 */
    val onClick: () -> Unit,
    /** 是否可点击 */
    val enabled: Boolean = true,
)

/**
 * 应用列表：分段卡片行 + 列表内容内缩 + 行间距 + 包名 key。
 *
 * 列表与行的固定部分都在这里，[row] 只写这一页行里独有的内容（开关、滑条、类型计数…），
 * 因此四个列表页的列表在观感与滚动行为上不会漂移。
 */
@Composable
internal fun AppListRows(
    infos: List<AppInfo>,
    listState: LazyListState,
    modifier: Modifier = Modifier,
    row: @Composable (index: Int, info: AppInfo) -> Unit,
) {
    LazyColumn(
        state = listState,
        modifier = modifier,
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(currentUiStyle().listRowSpacing),
    ) {
        itemsIndexed(infos, key = { _, info -> info.packageName }) { index, info ->
            AppItem(index, infos.size, leadingIconSize = AppRowIconSize) { row(index, info) }
        }
    }
}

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
 * 排序方式、方向、筛选条件或数据刷新变化后把列表拉回顶部。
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
 * 应用列表的排序快照：决定「已启用应用整体在前」分段使用哪一份启用集合。
 *
 * 页面在数据加载 / 下拉刷新（刷新版本递增）或用户切换排序方式、方向时，才把实时启用集合
 * 采纳为新的排序快照；切换单个应用的启用状态只改实时集合，不改变快照，
 * 列表顺序因此保持不变，行不会因为开关状态变化跳到顶部。
 *
 * 纯 Kotlin 状态，由 [rememberVisibleAppInfos] 放在 remember 里持有一份。
 */
internal class AppListOrderSnapshot {

    /** 当前排序分段使用的已启用包名集合；只在 [snapshot] 判定需要重建时改写 */
    var enabledPackages: Set<String> = emptySet()
        private set

    /** 上一次建立快照时的数据刷新版本；null 表示尚未建立 */
    private var refreshVersion: Int? = null

    /** 上一次建立快照时的排序方式 */
    private var sortMode: AppSortMode? = null

    /** 上一次建立快照时的排序方向 */
    private var reverse: Boolean = false

    /**
     * 取当前排序快照。
     *
     * @param refreshVersion 数据刷新版本：加载 / 下拉刷新完成后递增
     * @param sortMode 当前排序方式，变化时按实时启用集合重建快照
     * @param reverse 当前排序方向，变化时按实时启用集合重建快照
     * @param liveEnabledPackages 页面实时持有的已启用包名集合，只在这里被采纳进快照
     * @return 本次排序应使用的已启用包名集合
     */
    fun snapshot(
        refreshVersion: Int,
        sortMode: AppSortMode,
        reverse: Boolean,
        liveEnabledPackages: Collection<String>,
    ): Set<String> {
        if (this.refreshVersion != refreshVersion ||
            this.sortMode != sortMode ||
            this.reverse != reverse
        ) {
            this.refreshVersion = refreshVersion
            this.sortMode = sortMode
            this.reverse = reverse
            enabledPackages = liveEnabledPackages.toSet()
        }
        return enabledPackages
    }
}

/**
 * 派生应用列表当前可见内容：搜索词与排序方式即时生效，「已启用应用在前」按排序快照分段。
 *
 * 调用方只在加载 / 下拉刷新完成后递增 [refreshVersion]；切换单个应用的启用态时保持它不变，
 * 快照沿用旧值，列表不会重排。用户切换排序方式或方向时，快照按当时的实时启用集合重建。
 *
 * @param appInfos 页面筛选后的应用基线
 * @param liveEnabledPackages 页面实时持有的已启用包名集合
 * @param listState 列表头状态（搜索词 / 排序方式 / 方向）
 * @param refreshVersion 数据刷新版本：加载 / 下拉刷新完成后递增
 */
@Composable
internal fun rememberVisibleAppInfos(
    appInfos: Collection<AppInfo>,
    liveEnabledPackages: Collection<String>,
    listState: AppListState,
    refreshVersion: Int,
): ArrayList<AppInfo> {
    val orderSnapshot = remember { AppListOrderSnapshot() }
    val orderEnabled = orderSnapshot.snapshot(
        refreshVersion,
        listState.sortMode,
        listState.reverse,
        liveEnabledPackages,
    )
    return remember(appInfos, orderEnabled, listState.query, listState.sortMode, listState.reverse) {
        searchAppInfos(
            sortedAppInfos(appInfos, orderEnabled, listState.sortMode, listState.reverse),
            listState.query,
        )
    }
}

/**
 * 按排序方式与方向重排应用列表：已启用的应用整体在前，两段各自排序。
 *
 * 排序方式与方向只改顺序、不改数据来源，切换时重排内存里的这份列表即可：不重新枚举已装应用，
 * 页面因此不会闪一次加载罩，搜索词与筛选条件也留在原处。
 * 启用状态传包名集合，因为各页持有它的结构不同（字符串集合、包名到配置的映射、Intent 条目列表）；
 * 页面应传刷新时的排序快照（[AppListOrderSnapshot] / [rememberVisibleAppInfos]），不要直接传
 * 实时启用集合，否则开关状态一变列表就会重排、行跳到顶部。
 */
internal fun sortedAppInfos(
    appInfos: Collection<AppInfo>,
    enabledPackages: Collection<String>,
    sortMode: AppSortMode,
    reverse: Boolean,
): ArrayList<AppInfo> {
    val comparator = appInfoComparator(sortMode, reverse)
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
 * 排序维度 → 比较器；主键相同的行用包名兜底，得到与输入顺序无关的总序。
 *
 * 总序是四个列表页与 App 选择器排出同一份顺序的前提：同一排序方式在哪个页面都一致，
 * 反复切换方向也不会让等值行漂移。
 */
internal fun appInfoComparator(sortMode: AppSortMode, reverse: Boolean): Comparator<AppInfo> {
    val primary: Comparator<AppInfo> = when (sortMode) {
        AppSortMode.Name -> compareBy { it.name }
        AppSortMode.Package -> compareBy { it.packageName }
        AppSortMode.Size -> compareBy { it.size }
        AppSortMode.InstallTime -> compareBy { it.installTime }
        AppSortMode.LastInstallTime -> compareBy { it.lastInstallTime }
        AppSortMode.Target -> compareBy { it.target }
    }
    val total = primary.thenBy { it.packageName }
    return if (reverse) total.reversed() else total
}

/**
 * 搜索词归一：去掉首尾空白并转小写，空串表示不过滤。
 *
 * 归一后只算一次，逐行匹配时用 [matchesSearch]，避免每行都重复 trim / lowercase 查询词。
 */
internal fun normalizeSearchQuery(raw: String): String = raw.trim().lowercase()

/**
 * 该字段是否命中归一后的搜索词：不区分大小写，空词恒命中。
 *
 * 名称、包名、捐赠昵称这类文本列都走同一套匹配，页与页之间不会出现「这页能搜到大写、那页搜不到」。
 */
internal fun String.matchesSearch(normalizedQuery: String): Boolean =
    normalizedQuery.isEmpty() || lowercase().contains(normalizedQuery)

/**
 * 按搜索词过滤应用列表：名称与包名都参与匹配，两边一起转小写，输入大小写不影响结果。
 *
 * 空白词返回全量副本，调用方不必再判空；返回新列表，页面可以直接把它交给列表而不与源数据共享结构。
 */
internal fun searchAppInfos(appInfos: Collection<AppInfo>, query: String): ArrayList<AppInfo> {
    val q = normalizeSearchQuery(query)
    if (q.isEmpty()) return ArrayList(appInfos)
    return ArrayList(appInfos.filter { it.name.matchesSearch(q) || it.packageName.matchesSearch(q) })
}