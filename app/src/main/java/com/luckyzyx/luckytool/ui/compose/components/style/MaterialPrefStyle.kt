package com.luckyzyx.luckytool.ui.compose.components.style

import com.luckyzyx.luckytool.ui.compose.components.IconBadgeColors
import com.luckyzyx.luckytool.ui.compose.components.NoteTone

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.TextStyle
import androidx.compose.animation.animateColorAsState
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Switch as MaterialSwitch
import androidx.compose.material3.Slider
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.material3.LocalContentColor
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.luckyzyx.luckytool.ui.compose.components.AppItem
import com.luckyzyx.luckytool.ui.compose.components.PrefCardEntry
import com.luckyzyx.luckytool.ui.compose.components.PageInset
import com.luckyzyx.luckytool.ui.compose.components.PrefCardRow
import com.luckyzyx.luckytool.ui.compose.components.PrefRow
import com.luckyzyx.luckytool.ui.compose.components.PrefStyle
import com.luckyzyx.luckytool.ui.compose.components.PrefSwitchRow
import com.luckyzyx.luckytool.ui.compose.components.material.MaterialItemContainer
import com.luckyzyx.luckytool.ui.compose.components.material.MaterialPreferenceGroup
import com.luckyzyx.luckytool.ui.compose.components.pageInset
import com.luckyzyx.luckytool.ui.compose.components.snapToStep
import kotlin.math.roundToInt

/**
 * Material 3 线的设置区块实现：Segmented* 原语与 MaterialTheme 的排版 / 配色。
 *
 * material 列表行不带水平 contentPadding，所以 [RowInset] 在这里补 16dp；分组是
 * [MaterialPreferenceGroup]（内部就是 MaterialGroup 的分段圆角）+ 自己画的标题与 footer。
 */
internal object MaterialPrefStyle : PrefStyle {

    /**
     * 分类标题、说明与底部说明相对卡片边缘再多缩进的一档行内缩。
     *
     * COUI 线把这三处文字放在 32dp（[PageInset] 的 16dp 卡边 + 16dp 行内缩），与卡片里行的
     * 文字起点齐平；material 线同样按这个位置对齐，不再贴着卡片边缘。
     */
    private val CategoryTextRowInset = 16.dp

    /**
     * 分组标题排版：与 COUI 的 GroupTitle 一致（12sp、Medium），并去掉 M3 标签样式自带的 0.5sp 字距。
     *
     * 行高沿用 labelMedium 的 16sp，标题行总高因此是 16 + 8 + 8 = 32dp，与 COUI 那条
     * 8dp 竖padding + 16dp 最小高的标题行等高，分组上下的留白节奏不会因为换字号而变。
     */
    @Composable
    private fun categoryTitleStyle(): TextStyle =
        MaterialTheme.typography.labelMedium.copy(letterSpacing = 0.sp)

    /** 分组说明与底部说明排版：与 COUI 的 GroupFooter 一致（12sp、Regular，无字距）。 */
    @Composable
    private fun groupBodyStyle(): TextStyle =
        MaterialTheme.typography.bodySmall.copy(letterSpacing = 0.sp)

    /** 行标题：使用 Material 默认文本样式，按调用方限制行数与溢出。 */
    @Composable
    override fun Title(text: String, enabled: Boolean, maxLines: Int, overflow: TextOverflow) {
        Text(text, maxLines = maxLines, overflow = overflow)
    }

    /** 行说明：用 Material 默认文本样式，具体颜色与字号由所在行控件决定。 */
    @Composable
    override fun Summary(text: String, enabled: Boolean, maxLines: Int, overflow: TextOverflow) {
        Text(text, maxLines = maxLines, overflow = overflow)
    }

    /** 行右侧当前值：bodyMedium 配主题主色。 */
    @Composable
    override fun Value(text: String, enabled: Boolean) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.primary,
        )
    }

    /** 可点击行的尾部箭头：自动镜像的向右箭头，用次要内容色。 */
    @Composable
    override fun Chevron() {
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    /** Material 的行图标只使用自身的矢量资源和默认尺寸。 */
    @Composable
    override fun Icon(icon: ImageVector, @DrawableRes couiIcon: Int?, isLeading: Boolean) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurface,
        )
    }

    /** 说明/错误提示：Summary 用次要内容色，Error 用主题 error 色；对齐缺省起始。 */
    @Composable
    override fun Note(text: String, modifier: Modifier, textAlign: TextAlign?, tone: NoteTone) {
        Text(
            text = text,
            modifier = modifier,
            style = MaterialTheme.typography.bodyMedium,
            color = when (tone) {
                NoteTone.Summary -> MaterialTheme.colorScheme.onSurfaceVariant
                NoteTone.Error -> MaterialTheme.colorScheme.error
            },
            textAlign = textAlign ?: TextAlign.Start,
        )
    }

    /** 等宽文本：bodyMedium 换成等宽字体，用于展示需要对齐的字符串。 */
    @Composable
    override fun MonoText(text: String, modifier: Modifier) {
        Text(
            text = text,
            modifier = modifier,
            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
        )
    }

    /** 单选/复选指示器：图形本身不吃点击，整行点击由所在行接管。 */
    @Composable
    override fun ChoiceIndicator(radio: Boolean, checked: Boolean, enabled: Boolean) {
        // 指示图形自己不吃点击：整行的点击由所在行给，避免两个手势互相抢
        if (radio) {
            RadioButton(selected = checked, onClick = null, enabled = enabled)
        } else {
            Checkbox(checked = checked, onCheckedChange = null, enabled = enabled)
        }
    }

    /**
     * 滑条设置行：卡片内标题与当前值一行，说明与滑条在下方。
     *
     * 拖动中只更新滑条状态，外部值变化靠 [LaunchedEffect] 同步；松手时吸附到步进并只提交一次。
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
        val sliderState = rememberSliderState(
            value = value.toFloat(),
            steps = steps,
            trackRange = min.toFloat()..max.toFloat(),
        )
        // 外部值变化时同步；拖动期间 value 不变，因此不会覆盖用户手势
        LaunchedEffect(value) { sliderState.value = value.toFloat() }
        Box(modifier = modifier.fillMaxWidth()) {
            MaterialItemContainer(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(title, style = MaterialTheme.typography.titleMedium)
                        Text(
                            label(sliderState.value.roundToInt()),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    summary?.let {
                        Text(
                            it,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Slider(
                        state = sliderState,
                        onValueChange = { sliderState.value = it },
                        onValueChangeFinished = {
                            val stepped = snapToStep(sliderState.value, min, max, step)
                            sliderState.value = stepped.toFloat()
                            onCommit(stepped)
                        },
                        enabled = enabled,
                    )
                }
            }
        }
    }

    /** 主操作按钮：委托 M3 Button。 */
    @Composable
    override fun Button(text: String, onClick: () -> Unit, modifier: Modifier, enabled: Boolean) {
        Button(onClick = onClick, modifier = modifier, enabled = enabled) { Text(text) }
    }

    /** 次级文本按钮：委托 M3 TextButton。 */
    @Composable
    override fun TextButton(text: String, onClick: () -> Unit, modifier: Modifier, enabled: Boolean) {
        TextButton(onClick = onClick, modifier = modifier, enabled = enabled) { Text(text) }
    }

    /** 图标按钮：danger 用 error 色否则次要色；优先矢量图标，painter 作为后备。 */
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
        val tint = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
        IconButton(onClick = onClick, modifier = modifier, enabled = enabled) {
            // 本线优先矢量图标：painter 那一份是给另一条线准备的自有图标集
            if (icon != null) {
                Icon(imageVector = icon, contentDescription = contentDescription, tint = tint)
            } else if (painter != null) {
                Icon(painter = painter, contentDescription = contentDescription, tint = tint)
            }
        }
    }

    /** 设置分组：可选标题/说明走 [CategoryHeader]，条目放进 [MaterialPreferenceGroup]，底部可选 footer。 */
    @Composable
    override fun Section(
        rows: List<PrefCardRow>,
        modifier: Modifier,
        title: String?,
        summary: String?,
        footer: String?,
    ) {
        Column(modifier = modifier) {
            if (!title.isNullOrEmpty()) CategoryHeader(title = title, summary = summary, materialInset = PageInset)
            MaterialPreferenceGroup(
                entries = rows.map { PrefCardEntry(key = it.key, visible = it.visible, content = it.content) },
                modifier = Modifier.pageInset(),
            )
            if (!footer.isNullOrEmpty()) GroupFooter(footer)
        }
    }

    /** 分组标题：12sp Medium 与次要色，说明紧随其后；左右缩进为 materialInset 再叠 [CategoryTextRowInset]。 */
    @Composable
    override fun CategoryHeader(title: String, summary: String?, materialInset: Dp) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = title,
                style = categoryTitleStyle(),
                // COUI 线标题取说明色（GroupTitle 用 colors.summary），这里同样用 onSurfaceVariant
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { heading() }
                    .padding(horizontal = materialInset + CategoryTextRowInset)
                    .padding(top = 8.dp, bottom = if (summary == null) 8.dp else 4.dp),
            )
            if (summary != null) {
                Text(
                    text = summary,
                    style = groupBodyStyle(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = materialInset + CategoryTextRowInset)
                        .padding(bottom = 8.dp),
                )
            }
        }
    }

    /** 分组底部说明：12sp 次要色，缩进与分类标题对齐，上下留 4/8dp。 */
    @Composable
    override fun GroupFooter(text: String) {
        Text(
            text = text,
            style = groupBodyStyle(),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth()
                .padding(horizontal = PageInset + CategoryTextRowInset)
                .padding(top = 4.dp, bottom = 8.dp),
        )
    }

    /** 行外缩：material 列表行不自带水平内边距，这里补 16dp 并撑满宽度。 */
    @Composable
    override fun RowInset(modifier: Modifier, content: @Composable BoxScope.() -> Unit) {
        // material 列表行不自带水平内缩，分组之外的槽位必须自己补
        Box(
            modifier = modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            content = content,
        )
    }

    /** 单条卡片：放进单条目的 [AppItem] 容器并渲染一行 [PrefRow]。 */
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
        AppItem(index = 0, count = 1) {
            PrefRow(
                title = title,
                modifier = modifier,
                summary = summary,
                onClick = onClick,
                onLongClick = onLongClick,
                enabled = enabled,
                trailing = trailing,
            )
        }
    }

    /** 单条开关卡片：单条目 [AppItem] 容器内渲染 [PrefSwitchRow]。 */
    @Composable
    override fun SwitchCard(
        title: String,
        checked: Boolean,
        modifier: Modifier,
        summary: String?,
        enabled: Boolean,
        onCheckedChange: (Boolean) -> Unit,
    ) {
        AppItem(index = 0, count = 1) {
            PrefSwitchRow(
                title = title,
                checked = checked,
                modifier = modifier,
                summary = summary,
                enabled = enabled,
                onCheckedChange = onCheckedChange,
            )
        }
    }

    /** 文本输入框：委托 M3 OutlinedTextField，enabled/readOnly/报错/图标等参数原样透传。 */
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
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            enabled = enabled,
            singleLine = singleLine,
            label = label?.let { { Text(it) } },
            placeholder = placeholder?.let { { Text(it) } },
            leadingIcon = leadingIcon,
            trailingIcon = trailingIcon,
            isError = isError,
            readOnly = readOnly,
            keyboardOptions = keyboardOptions,
            textStyle = textStyle ?: LocalTextStyle.current,
            modifier = modifier,
        )
    }

    /** 高亮容器底色：active 时过渡到 primaryContainer，否则透明。 */
    @Composable
    override fun highlightContainer(active: Boolean): Color {
        val target = if (active) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
        return animateColorAsState(target, label = "prefHighlight").value
    }

    /** 图标徽标配色：material 线忽略 colorful，固定用 secondaryContainer/onSecondaryContainer。 */
    @Composable
    override fun iconBadgeColors(colorful: Boolean, color: Color?): IconBadgeColors {
        // 多彩徽标只在 COUI 线出现，material 线忽略 colorful，底色与前景都取主题色的容器色对
        return IconBadgeColors(
            container = MaterialTheme.colorScheme.secondaryContainer,
            content = MaterialTheme.colorScheme.onSecondaryContainer,
        )
    }

    /** 顶部分段标签：SecondaryTabRow 配下划线指示器，选中索引由调用方管理。 */
    @Composable
    override fun Tabs(labels: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier) {
        SecondaryTabRow(
            selected,
            modifier,
            TabRowDefaults.primaryContainerColor,
            TabRowDefaults.primaryContentColor,
            @Composable {
                TabRowDefaults.SecondaryIndicator(Modifier.tabIndicatorOffset(selected))
            },
            @Composable { HorizontalDivider() },
            {
                labels.forEachIndexed { index, label ->
                    Tab(
                        selected = selected == index,
                        onClick = { onSelect(index) },
                        text = { Text(label) },
                    )
                }
            },
        )
    }

    /** 可选中筛选标签：委托 M3 FilterChip，[trailingIcon] 用芯片的尾随图标槽显示。 */
    @Composable
    override fun FilterChip(
        label: String,
        selected: Boolean,
        onClick: () -> Unit,
        modifier: Modifier,
        enabled: Boolean,
        trailingIcon: ImageVector?,
    ) {
        val icon: (@Composable () -> Unit)? = trailingIcon?.let { vector ->
            {
                Icon(
                    imageVector = vector,
                    contentDescription = null,
                    modifier = Modifier.size(FilterChipDefaults.IconSize),
                )
            }
        }
        FilterChip(
            selected = selected,
            onClick = onClick,
            label = { Text(label) },
            modifier = modifier,
            enabled = enabled,
            trailingIcon = icon,
        )
    }

    /** 轻量建议标签：委托 M3 SuggestionChip，标签固定单行 labelMedium。 */
    @Composable
    override fun SuggestionChip(label: String, onClick: () -> Unit, modifier: Modifier, enabled: Boolean) {
        SuggestionChip(
            onClick = onClick,
            enabled = enabled,
            label = {
                Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1)
            },
            modifier = modifier,
        )
    }

    /** 页面内容容器：套 [MaterialItemContainer]，保留 material 卡片的容器外观。 */
    @Composable
    override fun Container(modifier: Modifier, content: @Composable () -> Unit) {
        MaterialItemContainer(modifier = modifier) { content() }
    }

    /** 页面容器外缩：material 线由 [PageInset] 提供统一页边距。 */
    override fun containerInset(): Modifier = Modifier.pageInset()

    /** 圆形进度指示器：颜色缺省取当前内容色。 */
    @Composable
    override fun Progress(modifier: Modifier, color: Color?) {
        CircularProgressIndicator(
            modifier = modifier,
            color = color ?: LocalContentColor.current,
        )
    }

    /** 分隔线：委托 M3 HorizontalDivider，内缩由调用方 modifier 控制。 */
    @Composable
    override fun Divider(modifier: Modifier) {
        HorizontalDivider(modifier = modifier)
    }

    /** 开关：委托 M3 Switch，状态与切换回调由调用方持有。 */
    @Composable
    override fun Switch(checked: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier, enabled: Boolean) {
        MaterialSwitch(checked = checked, onCheckedChange = onCheckedChange, modifier = modifier, enabled = enabled)
    }

    /**
     * 底部弹层：可见时用 ModalBottomSheet 展示标题与内容。
     *
     * 全屏时跳过半屏停靠点并撑满高度，正文自行滚动。
     */
    @OptIn(ExperimentalMaterial3Api::class)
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
        if (!visible.value) return
        // 跳过半屏停靠点：打开就是整块展开，不会先停在半屏等用户往上拖
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = fullScreen)
        ModalBottomSheet(
            onDismissRequest = { visible.value = false },
            modifier = modifier,
            sheetState = sheetState,
            dragHandle = if (showDragHandle) { { BottomSheetDefaults.DragHandle() } } else null,
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    // 全屏时撑满窗口锚点，剩下的高度按权重分给正文，滚动交给正文
                    .then(if (fullScreen) Modifier.fillMaxHeight() else Modifier)
                    .pageInset()
                    .padding(bottom = 24.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = title,
                        modifier = Modifier.weight(1f).semantics { heading() },
                        style = MaterialTheme.typography.titleMedium,
                    )
                    // 隐藏拖拽条时，保留一个能直接点击和被读屏识别的关闭入口。
                    if (!showDragHandle && closeLabel != null) {
                        IconButton(onClick = { visible.value = false }) {
                            Icon(imageVector = Icons.Rounded.Close, contentDescription = closeLabel)
                        }
                    }
                }
                content()
            }
        }
    }
}