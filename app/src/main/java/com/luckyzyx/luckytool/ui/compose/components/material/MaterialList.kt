/*
 * Material 分段列表组件（GPL-3.0）。
 */
package com.luckyzyx.luckytool.ui.compose.components.material

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldDecorator
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MaterialTheme.colorScheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SelectableDropdownMenuItem
import androidx.compose.material3.SegmentedListItem as M3SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import androidx.compose.ui.zIndex
import com.luckyzyx.luckytool.ui.compose.components.currentUiStyle
import com.luckyzyx.luckytool.ui.compose.components.handlerFor
import com.luckyzyx.luckytool.ui.compose.components.lineLimitsFor
import com.luckyzyx.luckytool.ui.compose.components.rememberSyncedTextFieldState
import com.luckyzyx.luckytool.ui.theme.DesignTokens
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** 当前列表所处分组时提供的分段行形状；为 null 时各列表条目退回默认的单卡形状。带内边直的组用它把首行/尾行圆角传给条目。 */
val LocalListItemShapes = compositionLocalOf<ListItemShapes?> { null }

/** 分段行圆角：每行各自是一张卡片，四角统一 */
private val SegmentedRadius = DesignTokens.CardRadius
/** 分段显隐、圆角与行间距过渡弹簧的刚度。 */
private const val SegmentedSpringStiffness = 800f
/** 分段过渡弹簧的阻尼比（小于 1，允许轻微回弹，圆角使用处需钳制非负）。 */
private const val SegmentedSpringDamping = 0.9f

/**
 * 把形状包成非 [androidx.compose.foundation.shape.CornerBasedShape]，让 material3 的 ListItem 不对它做形状动画。
 *
 * material3 1.5.0-beta01 内部的 AnimatedShapeState 用 Interpolatable.lerp 插值圆角、且完全不钳制：
 * 阻尼比 0.9 的 FastSpatial 弹簧在按压形状与分段行形状之间过渡时会过冲、把圆角插成负值，
 * BackgroundNode 取 outline 时抛 "Corner size in Px can't be negative"。
 * 曾出现过的实测：分段行内边还是 0dp 时，16dp→0dp 的过冲约 2.45% = -0.39dp（@3x 即 -1.1742859px）。
 * 条目短按后会立刻导航/销毁，长按则留在组合里，所以长按更容易命中这个过冲帧。
 *
 * ListItemDefaults.shapeForInteraction 只在六个变体全是 RoundedCornerShape / CornerBasedShape 时才调
 * rememberAnimatedShape，因此这里把六个变体统一换成非 CornerBasedShape 的包装形状：M3 会直接使用它、
 * 完全不做插值。
 */
internal class StaticShape(private val delegate: Shape) : Shape {
    /** 直接把绘制委托给内部形状，不插入任何过渡插值。 */
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        delegate.createOutline(size, layoutDirection, density)

    /** 仅当是同一内部形状的包装时才相等，保证组合期间形状变化能被正确识别。 */
    override fun equals(other: Any?): Boolean =
        this === other || (other is StaticShape && delegate == other.delegate)

    /** 与 delegate 保持一致的哈希值。 */
    override fun hashCode(): Int = delegate.hashCode()
}

/** 六个状态统一为 [shapeOverride]（默认取当前 [ListItemShapes.shape]）的静态形状，见 [StaticShape] */
internal fun ListItemShapes.withoutShapeAnimation(shapeOverride: Shape = shape): ListItemShapes {
    val static = StaticShape(shapeOverride)
    return copy(
        shape = static,
        selectedShape = static,
        pressedShape = static,
        focusedShape = static,
        hoveredShape = static,
        draggedShape = static,
    )
}

/** 标记分段分组 DSL 的作用域，限制嵌套调用时只能看到当前分组的成员。 */
@DslMarker
annotation class MaterialGroupDsl

/** 分段条目配色（containerColor 可覆盖，用于搜索跳转高亮等场景） */
@Composable
fun materialGroupColors(
    containerColor: Color = colorScheme.surfaceBright,
): ListItemColors = ListItemDefaults.segmentedColors(
    containerColor = containerColor,
    disabledContainerColor = containerColor,
    supportingContentColor = colorScheme.onSurfaceVariant,
    // 选中态对齐主题强调色，覆盖 material3 默认的 secondaryContainer（会偏离主题色）
    selectedContainerColor = colorScheme.primaryContainer,
    selectedContentColor = colorScheme.onPrimaryContainer,
    selectedLeadingContentColor = colorScheme.onPrimaryContainer,
    selectedTrailingContentColor = colorScheme.onPrimaryContainer,
    selectedSupportingContentColor = colorScheme.onPrimaryContainer,
)

/**
 * 分段行形状：一个分组整体仍是一张卡片——首行留上圆角、尾行留下圆角，中间行四角为直角
 * （组内行之间只有很小的间距，不各自成卡）。
 *
 * 六个状态统一为该形状、不走 material3 的形状动画（见 [StaticShape]）：内边直角（0dp）与 M3 的
 * 按压形状之间做过冲插值会算出负圆角并崩溃。
 */
@Composable
private fun defaultSegmentedShape(index: Int, count: Int): ListItemShapes {
    val base = ListItemDefaults.segmentedShapes(index, count)
    val shape = RoundedCornerShape(
        topStart = if (index <= 0) SegmentedRadius else 0.dp,
        topEnd = if (index <= 0) SegmentedRadius else 0.dp,
        bottomStart = if (index >= count - 1) SegmentedRadius else 0.dp,
        bottomEnd = if (index >= count - 1) SegmentedRadius else 0.dp,
    )
    return base.withoutShapeAnimation(shape)
}

/**
 * 分段分组 DSL 的接收者：按调用顺序收集每个条目的 key、可见性与内容，
 * 由 [MaterialGroup] 读取后统一做显隐与圆角过渡。
 */
@MaterialGroupDsl
class MaterialGroupScope {
    /** 分组内一个条目：key 用于稳定组合身份，visible 驱动显隐动画，content 是条目内容。 */
    internal data class Entry(
        /** 组合键，缺省时用条目在列表中的下标。 */
        val key: Any?,
        /** 是否显示，隐去时内容高度与透明度过渡到 0。 */
        val visible: Boolean,
        /** 条目内容，通常是一个分段列表项。 */
        val content: @Composable () -> Unit,
    )

    /** 按声明顺序累积的条目列表。 */
    internal val entries = mutableListOf<Entry>()

    /** 追加一个分段条目；未提供 key 时用当前条目数作为稳定键。 */
    fun item(
        /** 组合键，缺省取当前条目数；增删顺序变化时显式提供可避免状态错位。 */
        key: Any? = null,
        /** 是否显示该条目，切换时带高度与圆角过渡。 */
        visible: Boolean = true,
        /** 条目内容。 */
        content: @Composable () -> Unit,
    ) {
        entries.add(Entry(key ?: entries.size, visible, content))
    }
}

/** 动态分段列：条目可显隐，显隐时带弹性过渡 */
@Composable
fun MaterialGroup(
    modifier: Modifier = Modifier,
    title: String = "",
    content: MaterialGroupScope.() -> Unit,
) {
    val entries = MaterialGroupScope().apply(content).entries
    if (entries.isEmpty()) return

    Column(modifier = modifier) {
        if (title.isNotEmpty()) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = colorScheme.primary,
                modifier = Modifier.padding(start = 16.dp, top = 8.dp, bottom = 8.dp),
            )
        }

        val floatSpring = spring<Float>(SegmentedSpringDamping, SegmentedSpringStiffness)
        val dpSpring = spring<Dp>(SegmentedSpringDamping, SegmentedSpringStiffness)

        val progresses = entries.mapIndexed { index, entry ->
            key(entry.key ?: index) {
                animateFloatAsState(
                    targetValue = if (entry.visible) 1f else 0f,
                    animationSpec = floatSpring,
                    label = "SegmentedProgress",
                )
            }
        }

        val firstVisible = entries.indexOfFirst { it.visible }
        val lastVisible = entries.indexOfLast { it.visible }
        val rowGap = currentUiStyle().listRowSpacing

        Layout(
            content = {
                entries.forEachIndexed { index, entry ->
                    key(entry.key ?: index) {
                        val isFirst = if (firstVisible == -1) index == 0 else index == firstVisible
                        val isLast = if (lastVisible == -1) index == entries.lastIndex else index == lastVisible

                        val topRadius by animateDpAsState(
                            if (isFirst) SegmentedRadius else 0.dp,
                            dpSpring, label = "SegmentedTopRadius",
                        )
                        val bottomRadius by animateDpAsState(
                            if (isLast) SegmentedRadius else 0.dp,
                            dpSpring, label = "SegmentedBottomRadius",
                        )
                        // 首行紧贴分组上沿，其后的行按当前外观线的行间距分开（靠间距区分行，不画分隔线）
                        val gap by animateDpAsState(
                            if (isFirst) 0.dp else rowGap,
                            dpSpring, label = "SegmentedGap",
                        )

                        // 阻尼比 0.9 < 1 的弹簧会冲过头：圆角在 16dp→0dp 之间可能短暂为负，
                        // 负圆角会触发 RoundedCornerShape 的「Corner size in Px can't be negative」崩溃
                        val shape = RoundedCornerShape(
                            topStart = topRadius.coerceAtLeast(0.dp),
                            topEnd = topRadius.coerceAtLeast(0.dp),
                            bottomStart = bottomRadius.coerceAtLeast(0.dp),
                            bottomEnd = bottomRadius.coerceAtLeast(0.dp),
                        )

                        Box(
                            modifier = Modifier
                                .zIndex(if (entry.visible) (entries.size - index).toFloat() else -index.toFloat())
                                .graphicsLayer {
                                    val progress = progresses[index].value.coerceAtLeast(0f)
                                    clip = true
                                    this.shape = object : Shape {
                                        /** 按显隐进度裁出可见高度，从底部逐帧收放。 */
                                        override fun createOutline(
                                            size: Size,
                                            layoutDirection: LayoutDirection,
                                            density: Density,
                                        ): Outline = Outline.Rectangle(Rect(0f, 0f, size.width, size.height * progress))
                                    }
                                    alpha = (progress * 1.5f).coerceIn(0f, 1f)
                                },
                        ) {
                            CompositionLocalProvider(
                                LocalListItemShapes provides ListItemDefaults.segmentedShapes(0, 1).withoutShapeAnimation(shape),
                            ) {
                                Column(modifier = Modifier.padding(top = gap)) {
                                    entry.content()
                                }
                            }
                        }
                    }
                }
            },
        ) { measurables, constraints ->
            val placeables = measurables.map { it.measure(constraints) }
            val positions = IntArray(placeables.size)
            var y = 0f
            placeables.forEachIndexed { index, placeable ->
                positions[index] = y.roundToInt()
                y += placeable.height * progresses[index].value.coerceAtLeast(0f)
            }
            layout(constraints.maxWidth, y.roundToInt().coerceAtLeast(0)) {
                placeables.forEachIndexed { index, placeable ->
                    placeable.placeRelative(0, positions[index])
                }
            }
        }
    }
}

/** 列表里的一段：按自己在组内的位置给形状（首行上圆角、尾行下圆角、中间行直角） */
@Composable
fun MaterialItem(
    index: Int,
    count: Int,
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(
        LocalListItemShapes provides defaultSegmentedShape(index, count),
    ) {
        content()
    }
}

/** 分段列表的容器：提供当前分组的形状与 surfaceBright 底色，内部纵向排列各条目。 */
@Composable
fun MaterialItemContainer(
    /** 外部修饰链。 */
    modifier: Modifier = Modifier,
    /** 容器内容，通常放置一个或多个分段列表项。 */
    content: @Composable () -> Unit,
) {
    val shapes = LocalListItemShapes.current ?: ListItemDefaults.segmentedShapes(0, 1).withoutShapeAnimation()
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = colorScheme.surfaceBright,
        shape = shapes.shape,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            content()
        }
    }
}

/** 分段列表项：使用当前分组的静态形状包裹 material3 分段条目，缺少分组形状时退回单卡默认形状。 */
@Composable
fun MaterialListItem(
    /** 外部修饰链。 */
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    colors: ListItemColors = materialGroupColors(),
    interactionSource: MutableInteractionSource? = null,
    /** 主标题内容。 */
    headlineContent: @Composable () -> Unit,
    /** 标题上方的小字（overline）。 */
    overlineContent: @Composable (() -> Unit)? = null,
    /** 主标题下方的辅助说明。 */
    supportingContent: @Composable (() -> Unit)? = null,
    /** 头部图标或前缀内容。 */
    leadingContent: @Composable (() -> Unit)? = null,
    /** 尾部内容，如开关、箭头或当前值。 */
    trailingContent: @Composable (() -> Unit)? = null,
) {
    val shapes = LocalListItemShapes.current ?: ListItemDefaults.segmentedShapes(0, 1).withoutShapeAnimation()
    // 空点击回调仍会触发行波纹，还会让读屏把只含尾部按钮的整行识别为按钮。
    if (onClick == null && onLongClick == null) {
        M3SegmentedListItem(
            shapes = shapes,
            modifier = modifier,
            enabled = enabled,
            colors = colors,
            leadingContent = leadingContent,
            trailingContent = trailingContent,
            overlineContent = overlineContent,
            supportingContent = supportingContent,
            verticalAlignment = Alignment.CenterVertically,
            content = headlineContent,
        )
        return
    }
    M3SegmentedListItem(
        onClick = onClick ?: {},
        onLongClick = onLongClick,
        enabled = enabled,
        colors = colors,
        interactionSource = interactionSource,
        shapes = shapes,
        modifier = modifier,
        leadingContent = leadingContent,
        trailingContent = trailingContent,
        overlineContent = overlineContent,
        supportingContent = supportingContent,
        verticalAlignment = Alignment.CenterVertically,
        content = headlineContent,
    )
}

/** 开关条目：点击整行切换，尾部为 Expressive 开关 */
@Composable
fun MaterialSwitchItem(
    icon: ImageVector? = null,
    title: String,
    summary: String? = null,
    colors: ListItemColors = materialGroupColors(),
    checked: Boolean,
    enabled: Boolean = true,
    leading: (@Composable () -> Unit)? = null,
    onCheckedChange: (Boolean) -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }

    MaterialListItem(
        onClick = {
            haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
            onCheckedChange(!checked)
        },
        enabled = enabled,
        interactionSource = interactionSource,
        colors = colors,
        headlineContent = { Text(title) },
        leadingContent = leading ?: icon?.let { { Icon(it, title) } },
        trailingContent = {
            MaterialSwitch(
                checked = checked,
                enabled = enabled,
                onCheckedChange = null,
                interactionSource = interactionSource,
            )
        },
        supportingContent = summary?.let { { Text(it) } },
    )
}

/** 下拉选择条目：尾部显示当前值，点击在按压点弹出菜单 */
@Composable
fun MaterialDropdownItem(
    icon: ImageVector? = null,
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
    val haptic = LocalHapticFeedback.current
    var expanded by remember { mutableStateOf(false) }
    var anchorOffset by remember { mutableStateOf(IntOffset.Zero) }

    val hasItems = items.isNotEmpty()
    val safeIndex = if (hasItems) {
        selectedIndex.coerceIn(0, items.lastIndex)
    } else {
        -1
    }

    Box(modifier = Modifier.trackPressPosition { anchorOffset = it.round() }) {
        MaterialListItem(
            onClick = if (enabled) {
                {
                    onClick?.invoke()
                    haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                    expanded = true
                }
            } else null,
            enabled = enabled,
            colors = colors,
            leadingContent = leading ?: icon?.let { { Icon(it, title) } },
            headlineContent = { Text(text = title) },
            supportingContent = summary?.let { { Text(it) } },
            trailingContent = {
                Text(
                    text = if (hasItems && safeIndex >= 0) items[safeIndex] else "",
                    textAlign = TextAlign.End,
                    modifier = Modifier.fillMaxWidth(0.3f),
                    color = if (enabled) colorScheme.primary else colorScheme.onSurfaceVariant,
                    // material3 1.5.0 尾部默认 ItemTrailingSupportingTextFont=LabelSmall(11sp)，
                    // 覆盖为 bodyMedium(14sp)，与取值条目 PrefValueRow 的尾部值字号一致
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
        )
        MaterialAnchoredMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            anchorOffset = anchorOffset,
        ) {
            items.forEachIndexed { index, text ->
                SelectableDropdownMenuItem(
                    text = { Text(text) },
                    selected = index == safeIndex,
                    onClick = {
                        if (index in items.indices) {
                            haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                            onItemSelected(index)
                        }
                        expanded = false
                    },
                    shapes = MenuDefaults.itemShape(index = index, count = items.size),
                    // 选中态对齐主题强调色，覆盖 material3 默认的 tertiaryContainer（粉色调）
                    colors = MenuDefaults.selectableItemColors(
                        selectedTextColor = colorScheme.onPrimaryContainer,
                        selectedContainerColor = colorScheme.primaryContainer,
                        selectedLeadingIconColor = colorScheme.onPrimaryContainer,
                    ),
                    selectedLeadingIcon = {
                        Icon(
                            Icons.Filled.Check,
                            contentDescription = null,
                            modifier = Modifier.size(MenuDefaults.LeadingIconSize),
                        )
                    },
                )
            }
        }
    }
}

/** 单选项条目：点击整行选中，头部为单选按钮 */
@Composable
fun MaterialRadioItem(
    title: String,
    summary: String? = null,
    colors: ListItemColors = materialGroupColors(),
    selected: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current

    M3SegmentedListItem(
        selected = selected,
        onClick = {
            haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
            onClick()
        },
        shapes = LocalListItemShapes.current ?: ListItemDefaults.segmentedShapes(0, 1).withoutShapeAnimation(),
        enabled = enabled,
        colors = colors,
        content = { Text(title) },
        leadingContent = {
            RadioButton(
                selected = selected,
                onClick = null,
                enabled = enabled
            )
        },
        supportingContent = summary?.let { { Text(it) } }
    )
}

/** 文本输入条目：整行聚焦，头部为输入框 */
@Composable
fun MaterialTextField(
    modifier: Modifier = Modifier,
    label: String = "",
    value: String,
    onValueChange: (String) -> Unit,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    colors: ListItemColors = materialGroupColors(),
    textStyle: TextStyle = MaterialTheme.typography.bodyLarge,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    singleLine: Boolean = false,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    minLines: Int = 1,
    onTextLayout: (TextLayoutResult) -> Unit = {},
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    cursorBrush: Brush = SolidColor(colorScheme.primary),
    placeholder: @Composable (() -> Unit)? = { Text("-") },
    leadingContent: @Composable (() -> Unit)? = null,
    trailingContent: @Composable (() -> Unit)? = null,
    supportingContent: @Composable (() -> Unit)? = null,
    isError: Boolean = false,
    // 外部可注入焦点请求器（如搜索页进入即自动聚焦）；缺省内部自持，行为与原来一致
    focusRequester: FocusRequester = remember { FocusRequester() },
) {
    MaterialTextRow(
        modifier = modifier,
        label = label,
        value = value,
        onValueChange = onValueChange,
        enabled = enabled,
        readOnly = readOnly,
        colors = colors,
        textStyle = textStyle,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        singleLine = singleLine,
        maxLines = maxLines,
        minLines = minLines,
        onTextLayout = onTextLayout,
        interactionSource = interactionSource,
        cursorBrush = cursorBrush,
        placeholder = placeholder,
        leadingContent = leadingContent,
        trailingContent = trailingContent,
        supportingContent = supportingContent,
        isError = isError,
        focusRequester = focusRequester,
    )
}

/**
 * Material 线的文本输入行：整行是 material3 的分段条目，条目本身给出卡片底色与点击聚焦；
 * 内部用 [BasicTextField] 承载输入，占位文案只在输入为空时画在输入层下面。
 *
 * 只有 Material 线用到；COUI 线的输入框走库的下划线输入行（[com.itos.coui.textfield.UnderlinedTextField]，
 * 由 components/coui/CouiTextField.kt 包装），与这里的分段条目不是一套绘制。
 */
@Composable
private fun MaterialTextRow(
    modifier: Modifier,
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    enabled: Boolean,
    readOnly: Boolean,
    colors: ListItemColors,
    textStyle: TextStyle,
    keyboardOptions: KeyboardOptions,
    keyboardActions: KeyboardActions,
    singleLine: Boolean,
    maxLines: Int,
    minLines: Int,
    onTextLayout: (TextLayoutResult) -> Unit,
    interactionSource: MutableInteractionSource,
    cursorBrush: Brush,
    placeholder: @Composable (() -> Unit)?,
    leadingContent: @Composable (() -> Unit)?,
    trailingContent: @Composable (() -> Unit)?,
    supportingContent: @Composable (() -> Unit)?,
    isError: Boolean,
    focusRequester: FocusRequester,
) {
    val bringIntoViewRequester = remember { BringIntoViewRequester() }
    val coroutineScope = rememberCoroutineScope()

    MaterialListItem(
        modifier = modifier
            .bringIntoViewRequester(bringIntoViewRequester)
            .focusRequester(focusRequester),
        colors = colors,
        onClick = { focusRequester.requestFocus() },
        leadingContent = leadingContent,
        supportingContent = supportingContent,
        trailingContent = trailingContent,
        headlineContent = {
            Column {
                if (label.isNotEmpty()) {
                    Text(text = label, color = if (isError) colorScheme.error else colors.contentColor)
                }
                BasicTextField(
                    state = rememberSyncedTextFieldState(value, onValueChange),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester)
                        .onFocusChanged {
                            if (it.isFocused) {
                                coroutineScope.launch {
                                    bringIntoViewRequester.bringIntoView()
                                }
                            }
                        },
                    enabled = enabled,
                    readOnly = readOnly,
                    textStyle = textStyle.copy(
                        colors.contentColor,
                        fontSize = MaterialTheme.typography.bodyMedium.fontSize,
                        lineHeight = MaterialTheme.typography.bodyMedium.lineHeight
                    ),
                    keyboardOptions = keyboardOptions,
                    onKeyboardAction = keyboardActions.handlerFor(keyboardOptions.imeAction),
                    lineLimits = lineLimitsFor(
                        singleLine = singleLine,
                        maxLines = maxLines,
                        minLines = minLines,
                    ),
                    onTextLayout = { getResult -> getResult()?.let { onTextLayout(it) } },
                    interactionSource = interactionSource,
                    cursorBrush = cursorBrush,
                    decorator = TextFieldDecorator { innerTextField ->
                        if (value.isEmpty() && placeholder != null) {
                            Box(contentAlignment = Alignment.CenterStart) {
                                CompositionLocalProvider(
                                    LocalContentColor provides colors.contentColor
                                ) {
                                    ProvideTextStyle(value = MaterialTheme.typography.bodyMedium) {
                                        placeholder()
                                    }
                                }
                            }
                        }
                        innerTextField()
                    },
                )
            }
        }
    )
}
