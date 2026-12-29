package com.luckyzyx.luckytool.ui.compose.pages

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberOverscrollEffect
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.CardGiftcard
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.DeveloperBoard
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SystemUpdateAlt
import androidx.compose.material.icons.rounded.Update
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.scroll.rememberCouiOverscrollEffect
import com.itos.coui.shape.CouiCapsuleShape
import com.itos.coui.text.CouiTextKind
import com.itos.coui.theme.CouiTheme
import com.luckyzyx.luckytool.R
import com.luckyzyx.luckytool.ui.compose.components.AppCard
import com.luckyzyx.luckytool.ui.compose.components.CouiRowEdge
import com.luckyzyx.luckytool.ui.compose.components.HomeTopBarActions
import com.luckyzyx.luckytool.ui.compose.components.PageScaffold
import com.luckyzyx.luckytool.ui.compose.components.couiLeadingIcon
import com.luckyzyx.luckytool.ui.compose.components.couiRowEdge
import com.luckyzyx.luckytool.ui.compose.components.material.materialBottomInset
import com.luckyzyx.luckytool.ui.theme.LocalUiMode
import com.luckyzyx.luckytool.ui.theme.UiMode
import com.luckyzyx.luckytool.utils.DeviceInfoEntry
import com.composables.icons.lucide.R as LucideR
import com.itos.coui.icon.Icon as CouiIcon
import com.itos.coui.layout.Item as CouiItem
import com.itos.coui.text.Text as CouiText

/**
 * 主页快照：由页面读取服务后一次性传入，仪表盘本身不读取任何偏好或系统状态。
 *
 * 所有字段都是不可变值；刷新时页面重建整个快照并交给 Compose 比对重组。
 */
@Immutable
internal data class HomeDashboardState(
    /** 模块是否已激活，决定状态卡标题、图标与 Material 线的容器色。 */
    val moduleActive: Boolean,
    /** 当前模块版本号文本，展示在状态卡版本行。 */
    val moduleVersion: String,
    /** 当前构建类型（DEBUG / RELEASE），展示在状态卡模块状态标题行尾，为空时不显示徽标。 */
    val buildType: String? = null,
    /** 宿主 Root 方案查询结果原文（「标题：值」），未取到时为 null。 */
    val rootVersion: String? = null,
    /** Xposed 框架版本查询结果原文（「标题：值」），未取到时为 null。 */
    val frameworkVersion: String? = null,
    /** 设备信息条目；`null` 表示仍在读取，卡片显示加载占位。 */
    val deviceInfo: List<DeviceInfoEntry>? = null,
    /** 可用更新版本号文本；`null` 时不显示更新卡。 */
    val updateVersion: String? = null,
    /** 是否显示底部公告入口文案。 */
    val showNotice: Boolean = false,
)

/** 主页只负责呈现快照与转发操作，读取服务和弹窗状态由页面持有。 */
@Composable
internal fun HomeDashboard(
    state: HomeDashboardState,
    onRestart: (String) -> Unit,
    onAbout: () -> Unit,
    onUpdate: () -> Unit,
    onStatusLongClick: (() -> Unit)?,
    onCopyDeviceInfo: () -> Unit,
    onDonate: () -> Unit,
    onDonateMethods: () -> Unit,
    onOpenNotice: () -> Unit,
) {
    val listState = rememberLazyListState()
    // 设备信息明细的展开状态在配置变更（如旋转）后保留
    var detailsExpanded by rememberSaveable { mutableStateOf(false) }
    val isCoui = LocalUiMode.current == UiMode.Coui
    val colors = if (isCoui) couiHomeColors() else homeColors()
    // 首页自己画卡片，COUI 线沿用 Group 的页边距和组间距，只在列表外层留一次。
    val horizontalMargin = if (isCoui) CouiPageDefaults.horizontalMargin else 16.dp
    val cardSpacing = if (isCoui) CouiPageDefaults.groupSpacing else 12.dp
    val bottomPadding = materialBottomInset(24.dp)
    PageScaffold(
        title = stringResource(R.string.app_name),
        actions = { HomeTopBarActions(onRestart = onRestart, onAbout = onAbout) },
    ) { padding ->
        val layoutDirection = LocalLayoutDirection.current
        Box(
            Modifier
                .fillMaxSize()
                .consumeWindowInsets(padding)
                .padding(
                    start = padding.calculateStartPadding(layoutDirection),
                    end = padding.calculateEndPadding(layoutDirection),
                    bottom = padding.calculateBottomPadding(),
                ),
            contentAlignment = Alignment.TopCenter,
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.widthIn(max = 720.dp).fillMaxSize(),
                contentPadding = PaddingValues(
                    start = horizontalMargin,
                    end = horizontalMargin,
                    top = padding.calculateTopPadding() + cardSpacing,
                    bottom = bottomPadding,
                ),
                verticalArrangement = Arrangement.spacedBy(cardSpacing),
                // COUI 线用跟手回弹，Material 线保持平台默认的拉伸效果。
                overscrollEffect = if (isCoui) rememberCouiOverscrollEffect() else rememberOverscrollEffect(),
            ) {
                item(key = "status") {
                    HomeStatusCard(state, colors, onStatusLongClick)
                }
                // 只有查到可用更新时才插入更新入口卡
                if (state.updateVersion != null) {
                    item(key = "update") {
                        HomeActionCard(
                            title = stringResource(R.string.check_update_hint),
                            summary = state.updateVersion,
                            symbol = HomeSymbol.Update,
                            colors = colors,
                            onClick = onUpdate,
                            accent = true,
                        )
                    }
                }
                item(key = "device") {
                    HomeDeviceCard(
                        entries = state.deviceInfo,
                        expanded = detailsExpanded,
                        onExpandedChange = { detailsExpanded = !detailsExpanded },
                        colors = colors,
                        onCopy = onCopyDeviceInfo,
                    )
                }
                item(key = "support") {
                    HomeActionCard(
                        title = stringResource(R.string.donate_tv_title),
                        summary = stringResource(R.string.app_author),
                        symbol = HomeSymbol.Support,
                        colors = colors,
                        onClick = onDonate,
                        onLongClick = onDonateMethods,
                    )
                }
                // 公告入口是否展示由页面根据宿主授权状态决定
                if (state.showNotice) {
                    item(key = "notice") {
                        HomeText(
                            text = stringResource(R.string.authorized),
                            role = HomeTextRole.Caption,
                            color = colors.secondary,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                                .clickable(role = Role.Button, onClick = onOpenNotice)
                                .padding(horizontal = 12.dp, vertical = 12.dp),
                        )
                    }
                }
            }
        }
    }
}

/**
 * 模块状态卡：展示启用状态（含行尾的构建类型徽标）、模块版本与 Root/Xposed 运行时信息。
 *
 * COUI 线没有语义容器阶，启用态只提亮标题与图标；Material 线启用态用 primaryContainer 底色。
 * 长按（`onLongClick` 非空时）转发给调用方。
 */
@Composable
private fun HomeStatusCard(state: HomeDashboardState, colors: HomeColors, onLongClick: (() -> Unit)?) {
    val isCoui = LocalUiMode.current == UiMode.Coui
    val tonal = state.moduleActive
    // COUI 语义色没有容器阶：启用态改用强调色标题，底色仍是卡片色。
    val accentForeground = if (tonal) colors.accent else colors.foreground
    val foreground = if (isCoui) {
        accentForeground
    } else {
        if (tonal) MaterialTheme.colorScheme.onPrimaryContainer else colors.foreground
    }
    // COUI 启用态只提亮标题，正文行仍然用摘要色。
    val secondary = if (tonal && !isCoui) foreground else colors.secondary
    // COUI 的字号来自 CouiTextKind，不叠加 Material 侧的字号覆盖。
    val statusStyle = if (isCoui) null else homeStatusTextStyle(headline = true)
    val lineStyle = if (isCoui) null else homeStatusTextStyle()
    // 版本查询返回「标题：值」，这里只保留值，标题由字符串资源统一给出。
    val root = state.rootVersion?.let(::runtimeInfoValue)?.takeUnless { it.isBlank() || it == "—" } ?: "—"
    val framework = state.frameworkVersion?.let(::runtimeInfoValue)?.takeUnless { it.isBlank() || it == "—" } ?: "Xposed"
    HomeCard(
        background = if (isCoui) colors.card else if (tonal) MaterialTheme.colorScheme.primaryContainer else colors.card,
        foreground = foreground,
        onLongClick = onLongClick,
    ) {
        Column(Modifier.fillMaxWidth().padding(if (isCoui) CouiPageDefaults.rowPadding else 20.dp)) {
            // 状态标题与下方设备信息、操作卡的标题共用同一条起始线。
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (isCoui) CouiPageDefaults.iconSpacing else 12.dp),
            ) {
                HomeIcon(
                    symbol = if (state.moduleActive) HomeSymbol.Active else HomeSymbol.Inactive,
                    tint = if (state.moduleActive) (if (tonal) foreground else colors.accent) else colors.error,
                    modifier = if (isCoui) Modifier.size(CouiPageDefaults.iconSize).couiLeadingIcon() else Modifier.size(28.dp),
                )
                HomeText(
                    text = stringResource(if (state.moduleActive) R.string.module_isactivated else R.string.module_is_disabled),
                    role = HomeTextRole.Status,
                    color = foreground,
                    modifier = Modifier.weight(1f).semantics { heading() },
                    style = statusStyle,
                )
                // 状态标题独占剩余宽度，构建类型徽标排在标题行尾且保持单行，状态文案较短不与徽标争抢宽度。
                state.buildType?.let { HomeBuildTypeBadge(it, colors) }
            }
            Spacer(Modifier.height(2.dp))
            HomeText(
                "${stringResource(R.string.version)}: ${state.moduleVersion}",
                HomeTextRole.Body,
                secondary,
                style = lineStyle,
            )
            if (!state.moduleActive) {
                Spacer(Modifier.height(2.dp))
                HomeText(
                    stringResource(R.string.home_module_inactive_summary),
                    HomeTextRole.Body,
                    secondary,
                    style = lineStyle,
                )
            }
            Spacer(Modifier.height(2.dp))
            HomeText(
                "${stringResource(R.string.root_source)} $root",
                HomeTextRole.Body,
                secondary,
                style = lineStyle,
            )
            Spacer(Modifier.height(2.dp))
            HomeText(
                "${stringResource(R.string.framework_version)} $framework",
                HomeTextRole.Body,
                secondary,
                style = lineStyle,
            )
        }
    }
}

/**
 * 状态卡模块状态标题行尾的构建类型徽标。
 *
 * 单行胶囊、宽度随内容收缩；排在“模块已激活 / 模块未激活”文字之后，不换行不截断。
 */
@Composable
private fun HomeBuildTypeBadge(text: String, colors: HomeColors) {
    val isCoui = LocalUiMode.current == UiMode.Coui
    val shape = if (isCoui) CouiCapsuleShape else RoundedCornerShape(50)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(colors.accent.copy(alpha = 0.14f))
            .padding(horizontal = 8.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (isCoui) {
            CouiText(
                text = text,
                kind = CouiTextKind.GroupFooter,
                color = colors.accent,
                maxLines = 1,
            )
        } else {
            Text(
                text = text,
                color = colors.accent,
                fontSize = BuildTypeBadgeSize,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = BuildTypeBadgeLetterSpacing,
                maxLines = 1,
            )
        }
    }
}

/** 版本查询返回带标题的说明，只移除首个字段分隔符之前的标题。 */
private fun runtimeInfoValue(text: String): String {
    val separator = text.indexOfFirst { it == ':' || it == '：' }
    return if (separator < 0) text else text.substring(separator + 1).trim()
}

/**
 * 设备信息卡：主区展示机型、系统、版本三项，其余条目收进可展开明细。
 *
 * 主区随读取结果淡入淡出切换；有可展开明细时，点击卡片内任意一处（设备参数、明细行或底部切换行）
 * 都切换展开与折叠，长按转发为复制设备信息。
 */
@Composable
private fun HomeDeviceCard(
    entries: List<DeviceInfoEntry>?,
    expanded: Boolean,
    onExpandedChange: () -> Unit,
    colors: HomeColors,
    onCopy: () -> Unit,
) {
    // 主区固定三项，其余字段进可展开明细；null 表示仍在读取
    val isCoui = LocalUiMode.current == UiMode.Coui
    val rowGap = if (isCoui) 0.dp else 20.dp
    val primary = entries?.filter { it.labelRes in listOf(R.string.model, R.string.system, R.string.version) }
    val details = entries?.filterNot { it.labelRes in listOf(R.string.model, R.string.system, R.string.version) }
    // 展开按钮始终排在可见明细之后，切换时按实际可见项数计算卡片首尾。
    val detailCount = details.orEmpty().size
    val rowCount = primary.orEmpty().size + (if (expanded) detailCount else 0) + (if (detailCount > 0) 1 else 0)
    // 没有可展开明细（仍在读取或条目不足）时卡片不接管点击，只保留长按复制
    HomeCard(
        colors.card,
        colors.foreground,
        onClick = if (detailCount > 0) onExpandedChange else null,
        onLongClick = onCopy,
    ) {
        Column(Modifier.fillMaxWidth().padding(rowGap)) {
            // 读完设备信息时用淡入淡出换掉占位文案，OTA 变化后的刷新也走同一过渡，
            // 避免整块文字瞬间替换；高度由 AnimatedContent 一并动画。
            AnimatedContent(
                targetState = primary,
                transitionSpec = {
                    fadeIn(tween(DeviceInfoFadeMillis)) togetherWith fadeOut(tween(DeviceInfoFadeMillis / 2))
                },
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.TopStart,
                label = "home_device_info",
            ) { rows ->
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(rowGap)) {
                    if (rows == null) {
                        HomeText(
                            stringResource(R.string.home_info_loading), HomeTextRole.Body, colors.secondary,
                            Modifier.padding(if (isCoui) CouiPageDefaults.rowPadding else 0.dp),
                        )
                    } else {
                        rows.forEachIndexed { index, entry -> HomeDeviceRow(entry, colors, index, rowCount) }
                    }
                }
            }
            AnimatedVisibility(visible = expanded && !details.isNullOrEmpty()) {
                Column(Modifier.padding(top = rowGap), verticalArrangement = Arrangement.spacedBy(rowGap)) {
                    details.orEmpty().forEachIndexed { index, entry ->
                        HomeDeviceRow(entry, colors, primary.orEmpty().size + index, rowCount)
                    }
                }
            }
        }
        // 没有可展开的明细时不画展开按钮
        if (!details.isNullOrEmpty()) {
            val label = stringResource(if (expanded) R.string.home_device_details_hide else R.string.home_device_details_show)
            val edge = if (isCoui) couiRowEdge(rowCount - 1, rowCount) else null
            Row(
                modifier = Modifier.fillMaxWidth()
                    .defaultMinSize(minHeight = edge?.minHeight ?: 48.dp)
                    .semantics { stateDescription = label }
                    .clickable(role = Role.Button, onClick = onExpandedChange)
                    .padding(edge?.contentPadding ?: PaddingValues(horizontal = 20.dp, vertical = 12.dp)),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                HomeText(label, HomeTextRole.Body, colors.secondary, Modifier.weight(1f))
                HomeIcon(
                    if (expanded) HomeSymbol.Collapse else HomeSymbol.Expand,
                    tint = colors.secondary,
                    modifier = Modifier.size(if (isCoui) CouiPageDefaults.iconSize else 20.dp),
                )
            }
        }
    }
}

/** 单条设备信息行：按标题资源匹配图标，标题在上、值在下；未识别的标题退回信息图标。 */
@Composable
private fun HomeDeviceRow(entry: DeviceInfoEntry, colors: HomeColors, index: Int, count: Int) {
    val symbol = when (entry.labelRes) {
        R.string.model -> HomeSymbol.Phone
        R.string.system -> HomeSymbol.System
        R.string.version -> HomeSymbol.Version
        R.string.product -> HomeSymbol.Product
        R.string.build_version -> HomeSymbol.Build
        R.string.flash -> HomeSymbol.Flash
        // PAS 合并了主板信息和序列号，与单独显示的 POS 共用主板图标。
        R.string.home_device_pos, R.string.home_device_pas -> HomeSymbol.Board
        R.string.home_device_sas -> HomeSymbol.Serial
        else -> HomeSymbol.Info
    }
    val label = stringResource(entry.labelRes)
    if (LocalUiMode.current == UiMode.Coui) {
        CouiHomeRow(label, entry.value, symbol, colors.foreground, colors.secondary, couiRowEdge(index, count))
        return
    }
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        HomeIcon(symbol, colors.secondary, Modifier.padding(top = 2.dp).size(22.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            HomeText(label, HomeTextRole.Title, colors.foreground)
            HomeText(entry.value, HomeTextRole.Body, colors.secondary)
        }
    }
}

/** COUI 设备信息及操作行沿用 Item 默认图标槽、间距和行高，点击与长按交给外层卡片。 */
@Composable
private fun CouiHomeRow(
    title: String,
    summary: String,
    symbol: HomeSymbol,
    foreground: Color,
    secondary: Color,
    edge: CouiRowEdge = CouiRowEdge.None,
    trailing: @Composable () -> Unit = {},
) {
    CouiItem(
        modifier = Modifier.defaultMinSize(minHeight = edge.minHeight),
        contentPadding = edge.contentPadding,
        icon = { HomeIcon(symbol, foreground, Modifier.fillMaxSize().couiLeadingIcon()) },
        title = { HomeText(title, HomeTextRole.Title, foreground) },
        summary = { HomeText(summary, HomeTextRole.Body, secondary) },
        trailing = trailing,
    )
}

/** 操作卡片：图标 + 标题 + 摘要 + 尾部箭头；`accent` 时图标与标题用强调色，支持点击与可选长按。 */
@Composable
private fun HomeActionCard(
    title: String,
    summary: String,
    symbol: HomeSymbol,
    colors: HomeColors,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    accent: Boolean = false,
) {
    HomeCard(colors.card, colors.foreground, onClick, onLongClick) {
        if (LocalUiMode.current == UiMode.Coui) {
            CouiHomeRow(title, summary, symbol, if (accent) colors.accent else colors.foreground, colors.secondary) {
                HomeIcon(HomeSymbol.Forward, colors.secondary, Modifier.padding(start = 8.dp).size(CouiPageDefaults.iconSize))
            }
            return@HomeCard
        }
        Row(
            Modifier.fillMaxWidth().padding(20.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HomeIcon(symbol, if (accent) colors.accent else colors.foreground, Modifier.size(24.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                HomeText(title, HomeTextRole.Title, if (accent) colors.accent else colors.foreground)
                HomeText(summary, HomeTextRole.Body, colors.secondary)
            }
            HomeIcon(HomeSymbol.Forward, colors.secondary, Modifier.size(20.dp))
        }
    }
}

/** 仪表盘卡片外壳：撑满宽度；COUI 线钉住库形状，Material 线沿用 [AppCard] 默认形状。 */
@Composable
private fun HomeCard(
    background: Color,
    foreground: Color,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    AppCard(
        modifier = Modifier.fillMaxWidth(),
        containerColor = background,
        contentColor = foreground,
        // COUI 外观下的卡片由 AppCard 的 COUI 分支用 clip + card 色背景绘制，这里只钉住形状来源。
        shape = if (LocalUiMode.current == UiMode.Coui) CouiPageDefaults.shape else null,
        onClick = onClick,
        onLongClick = onLongClick,
        content = content,
    )
}

/** 设备信息切换时的淡入时长（毫秒）；淡出取其一半，避免新旧内容长时间同时可见。 */
private const val DeviceInfoFadeMillis = 220

/**
 * 仪表盘的单条主题取色集合。
 *
 * @property card 卡片底色
 * @property foreground 标题与图标前景色
 * @property secondary 摘要与正文次要色
 * @property accent 强调色（可点项、启用态标题、徽标）
 * @property error 警示色（COUI 线无该角色，失效态退回满强度正文色）
 */
private data class HomeColors(val card: Color, val foreground: Color, val secondary: Color, val accent: Color, val error: Color)

/** Material 线的取色入口，只在 [LocalUiMode] 为 Material 时调用；COUI 线走 [couiHomeColors]。 */
@Composable
private fun homeColors(): HomeColors =
    with(MaterialTheme.colorScheme) { HomeColors(surfaceBright, onSurface, onSurfaceVariant, primary, error) }

/**
 * COUI 语义色：卡片、标题、摘要与强调色都取 [CouiPageDefaults]；
 * 页面底色由 COUI 页面骨架绘制，这里不重复上色。
 *
 * COUI 色板没有 error 角色，警示态改用 onSurface 满强度表达：满强度前景色是这套色板里
 * 能表达「需要注意」的最高层级，不用 accent 是因为强调色在本页已经用来标可点项（更新卡、
 * 启用态标题），混用会让失效态看着仍像可点。当前色板下 onSurface 与 page.title 同值，
 * 所以失效卡片只看图标颜色分辨不出异常，状态语义由同卡的标题文案承担。
 */
@Composable
private fun couiHomeColors(): HomeColors {
    val page = CouiPageDefaults.themeColors()
    return HomeColors(page.card, page.title, page.summary, page.accent, CouiTheme.colorScheme.onSurface)
}

/** 仪表盘文案的语义层级，决定 COUI 线的 CouiTextKind 与 Material 线的 typography。 */
private enum class HomeTextRole {
    /** 模块启用/失效主标题。 */
    Status,

    /** 卡片行标题、设备信息标题。 */
    Title,

    /** 正文与摘要。 */
    Body,

    /** 页脚小字。 */
    Caption,
}

/** COUI 排版按现有层级对应：卡片标题走 ItemTitle，摘要走 ItemSummary，页脚提示走 GroupFooter。 */
private val HomeTextRole.couiKind: CouiTextKind
    get() = when (this) {
        HomeTextRole.Status -> CouiTextKind.ItemTitle
        HomeTextRole.Title -> CouiTextKind.ItemTitle
        HomeTextRole.Body -> CouiTextKind.ItemSummary
        HomeTextRole.Caption -> CouiTextKind.GroupFooter
    }

/** Material 线状态卡主标题字号。 */
private val StatusHeadlineSize = 22.sp
/** Material 线状态卡正文行字号。 */
private val StatusLineSize = 15.sp
/** Material 线构建类型徽标字号。 */
private val BuildTypeBadgeSize = 11.sp
/** Material 线构建类型徽标字距，小字号下略微拉宽提高可读性。 */
private val BuildTypeBadgeLetterSpacing = 0.5.sp

/**
 * Material 线的排版映射，只在 Material 分支调用。
 * COUI 线的字号与行高由 [HomeTextRole.couiKind] 交给 CouiText，不经这里，
 * 所以 COUI 渲染路径上不会读到 MaterialTheme 的排版。
 */
@Composable
private fun homeTextStyle(role: HomeTextRole): TextStyle = with(MaterialTheme.typography) {
    when (role) {
        HomeTextRole.Status -> titleLarge
        HomeTextRole.Title -> titleMedium
        HomeTextRole.Body -> bodyMedium.copy(fontWeight = FontWeight.Normal)
        HomeTextRole.Caption -> bodySmall
    }
}

/** 仪表盘文本：COUI 线按角色映射 CouiTextKind 并默认起始对齐；Material 线按角色映射 typography，`style` 可覆盖字号行高。 */
@Composable
private fun HomeText(
    text: String,
    role: HomeTextRole,
    color: Color,
    modifier: Modifier = Modifier,
    textAlign: TextAlign? = null,
    style: TextStyle? = null,
) {
    // COUI 线用 CouiText 绘制，style 只服务 Material 线。
    if (LocalUiMode.current == UiMode.Coui) {
        CouiText(
            modifier = modifier.fillMaxWidth(),
            text = text,
            kind = role.couiKind,
            color = color,
            // 仪表盘文案在不传对齐时按起始对齐。
            textAlign = textAlign ?: TextAlign.Start,
        )
        return
    }
    val resolved = (style ?: homeTextStyle(role)).copy(textDirection = TextDirection.ContentOrLtr)
    Text(text = text, style = resolved, color = color, modifier = modifier.fillMaxWidth(), textAlign = textAlign)
}

/** 状态卡片的文字排版：无额外字距、自然行高，与卡片内其他文案保持同一节奏。 */
@Composable
private fun homeStatusTextStyle(headline: Boolean = false): TextStyle =
    homeTextStyle(if (headline) HomeTextRole.Status else HomeTextRole.Body).copy(
        fontSize = if (headline) StatusHeadlineSize else StatusLineSize,
        letterSpacing = TextUnit.Unspecified,
        lineHeight = TextUnit.Unspecified,
    )

/** 仪表盘图标集合，COUI 与 Material 两条线各自映射到对应的图标资源。 */
private enum class HomeSymbol {
    /** 模块已激活（勾选圆圈）。 */
    Active,

    /** 模块未激活（警示三角）。 */
    Inactive,

    /** 机型（手机图标）。 */
    Phone,

    /** 系统信息（设置图标）。 */
    System,

    /** 系统版本。 */
    Version,

    Product,
    Build,
    Flash,
    Board,
    Serial,

    /** 未归类的设备信息。 */
    Info,

    /** 捐赠入口。 */
    Support,

    /** 检查更新入口（下载图标）。 */
    Update,

    /** 可进入项的尾部箭头（随 RTL 翻转）。 */
    Forward,

    /** 展开明细（向下箭头）。 */
    Expand,

    /** 收起明细（向上箭头）。 */
    Collapse,
}

/** 仪表盘图标：COUI 线用 Lucide 资源（Forward 随 RTL 翻转），Material 线用 Material 图标；不声明描述，语义由同行文字承担。 */
@Composable
private fun HomeIcon(symbol: HomeSymbol, tint: Color, modifier: Modifier) {
    if (LocalUiMode.current == UiMode.Coui) {
        val res = when (symbol) {
            HomeSymbol.Active -> R.drawable.home_circle_check_duofill
            HomeSymbol.Inactive -> R.drawable.home_triangle_exclamation_point_duofill
            HomeSymbol.Phone -> R.drawable.home_tablet_smartphone_duofill
            HomeSymbol.System -> R.drawable.home_settings_duofill
            HomeSymbol.Version -> R.drawable.home_git_merge_duofill
            HomeSymbol.Product -> R.drawable.home_package_duofill
            HomeSymbol.Build -> R.drawable.home_receipt_text_duofill
            HomeSymbol.Flash -> R.drawable.home_memory_stick_duofill
            HomeSymbol.Board -> R.drawable.home_circuit_board_duofill
            HomeSymbol.Serial -> R.drawable.home_cpu_duofill
            HomeSymbol.Info -> R.drawable.home_info_duofill
            HomeSymbol.Support -> R.drawable.home_gift_duofill
            HomeSymbol.Update -> R.drawable.home_hard_drive_download_duofill
            HomeSymbol.Forward ->
                if (LocalLayoutDirection.current == LayoutDirection.Rtl) LucideR.drawable.lucide_ic_chevron_left
                else LucideR.drawable.lucide_ic_chevron_right
            HomeSymbol.Expand -> LucideR.drawable.lucide_ic_chevron_down
            HomeSymbol.Collapse -> LucideR.drawable.lucide_ic_chevron_up
        }
        CouiIcon(painter = painterResource(res), contentDescription = null, tint = tint, modifier = modifier)
    } else {
        val vector: ImageVector = when (symbol) {
            HomeSymbol.Active -> Icons.Rounded.CheckCircleOutline
            HomeSymbol.Inactive -> Icons.Rounded.WarningAmber
            HomeSymbol.Phone -> Icons.Rounded.PhoneAndroid
            HomeSymbol.System -> Icons.Rounded.Settings
            HomeSymbol.Version -> Icons.Rounded.Update
            HomeSymbol.Product -> Icons.Rounded.Inventory2
            HomeSymbol.Flash -> Icons.Rounded.Memory
            HomeSymbol.Board -> Icons.Rounded.DeveloperBoard
            HomeSymbol.Serial -> Icons.Rounded.Badge
            HomeSymbol.Build, HomeSymbol.Info -> Icons.Rounded.Info
            HomeSymbol.Support -> Icons.Rounded.CardGiftcard
            HomeSymbol.Update -> Icons.Rounded.SystemUpdateAlt
            HomeSymbol.Forward -> Icons.AutoMirrored.Rounded.KeyboardArrowRight
            HomeSymbol.Expand -> Icons.Rounded.ExpandMore
            HomeSymbol.Collapse -> Icons.Rounded.ExpandLess
        }
        Icon(vector, contentDescription = null, tint = tint, modifier = modifier)
    }
}