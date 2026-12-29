package com.luckyzyx.luckytool.ui.compose.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.contentColorFor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.itos.coui.effect.couiButtonFeedback
import com.itos.coui.icon.Icon as CouiKitIcon
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.menu.CouiMenuItem
import com.itos.coui.menu.couiMenuAnchor
import com.itos.coui.menu.rememberCouiMenuAnchor
import com.itos.coui.theme.CouiTheme
import com.itos.coui.theme.LocalCouiContentColor
import com.luckyzyx.luckytool.ui.compose.components.coui.CouiIconsExt
import com.luckyzyx.luckytool.ui.compose.components.material.MaterialDropdownItem
import com.luckyzyx.luckytool.ui.compose.components.material.MaterialItem
import com.luckyzyx.luckytool.ui.compose.components.material.MaterialListItem
import com.luckyzyx.luckytool.ui.compose.components.material.MaterialRadioItem
import com.luckyzyx.luckytool.ui.compose.components.material.MaterialSwitchItem
import com.luckyzyx.luckytool.ui.compose.components.material.MaterialTonalCard
import com.luckyzyx.luckytool.ui.compose.components.material.materialGroupColors
import com.luckyzyx.luckytool.ui.theme.LocalUiMode
import com.luckyzyx.luckytool.ui.theme.UiMode
import com.itos.coui.checkbox.Checkbox as CouiCheckbox
import com.itos.coui.layout.Divider as CouiDivider
import com.itos.coui.layout.Item as CouiItem
import com.itos.coui.menu.Menu as CouiMenu
import com.itos.coui.radiobutton.RadioButton as CouiRadioButton
import com.itos.coui.slider.Slider as CouiSlider
import com.itos.coui.switch.Switch as CouiSwitch

/**
 * 页面列表的外观分派层：同一份调用在 COUI 外观下渲染 COUI 分组卡片与行，
 * 在 Material 外观下渲染 material3 分段列表。
 *
 * 页面只依赖这里的 App* 名称，不再区分两条线的排版差异；形状、配色与间距全部由对应外观线
 * 自己决定。需要在行内自行拼内容的场景直接用 material 或 COUI 的原语，不经过本文件。
 */

/** 沿用 KernelSU 设置行与矢量图的两层比例。只缩放行首图形，24dp 图标槽内约显示 21dp。 */
internal fun Modifier.couiLeadingIcon(): Modifier = scale(0.95f * 0.92f)

/** 多行卡片只在首尾各增加 2dp。留白放在交互区域内，让按压反馈覆盖到圆角边缘。 */
internal enum class CouiRowEdge(val top: Dp = 0.dp, val bottom: Dp = 0.dp) {
    None,
    First(top = 2.dp),
    Last(bottom = 2.dp);

    /** 单行文字也要撑出首尾留白，最小高度在反馈和手势之前生效。 */
    val minHeight = CouiPageDefaults.rowMinHeight + top + bottom

    /** 与 COUI Item 共用默认的水平和垂直留白。 */
    val contentPadding = PaddingValues(
        start = CouiPageDefaults.rowPadding,
        top = CouiPageDefaults.contentPadding + top,
        end = CouiPageDefaults.rowPadding,
        bottom = CouiPageDefaults.contentPadding + bottom,
    )
}

/** 按当前可见顺序确定首尾，单项卡片沿用默认尺寸。 */
internal fun couiRowEdge(index: Int, count: Int): CouiRowEdge = when {
    count <= 1 -> CouiRowEdge.None
    index == 0 -> CouiRowEdge.First
    index == count - 1 -> CouiRowEdge.Last
    else -> CouiRowEdge.None
}

/** 非空时由外层容器负责卡片与分隔线，行只绘制内容。 */
internal val LocalCouiRowEdge = compositionLocalOf<CouiRowEdge?> { null }

/**
 * 行是否不要自己的卡片。[AppFlatRows] 给 true：material 线的行据此把容器色换成透明，
 * COUI 线的行没有底色可去（走 [LocalCouiRowEdge]）。
 */
internal val LocalFlatRows = compositionLocalOf { false }

/**
 * 无卡片行组：行不铺底色、不画圆角，行间分隔线由调用方自己画。
 *
 * 弹层内部的候选列表用它：浅色预设下弹层底色与卡片同色，分段卡片既没有边界、
 * 又把整列糊成一块，不如让行直接落在弹层底色上。两条线一起去卡片：
 * COUI 线关掉行自绘的卡片底，material 线把分段行的容器色换透明。
 */
@Composable
fun AppFlatRows(content: @Composable () -> Unit) {
    CompositionLocalProvider(
        LocalFlatRows provides true,
        LocalCouiRowEdge provides CouiRowEdge.None,
        content = content,
    )
}

/** 当前是否走 COUI 外观线：各 App* 组件据此分派到 COUI 或 Material 实现。 */
private val isCouiAppearance: Boolean
    @Composable get() = LocalUiMode.current == UiMode.Coui

/** 分组内沿用父级的卡片与首尾留白，独立行自行绘制单项卡片。 */
@Composable
private fun CouiRowFrame(content: @Composable (CouiRowEdge) -> Unit) {
    val edge = LocalCouiRowEdge.current
    if (edge != null) {
        Column(modifier = Modifier.fillMaxWidth()) { content(edge) }
    } else {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(CouiPageDefaults.shape)
                .background(CouiPageDefaults.themeColors().card),
        ) {
            content(CouiRowEdge.None)
        }
    }
}

/** 单条目形状提供者：Material 侧给分段圆角，COUI 侧把行标成组内条目 */
@Composable
fun AppItem(
    index: Int,
    count: Int,
    leadingIconSize: Dp? = null,
    content: @Composable () -> Unit,
) {
    // 无卡片行组不需要分段形状：形状只为卡片圆角服务，行本身已经没有底色
    if (LocalFlatRows.current) {
        Column(modifier = Modifier.fillMaxWidth()) { content() }
        return
    }
    if (!isCouiAppearance) {
        MaterialItem(index = index, count = count, content = content)
        return
    }
    // 祖先（分组渲染的唯一实现）已经画好卡片：只出正文，圆角、底色与行间线都归那一层
    if (LocalCouiRowEdge.current != null) {
        Column(modifier = Modifier.fillMaxWidth()) { content() }
        return
    }
    // 没有分组容器承载（列表直接平铺行）：按 index/count 自绘分段卡片，
    // 与库 Group 的分组卡片观感一致，相邻行拼起来仍是一张连续卡片。
    CouiSegmentCard(index, count, leadingIconSize, content)
}

/** 分段卡片的圆角：与 COUI 分组卡片的 24dp 圆角同一取值。 */
private val CouiSegmentCorner = CouiPageDefaults.shape.radius

/** 平铺行的分段卡片：组首圆上两角、组尾圆下两角、组内直边，行间由除末行外的切片绘制分隔线。 */
@Composable
private fun CouiSegmentCard(
    index: Int,
    count: Int,
    leadingIconSize: Dp?,
    content: @Composable () -> Unit,
) {
    val colors = CouiPageDefaults.themeColors()
    val shape: Shape = when {
        count <= 1 -> CouiPageDefaults.shape
        index <= 0 -> RoundedCornerShape(topStart = CouiSegmentCorner, topEnd = CouiSegmentCorner)
        index >= count - 1 -> RoundedCornerShape(
            bottomStart = CouiSegmentCorner,
            bottomEnd = CouiSegmentCorner
        )

        else -> RectangleShape
    }
    CompositionLocalProvider(LocalCouiRowEdge provides couiRowEdge(index, count)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.card),
        ) {
            content()
            if (index < count - 1) CouiDivider(startIndent = couiDividerStart(leadingIconSize))
        }
    }
}

/** 通用行：标题 + 说明 + 首尾内容槽 */
@Composable
fun AppListItem(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    colors: ListItemColors = materialGroupColors(),
    interactionSource: MutableInteractionSource? = null,
    headlineContent: @Composable () -> Unit,
    overlineContent: @Composable (() -> Unit)? = null,
    supportingContent: @Composable (() -> Unit)? = null,
    leadingContent: @Composable (() -> Unit)? = null,
    trailingContent: @Composable (() -> Unit)? = null,
    /** COUI 行首图标槽边长，默认与 CouiItem 一致；Material 线不使用 */
    iconSize: Dp = CouiPageDefaults.iconSize,
) {
    if (!isCouiAppearance) {
        MaterialListItem(
            modifier = modifier,
            onClick = onClick,
            onLongClick = onLongClick,
            enabled = enabled,
            // 无卡片行组把分段卡片的容器色换透明：卡片底色就来自这里，形状本身随之不可见
            colors = if (LocalFlatRows.current) materialGroupColors(containerColor = Color.Transparent) else colors,
            interactionSource = interactionSource,
            headlineContent = headlineContent,
            overlineContent = overlineContent,
            supportingContent = supportingContent,
            leadingContent = leadingContent,
            trailingContent = trailingContent,
        )
        return
    }
    val title: @Composable () -> Unit = {
        Column {
            overlineContent?.invoke()
            headlineContent()
        }
    }
    CouiRowFrame { edge ->
        // CouiItem 只装点击；需要长按时按同一排版自建行，保证两条路径的间距与反馈一致
        if (onLongClick != null) {
            CouiLongPressItem(
                edge = edge,
                modifier = modifier,
                onClick = onClick,
                onLongClick = onLongClick,
                enabled = enabled,
                leading = leadingContent,
                title = title,
                summary = supportingContent,
                trailing = trailingContent,
                iconSize = iconSize,
            )
        } else {
            CouiItem(
                contentPadding = edge.contentPadding,
                modifier = modifier.defaultMinSize(minHeight = edge.minHeight),
                icon = leadingContent,
                iconSize = iconSize,
                title = title,
                summary = supportingContent,
                trailing = { trailingContent?.invoke() },
                onClick = onClick,
                enabled = enabled,
            )
        }
    }
}

/** COUI 行的长按形态：CouiItem 只装点击，需要长按时按同一排版自建行。 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CouiLongPressItem(
    edge: CouiRowEdge,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)?,
    onLongClick: (() -> Unit)?,
    enabled: Boolean,
    leading: (@Composable () -> Unit)?,
    title: @Composable () -> Unit,
    summary: (@Composable () -> Unit)?,
    trailing: (@Composable () -> Unit)?,
    iconSize: Dp = CouiPageDefaults.iconSize,
) {
    val dark = CouiTheme.isDark
    val source = remember { MutableInteractionSource() }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = edge.minHeight)
            .couiButtonFeedback(
                dark = dark,
                interactionSource = source,
                enabled = enabled,
                list = true
            )
            .combinedClickable(
                interactionSource = source,
                indication = null,
                enabled = enabled,
                onClick = { onClick?.invoke() },
                onLongClick = onLongClick,
            )
            .padding(edge.contentPadding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) {
            Box(
                modifier = Modifier
                    .padding(end = CouiPageDefaults.iconSpacing)
                    .size(iconSize),
                contentAlignment = Alignment.Center,
            ) { leading() }
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(CouiPageDefaults.summarySpacing),
        ) {
            title()
            summary?.invoke()
        }
        trailing?.invoke()
    }
}

/** 开关行：点击整行切换，行尾为 COUI 开关 */
@Composable
fun AppSwitchItem(
    icon: ImageVector? = null,
    painter: Painter? = null,
    title: String,
    summary: String? = null,
    colors: ListItemColors = materialGroupColors(),
    checked: Boolean,
    enabled: Boolean = true,
    leading: (@Composable () -> Unit)? = null,
    onCheckedChange: (Boolean) -> Unit,
) {
    if (!isCouiAppearance) {
        MaterialSwitchItem(
            icon = icon,
            title = title,
            summary = summary,
            colors = colors,
            checked = checked,
            enabled = enabled,
            leading = leading,
            onCheckedChange = onCheckedChange,
        )
        return
    }
    val pageColors = CouiPageDefaults.themeColors()
    val dark = CouiTheme.isDark
    val source = remember { MutableInteractionSource() }
    CouiRowFrame { edge ->
        CouiItem(
            contentPadding = edge.contentPadding,
            modifier = Modifier.defaultMinSize(minHeight = edge.minHeight).toggleable(
                value = checked,
                interactionSource = source,
                indication = null,
                enabled = enabled,
                role = Role.Switch,
                onValueChange = onCheckedChange,
            ),
            icon = leading ?: when {
                painter != null -> {
                    {
                        CouiKitIcon(
                            painter = painter,
                            contentDescription = null,
                            tint = pageColors.title,
                            modifier = Modifier.size(CouiPageDefaults.iconSize),
                        )
                    }
                }

                icon != null -> {
                    { CouiIcon(icon, pageColors.title, CouiPageDefaults.iconSize) }
                }

                else -> null
            },
            title = { CouiRowTitle(title, enabled, pageColors) },
            summary = summary?.let { text -> { CouiRowSummary(text, enabled, pageColors) } },
            trailing = {
                CouiSwitch(
                    modifier = Modifier.padding(start = CouiPageDefaults.iconSpacing),
                    checked = checked,
                    enabled = enabled,
                    onCheckedChange = null,
                    interactionSource = source,
                    onDragCheckedChange = { onCheckedChange(it) },
                    dark = dark,
                )
            },
        )
    }
}

/** 复选框行：点击整行切换，行尾为复选框 */
@Composable
fun AppCheckItem(
    title: String,
    summary: String? = null,
    colors: ListItemColors = materialGroupColors(),
    checked: Boolean,
    enabled: Boolean = true,
    leading: (@Composable () -> Unit)? = null,
    onCheckedChange: (Boolean) -> Unit,
) {
    if (!isCouiAppearance) {
        MaterialListItem(
            onClick = { onCheckedChange(!checked) },
            enabled = enabled,
            colors = colors,
            headlineContent = { Text(title) },
            supportingContent = summary?.let { { Text(it) } },
            leadingContent = leading,
            trailingContent = {
                Checkbox(checked = checked, onCheckedChange = null, enabled = enabled)
            },
        )
        return
    }
    val pageColors = CouiPageDefaults.themeColors()
    val source = remember { MutableInteractionSource() }
    CouiRowFrame { edge ->
        CouiItem(
            contentPadding = edge.contentPadding,
            modifier = Modifier.defaultMinSize(minHeight = edge.minHeight).toggleable(
                value = checked,
                interactionSource = source,
                indication = null,
                enabled = enabled,
                role = Role.Checkbox,
                onValueChange = onCheckedChange,
            ),
            icon = leading,
            title = { CouiRowTitle(title, enabled, pageColors) },
            summary = summary?.let { text -> { CouiRowSummary(text, enabled, pageColors) } },
            trailing = {
                CouiCheckbox(
                    modifier = Modifier.padding(start = CouiPageDefaults.iconSpacing),
                    checked = checked,
                    enabled = enabled,
                )
            },
        )
    }
}

/** 单选项行：点击整行选中，行首为 COUI 单选按钮 */
@Composable
fun AppRadioItem(
    title: String,
    summary: String? = null,
    colors: ListItemColors = materialGroupColors(),
    selected: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    if (!isCouiAppearance) {
        MaterialRadioItem(
            title = title,
            summary = summary,
            colors = colors,
            selected = selected,
            enabled = enabled,
            onClick = onClick,
        )
        return
    }
    val pageColors = CouiPageDefaults.themeColors()
    val source = remember { MutableInteractionSource() }
    CouiRowFrame { edge ->
        CouiItem(
            contentPadding = edge.contentPadding,
            modifier = Modifier.defaultMinSize(minHeight = edge.minHeight).selectable(
                selected = selected,
                interactionSource = source,
                indication = null,
                enabled = enabled,
                role = Role.RadioButton,
                onClick = onClick,
            ),
            icon = { CouiRadioButton(selected = selected, enabled = enabled) },
            title = { CouiRowTitle(title, enabled, pageColors) },
            summary = summary?.let { text -> { CouiRowSummary(text, enabled, pageColors) } },
        )
    }
}

/** 下拉选择行：行尾显示当前项，点击在触点处展开 COUI 菜单 */
@Composable
fun AppDropdownItem(
    icon: ImageVector? = null,
    painter: Painter? = null,
    title: String,
    summary: String? = null,
    items: List<String>,
    colors: ListItemColors = materialGroupColors(),
    enabled: Boolean = true,
    leading: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    selectedIndex: Int,
    onItemSelected: (Int) -> Unit,
) {
    if (!isCouiAppearance) {
        MaterialDropdownItem(
            icon = icon,
            title = title,
            summary = summary,
            items = items,
            colors = colors,
            enabled = enabled,
            leading = leading,
            onClick = onClick,
            selectedIndex = selectedIndex,
            onItemSelected = onItemSelected,
        )
        return
    }
    val pageColors = CouiPageDefaults.themeColors()
    val dark = CouiTheme.isDark
    val source = remember { MutableInteractionSource() }
    // 无参锚点按触点定位；传 horizontalMargin 会切到相对控件居中的按钮锚点，菜单不再跟随点击位置
    val anchor = rememberCouiMenuAnchor()
    var expanded by remember { mutableStateOf(false) }
    val hasItems = items.isNotEmpty()
    val safeIndex = if (hasItems) selectedIndex.coerceIn(0, items.lastIndex) else -1
    val menuItems = items.mapIndexed { index, text ->
        CouiMenuItem(value = index, text = text, selected = index == safeIndex)
    }
    CouiRowFrame { edge ->
        Box {
            CouiItem(
                contentPadding = edge.contentPadding,
                modifier = Modifier
                    .defaultMinSize(minHeight = edge.minHeight)
                    .couiMenuAnchor(anchor)
                    .couiButtonFeedback(
                        dark = dark,
                        interactionSource = source,
                        enabled = enabled,
                        list = true,
                        // 菜单展开期间保持按压底色，行在弹层打开时不失去高亮
                        hoverLocked = expanded,
                    )
                    .clickable(
                        interactionSource = source,
                        indication = null,
                        enabled = enabled,
                        role = Role.Button,
                    ) {
                        onClick?.invoke()
                        anchor.open { expanded = true }
                    },
                icon = leading ?: when {
                    painter != null -> {
                        {
                            CouiKitIcon(
                                painter = painter,
                                contentDescription = null,
                                tint = pageColors.title,
                                modifier = Modifier.size(CouiPageDefaults.iconSize),
                            )
                        }
                    }

                    icon != null -> {
                        { CouiIcon(icon, pageColors.title, CouiPageDefaults.iconSize) }
                    }

                    else -> null
                },
                title = { CouiRowTitle(title, enabled, pageColors) },
                summary = summary?.let { text -> { CouiRowSummary(text, enabled, pageColors) } },
                trailing = {
                    CouiRowValue(
                        text = if (hasItems && safeIndex >= 0) items[safeIndex] else "",
                        enabled = enabled,
                        colors = pageColors,
                    )
                    // 视口是 14×24 的窄条，按视口摆；塞进方盒子会被压扁成一半高
                    CouiIcon(
                        vector = CouiIconsExt.Popup,
                        tint = couiTrailingIconTint(dark),
                        width = 14.dp,
                        height = 24.dp,
                        modifier = Modifier.padding(start = 4.dp),
                    )
                },
            )
            CouiMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                items = menuItems,
                onItemClick = { item ->
                    expanded = false
                    if (item.value in items.indices) onItemSelected(item.value)
                },
                anchor = anchor,
            )
        }
    }
}

/** 卡片：内容自带的排版不变，只换容器颜色与圆角来源 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AppCard(
    modifier: Modifier = Modifier,
    containerColor: Color = Color.Unspecified,
    contentColor: Color = Color.Unspecified,
    shape: Shape? = null,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    content: @Composable () -> Unit,
) {
    if (!isCouiAppearance) {
        MaterialTonalCard(
            modifier = modifier,
            containerColor = containerColor.takeOrElse { MaterialTheme.colorScheme.surfaceBright },
            contentColor = contentColor.takeOrElse {
                contentColorFor(containerColor.takeOrElse { MaterialTheme.colorScheme.surfaceBright })
            },
            shape = shape ?: MaterialTheme.shapes.large,
            enabled = enabled,
            onClick = onClick,
            onLongClick = onLongClick,
            interactionSource = interactionSource,
            content = content,
        )
        return
    }
    val pageColors = CouiPageDefaults.themeColors()
    val resolvedShape = shape ?: CouiPageDefaults.shape
    val background = containerColor.takeOrElse { pageColors.card }
    val interaction = when {
        onLongClick != null -> Modifier.combinedClickable(
            enabled = enabled,
            onClick = { onClick?.invoke() },
            onLongClick = onLongClick,
            interactionSource = interactionSource,
            indication = LocalIndication.current,
        )

        onClick != null -> Modifier.clickable(
            enabled = enabled,
            onClick = onClick,
            interactionSource = interactionSource,
            indication = LocalIndication.current,
        )

        else -> Modifier
    }
    val resolvedContentColor = contentColor.takeOrElse {
        if (background == pageColors.card) pageColors.title else Color.Unspecified
    }
    val container = modifier
        .clip(resolvedShape)
        .background(background)
        .then(interaction)
    CompositionLocalProvider(LocalCouiContentColor provides resolvedContentColor) {
        Column(modifier = container) {
            content()
        }
    }
}

/**
 * COUI 图标：统一按 COUI 图标的视口尺寸与着色方式绘制。
 *
 * 方形图标只给 [width] 即可；窄条图标（行尾折角箭头这类 12×24、14×24 视口）必须把
 * [height] 一起给出，否则会被 `size` 按方盒子非等比压扁，笔画与高度都缩掉一半。
 */
@Composable
private fun CouiIcon(
    vector: ImageVector,
    tint: Color,
    width: androidx.compose.ui.unit.Dp = CouiPageDefaults.iconSize,
    height: androidx.compose.ui.unit.Dp = width,
    modifier: Modifier = Modifier,
) {
    CouiKitIcon(
        imageVector = vector,
        contentDescription = null,
        tint = tint,
        modifier = modifier.size(width = width, height = height),
    )
}

/**
 * 开关：外观分派，COUI 外观下用 COUI 开关的轨道与把手。
 *
 * [interactionSource] 给整行共用时传行自己的那一个：按压反馈、悬停高光会与整行同步；
 * 不传则开关自己新建一个。
 */
@Composable
fun AppSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    interactionSource: MutableInteractionSource? = null,
) {
    val source = interactionSource ?: remember { MutableInteractionSource() }
    if (!isCouiAppearance) {
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = modifier,
            enabled = enabled,
            interactionSource = source,
        )
        return
    }
    CouiSwitch(
        modifier = modifier,
        checked = checked,
        onCheckedChange = onCheckedChange,
        enabled = enabled,
        interactionSource = source,
    )
}

/**
 * 滑条：外观分派，COUI 外观下把 M3 的 SliderState 映射成 COUI 的值式滑条。
 *
 * [steps] 是区间内的等分点数，两条线都按它吸附到离散档位；[showTickMarks] 只作用于 COUI 线，
 * 开启后在轨道上画出每档的点位（SectionSeekBar 的点位与吸附）；Material 线的 M3 Slider
 * 由 state 里的 steps 自行绘制点位。
 */
@Composable
fun AppSlider(
    state: SliderState,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    showTickMarks: Boolean = false,
    onValueChangeFinished: (() -> Unit)? = null,
) {
    if (!isCouiAppearance) {
        Slider(
            state = state,
            onValueChange = onValueChange,
            modifier = modifier,
            enabled = enabled,
            onValueChangeFinished = onValueChangeFinished,
        )
        return
    }
    CouiSlider(
        modifier = modifier,
        value = state.value,
        onValueChange = {
            state.value = it
            onValueChange(it)
        },
        valueRange = valueRange,
        steps = steps,
        showTickMarks = showTickMarks,
        enabled = enabled,
        onValueChangeFinished = { onValueChangeFinished?.invoke() },
    )
}