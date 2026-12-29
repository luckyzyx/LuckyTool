package com.luckyzyx.luckytool.ui.compose.components.style

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.itos.coui.checkbox.Checkbox as CouiCheckbox
import com.itos.coui.icon.Icon
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.radiobutton.RadioButton as CouiRadioButton
import com.itos.coui.layout.Footer as CouiFooter
import com.itos.coui.layout.Divider as CouiDivider
import com.itos.coui.layout.Item as CouiItem
import com.itos.coui.sheet.BottomSheet as CouiBottomSheet
import com.itos.coui.sheet.CouiSheetButton
import com.itos.coui.slider.CouiSliderDefaults
import com.itos.coui.slider.Slider as CouiSlider
import com.itos.coui.switch.Switch as CouiSwitch
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text as CouiText
import com.itos.coui.text.rememberCouiTextStyle
import com.itos.coui.theme.CouiTheme
import com.luckyzyx.luckytool.ui.compose.components.FallbackBadgeColor
import com.luckyzyx.luckytool.ui.compose.components.IconBadgeColors
import com.luckyzyx.luckytool.ui.compose.components.NoteTone
import com.luckyzyx.luckytool.ui.compose.components.CouiCard
import com.luckyzyx.luckytool.ui.compose.components.CouiPrefGroup
import com.luckyzyx.luckytool.ui.compose.components.CouiRowSummary
import com.luckyzyx.luckytool.ui.compose.components.CouiRowTitle
import com.luckyzyx.luckytool.ui.compose.components.CouiRowValue
import com.luckyzyx.luckytool.ui.compose.components.CouiRowsColumn
import com.luckyzyx.luckytool.ui.compose.components.LocalCouiRowEdge
import com.luckyzyx.luckytool.ui.compose.components.PrefCardRow
import com.luckyzyx.luckytool.ui.compose.components.PrefRow
import com.luckyzyx.luckytool.ui.compose.components.PrefStyle
import com.luckyzyx.luckytool.ui.compose.components.PrefSwitchRow
import com.luckyzyx.luckytool.ui.compose.components.coui.CouiFilledButton
import com.luckyzyx.luckytool.ui.compose.components.coui.CouiCircularProgressIndicator
import com.luckyzyx.luckytool.ui.compose.components.coui.CouiFilterChip
import com.luckyzyx.luckytool.ui.compose.components.coui.CouiSegmentedTabs
import com.luckyzyx.luckytool.ui.compose.components.coui.CouiSuggestionChip
import com.luckyzyx.luckytool.ui.compose.components.coui.CouiTextField
import com.luckyzyx.luckytool.ui.compose.components.coui.CouiIconButton
import com.luckyzyx.luckytool.ui.compose.components.coui.CouiIconsExt
import com.luckyzyx.luckytool.ui.compose.components.coui.CouiTextButton
import com.luckyzyx.luckytool.ui.compose.components.couiLeadingIcon
import com.luckyzyx.luckytool.ui.compose.components.couiTrailingIconTint
import com.luckyzyx.luckytool.ui.compose.components.pageInset
import com.luckyzyx.luckytool.ui.compose.components.snapToStep
import kotlin.math.roundToInt

/**
 * COUI 线的设置区块实现：库的 Item / Slider / 按钮与 COUI 色板。
 *
 * 行内缩由库的 Item 自带，所以 [RowInset] 在这里不补边距；卡片是 [CouiCard]（24dp 圆角 + 卡片底色），
 * 分组用库的 Group（[CouiPrefGroup]）—— 标题、说明、footer、组内分隔线都由它画。
 */
internal object CouiPrefStyle : PrefStyle {

    /** 设置行标题：按 COUI 行标题样式渲染，支持禁用降色与多行截断。 */
    @Composable
    override fun Title(text: String, enabled: Boolean, maxLines: Int, overflow: TextOverflow) {
        CouiRowTitle(text, enabled, CouiPageDefaults.themeColors(), maxLines, overflow)
    }

    /** 设置行说明：按 COUI 行说明样式渲染，支持禁用降色与多行截断。 */
    @Composable
    override fun Summary(text: String, enabled: Boolean, maxLines: Int, overflow: TextOverflow) {
        CouiRowSummary(text, enabled, CouiPageDefaults.themeColors(), maxLines, overflow)
    }

    /** 设置行右侧当前值：交给 COUI 行值样式，按启用状态调整颜色。 */
    @Composable
    override fun Value(text: String, enabled: Boolean) {
        CouiRowValue(text = text, enabled = enabled, colors = CouiPageDefaults.themeColors())
    }

    /** 可点击行的尾部箭头：图标槽 12dp 宽，颜色取 COUI 尾部图标色调。 */
    @Composable
    override fun Chevron() {
        Icon(
            imageVector = CouiIconsExt.Next,
            contentDescription = null,
            modifier = Modifier.size(width = 12.dp, height = 24.dp),
            tint = couiTrailingIconTint(CouiTheme.isDark),
        )
    }

    /** 按需加载 COUI 资源，未指定时沿用传入的矢量图标。 */
    @Composable
    override fun Icon(icon: ImageVector, @DrawableRes couiIcon: Int?, isLeading: Boolean) {
        Icon(
            modifier = if (isLeading) Modifier.couiLeadingIcon() else Modifier,
            painter = couiIcon?.let { painterResource(it) } ?: rememberVectorPainter(icon),
            contentDescription = null,
            tint = CouiTheme.colorScheme.onSurface,
        )
    }

    /** 说明/错误提示文本：Summary 用 COUI 说明色，Error 退回正文色（COUI 色板无 error 角色）。 */
    @Composable
    override fun Note(text: String, modifier: Modifier, textAlign: TextAlign?, tone: NoteTone) {
        CouiText(
            modifier = modifier,
            text = text,
            kind = CouiTextKind.ItemSummary,
            // COUI 色板没有 error 角色：错误态退回正文满强度，靠文案本身说明问题
            color = when (tone) {
                NoteTone.Summary -> CouiPageDefaults.themeColors().summary
                NoteTone.Error -> CouiTheme.colorScheme.onSurface
            },
            textAlign = textAlign,
        )
    }

    /** 短命令使用说明字号和等宽字体，长地址可在空格处换行。 */
    @Composable
    override fun MonoText(text: String, modifier: Modifier) {
        BasicText(
            text = text,
            modifier = modifier,
            style = rememberCouiTextStyle(CouiTextKind.ItemSummary).copy(
                color = CouiTheme.colorScheme.onSurface,
                fontFamily = FontFamily.Monospace,
            ),
        )
    }

    /** 单选/复选指示器：radio 为 true 时用 COUI 单选按钮，否则用复选框；勾选态与可用态由调用方控制。 */
    @Composable
    override fun ChoiceIndicator(radio: Boolean, checked: Boolean, enabled: Boolean) {
        if (radio) {
            CouiRadioButton(selected = checked, enabled = enabled)
        } else {
            CouiCheckbox(checked = checked, enabled = enabled)
        }
    }

    /** 高亮容器底色：COUI 卡片自带按压/高亮反馈，这里固定透明不叠加。 */
    @Composable
    override fun highlightContainer(active: Boolean): Color = Color.Transparent

    /** 图标徽标配色：colorful 时用指定容器色（缺省用兜底色）配白字，否则用 COUI accent 配 onAccent。 */
    @Composable
    override fun iconBadgeColors(colorful: Boolean, color: Color?): IconBadgeColors {
        val colors = CouiPageDefaults.themeColors()
        return if (colorful) {
            IconBadgeColors(container = color ?: FallbackBadgeColor, content = Color.White)
        } else {
            // CouiPageColors 只有 accent，前景色取主题色板的 onAccent
            IconBadgeColors(container = colors.accent, content = CouiTheme.colorScheme.onAccent)
        }
    }

    /**
     * 滑条设置行：标题行展示当前值，下方 COUI 滑条独占一行。
     *
     * 拖动期间只更新本地值，避免外部重组打断手势；松手时吸附到步进并只提交一次。
     */
    @Composable
    override fun SliderRow(
        title: String,
        value: Int,
        min: Int,
        max: Int,
        step: Int,
        steps: Int,
        summary: String?,
        label: (Int) -> String,
        enabled: Boolean,
        modifier: Modifier,
        onCommit: (Int) -> Unit,
    ) {
        val dark = CouiTheme.isDark
        val pageColors = CouiPageDefaults.themeColors()
        var dragging by remember { mutableStateOf(false) }
        var dragValue by remember { mutableFloatStateOf(value.toFloat()) }
        // 外部值变化时同步回页内值；拖动期间 value 不变，因此不会覆盖用户手势
        LaunchedEffect(value) { if (!dragging) dragValue = value.toFloat() }
        val shown = if (dragging) dragValue else value.toFloat()
        // 滑条行由标题与轨道组成，首尾留白放在整行两端。
        val edge = LocalCouiRowEdge.current
        Column(modifier = modifier.fillMaxWidth().padding(top = edge?.top ?: 0.dp, bottom = edge?.bottom ?: 0.dp)) {
            // 标题行：标题 + 当前值，行高与开关行一致
            CouiItem(
                title = { CouiRowTitle(title, enabled, pageColors) },
                summary = summary?.let { text -> { CouiRowSummary(text, enabled, pageColors) } },
                trailing = {
                    CouiRowValue(
                        text = label(shown.roundToInt()),
                        enabled = enabled,
                        colors = pageColors,
                    )
                },
            )
            // 滑条独立占一行，左右内缩与行内容对齐
            CouiSlider(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = CouiPageDefaults.rowPadding,
                        end = CouiPageDefaults.rowPadding,
                        bottom = 8.dp,
                    ),
                value = shown,
                onValueChange = {
                    dragging = true
                    dragValue = it
                },
                colors = CouiSliderDefaults.colors(pageColors.accent, dark, enabled),
                dark = dark,
                valueRange = min.toFloat()..max.toFloat(),
                steps = steps,
                enabled = enabled,
                onValueChangeFinished = {
                    dragging = false
                    val stepped = snapToStep(dragValue, min, max, step)
                    dragValue = stepped.toFloat()
                    onCommit(stepped)
                },
            )
        }
    }

    /** 主操作按钮：委托 COUI 填充按钮。 */
    @Composable
    override fun Button(text: String, onClick: () -> Unit, modifier: Modifier, enabled: Boolean) {
        CouiFilledButton(text = text, onClick = onClick, modifier = modifier, enabled = enabled)
    }

    /** 次级文本按钮：委托 COUI 文本按钮。 */
    @Composable
    override fun TextButton(text: String, onClick: () -> Unit, modifier: Modifier, enabled: Boolean) {
        CouiTextButton(text = text, onClick = onClick, modifier = modifier, enabled = enabled)
    }

    /** 图标按钮：读屏描述挂在点击面上；danger 时图标用正文色，否则用次要色。 */
    @Composable
    override fun IconButton(
        onClick: () -> Unit,
        contentDescription: String,
        modifier: Modifier,
        enabled: Boolean,
        icon: ImageVector?,
        painter: Painter?,
        danger: Boolean,
    ) {
        // 描述挂在点击面上：图标自己不再声明，避免读屏重复播报
        CouiIconButton(
            onClick = onClick,
            contentDescription = contentDescription,
            modifier = modifier,
            enabled = enabled,
        ) {
            val resolved = painter ?: icon?.let { rememberVectorPainter(it) }
            if (resolved != null) {
                Icon(
                    painter = resolved,
                    contentDescription = null,
                    tint = if (danger) {
                        CouiTheme.colorScheme.onSurface
                    } else {
                        CouiTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
        }
    }

    /** 设置分组：由 COUI Group 画标题、说明与 footer，组内行交给 [CouiRowsColumn] 排列。 */
    @Composable
    override fun Section(
        rows: List<PrefCardRow>,
        modifier: Modifier,
        title: String?,
        summary: String?,
        footer: String?,
    ) {
        CouiPrefGroup(title = title, summary = summary, footer = footer, modifier = modifier) {
            CouiRowsColumn(rows = rows)
        }
    }

    /**
     * 分组标题：标题用 GroupTitle 但强制起始对齐（绕过库内居中），附带说明时用 GroupFooter 字号。
     *
     * `materialInset` 仅在 Material 线有效，COUI 使用固定的 32dp 左右边距。
     */
    @Composable
    override fun CategoryHeader(title: String, summary: String?, materialInset: Dp) {
        val colors = CouiPageDefaults.themeColors()
        Column(modifier = Modifier.fillMaxWidth()) {
            CouiText(
                text = title,
                kind = CouiTextKind.GroupTitle,
                color = colors.summary,
                // GroupTitle 在库内默认水平居中，这里与库内 Group 一样强制起始对齐
                textAlign = TextAlign.Start,
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { heading() }
                    .padding(start = 32.dp, end = 32.dp, top = 8.dp, bottom = if (summary == null) 8.dp else 4.dp),
            )
            if (summary != null) {
                CouiText(
                    text = summary,
                    kind = CouiTextKind.GroupFooter,
                    color = colors.summary,
                    textAlign = TextAlign.Start,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 32.dp, end = 32.dp, bottom = 8.dp),
                )
            }
        }
    }

    /** 分组底部说明：用 COUI Footer 与说明色渲染。 */
    @Composable
    override fun GroupFooter(text: String) {
        CouiFooter(text = text, color = CouiPageDefaults.themeColors().summary)
    }

    /** 行外缩：COUI Item 自带 16dp 行内缩，这里只把整行撑满，不再补左右边距。 */
    @Composable
    override fun RowInset(modifier: Modifier, content: @Composable BoxScope.() -> Unit) {
        // 库的 Item 自带 16dp 行内缩，这里只负责把整行撑满
        Box(modifier = modifier.fillMaxWidth(), content = content)
    }

    /** 单条卡片：调用方 modifier 交给卡片（横向内缩与底色在卡上），内部放一行 [PrefRow]。 */
    @Composable
    override fun Card(
        title: String,
        modifier: Modifier,
        summary: String?,
        onClick: (() -> Unit)?,
        onLongClick: (() -> Unit)?,
        enabled: Boolean,
        trailing: (@Composable () -> Unit)?,
    ) {
        // 单条即整张卡：调用方的 modifier 交给卡片（横向内缩与底色都在卡上），行内不再叠
        CouiCard(modifier = modifier) {
            PrefRow(
                title = title,
                summary = summary,
                onClick = onClick,
                onLongClick = onLongClick,
                enabled = enabled,
                trailing = trailing,
            )
        }
    }

    /** 单条开关卡片：卡片内放 [PrefSwitchRow]，状态与切换回调由调用方持有。 */
    @Composable
    override fun SwitchCard(
        title: String,
        checked: Boolean,
        modifier: Modifier,
        summary: String?,
        enabled: Boolean,
        onCheckedChange: (Boolean) -> Unit,
    ) {
        CouiCard(modifier = modifier) {
            PrefSwitchRow(
                title = title,
                checked = checked,
                summary = summary,
                enabled = enabled,
                onCheckedChange = onCheckedChange,
            )
        }
    }

    /** 文本输入框：委托 COUI 输入框；`readOnly` 与 `textStyle` 不透传，只读角标由调用方处理。 */
    @Composable
    override fun TextField(
        value: String,
        onValueChange: (String) -> Unit,
        modifier: Modifier,
        enabled: Boolean,
        singleLine: Boolean,
        leadingIcon: (@Composable () -> Unit)?,
        label: String?,
        placeholder: String?,
        readOnly: Boolean,
        trailingIcon: (@Composable () -> Unit)?,
        isError: Boolean,
        keyboardOptions: KeyboardOptions,
        textStyle: TextStyle?,
        contentPadding: PaddingValues?,
    ) {
        // readOnly 不转给 CouiTextField：接了会让格子真的进只读态，点按与选中行为随之改变，
        // 而这些格子靠浮层接点击；落盘时机依旧由调用方守着，字体也由库统一决定，textStyle 用不上
        CouiTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = modifier,
            enabled = enabled,
            label = label,
            placeholder = placeholder,
            isError = isError,
            singleLine = singleLine,
            keyboardOptions = keyboardOptions,
            contentPadding = contentPadding,
            leadingIcon = leadingIcon,
            trailingIcon = trailingIcon,
        )
    }

    /** 顶部分段标签：委托 COUI 分段控件，选中索引与选择回调由调用方管理。 */
    @Composable
    override fun Tabs(labels: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier) {
        CouiSegmentedTabs(
            labels = labels,
            selectedIndex = selected,
            onSelect = onSelect,
            modifier = modifier,
        )
    }

    /** 可选中筛选标签：委托 COUI FilterChip 渲染并回传点击，[trailingIcon] 画在标签文字右侧。 */
    @Composable
    override fun FilterChip(
        label: String,
        selected: Boolean,
        onClick: () -> Unit,
        modifier: Modifier,
        enabled: Boolean,
        trailingIcon: ImageVector?,
    ) {
        CouiFilterChip(
            label = label,
            selected = selected,
            onClick = onClick,
            modifier = modifier,
            enabled = enabled,
            trailingIcon = trailingIcon,
        )
    }

    /** 轻量建议标签：委托 COUI Chip，只触发点击不保持选中态。 */
    @Composable
    override fun SuggestionChip(label: String, onClick: () -> Unit, modifier: Modifier, enabled: Boolean) {
        CouiSuggestionChip(label = label, onClick = onClick, modifier = modifier, enabled = enabled)
    }

    /** 页面内容容器：纵向排列子内容并撑满宽度，不额外加内边距。 */
    @Composable
    override fun Container(modifier: Modifier, content: @Composable () -> Unit) {
        Column(modifier = modifier.fillMaxWidth()) { content() }
    }

    /** 页面容器外缩：COUI 页面内容自带边距，这里返回空 Modifier。 */
    override fun containerInset(): Modifier = Modifier

    /** 圆形进度指示器：颜色缺省取 COUI 主题 accent。 */
    @Composable
    override fun Progress(modifier: Modifier, color: Color?) {
        CouiCircularProgressIndicator(
            modifier = modifier,
            color = color ?: CouiTheme.colorScheme.accent,
        )
    }

    /** 分隔线：换成 COUI 分隔线且不设内缩，两端缩进由调用方 modifier 决定。 */
    @Composable
    override fun Divider(modifier: Modifier) {
        // 两端内缩仍由调用点通过 modifier 决定，这里只换成库内分隔线
        CouiDivider(modifier = modifier, startIndent = 0.dp, endIndent = 0.dp)
    }

    /** 开关：轻点与拖动都只回调切换动作，取反由调用方持有。 */
    @Composable
    override fun Switch(checked: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier, enabled: Boolean) {
        CouiSwitch(
            modifier = modifier,
            checked = checked,
            // 轻点与拖动都只上报切换动作，取反由调用方持有
            onCheckedChange = onCheckedChange,
            dark = CouiTheme.isDark,
            enabled = enabled,
            onDragCheckedChange = onCheckedChange,
        )
    }

    /**
     * 底部弹层面板：半屏或全屏展示，关闭/完成按钮只负责收起面板。
     *
     * 全屏时关掉库内滚动并让正文撑满剩余高度自行滚动；半屏时正文交给库滚动。
     */
    @Composable
    override fun Sheet(
        visible: MutableState<Boolean>,
        title: String,
        modifier: Modifier,
        closeLabel: String?,
        doneLabel: String?,
        fullScreen: Boolean,
        showDragHandle: Boolean,
        content: @Composable ColumnScope.() -> Unit,
    ) {
        val dismiss = { visible.value = false }
        CouiBottomSheet(
            modifier = modifier,
            visible = visible,
            // 半屏够排序与筛选这类短表单；全屏面板要整块窗口高度
            sheetHeight = with(LocalConfiguration.current) {
                if (fullScreen) screenHeightDp.dp else screenHeightDp.dp / 2
            },
            // 全屏时不再由面板替正文滚：正文拿整块高度自己滚，否则外层无界高度下正文撑不开
            scrollableContent = !fullScreen,
            nestedScrollEnabled = fullScreen,
            showDragHandle = showDragHandle,
            leadingButton = closeLabel?.let { CouiSheetButton(label = it, onClick = dismiss) },
            titleContent = { CouiText(text = title, kind = CouiTextKind.SheetTitle) },
            trailingButton = doneLabel?.let { CouiSheetButton(label = it, onClick = dismiss) },
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    // 全屏时吃满面板除标题外的剩余高度，正文按权重拿到剩余空间
                    .then(if (fullScreen) Modifier.fillMaxHeight() else Modifier)
                    .pageInset()
                    .padding(bottom = 24.dp)
            ) {
                content()
            }
        }
    }
}