package com.luckyzyx.luckytool.ui.compose.components

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import com.luckyzyx.luckytool.ui.compose.components.style.CouiDialogStyle
import com.luckyzyx.luckytool.ui.compose.components.style.MaterialDialogStyle
import com.luckyzyx.luckytool.ui.theme.LocalUiMode
import com.luckyzyx.luckytool.ui.theme.UiMode

/**
 * 弹窗外壳的版式接口：一切「标题 + 正文 + 操作按钮」的对话框都从这里出，页面与业务组件不判外观线。
 *
 * 与 PrefStyle（设置区块的行与卡片）、UiStyle（页面骨架与列表外壳）分工不重叠。
 * 新增外观样式 = 新写一个实现对象 + 在 currentDialogStyle() 里接一条分支（穷尽 when 会强制补上），
 * 调用点的参数与写法都不需要改。
 */
internal interface DialogStyle {

    /**
     * 确认类弹窗：标题、正文（一段文字和/或自定义内容）与最多两个操作。
     *
     * content 与 message 可以同时给，自定义内容排在正文之后。[bodyScrollable] 为 false 时不加
     * 「上限高度 + 纵向滚动」这一层：正文自带滚动（惰性列表、自定义滚动区）时必须关掉，
     * 否则内外同向滚动会抢手势、滚不到底。
     *
     * secondaryLabel 是次级操作（取消、忽略、查看明细这类）。它落在取消位而不是中性位：COUI 的
     * 中性位按警示色渲染，与「点它只是关掉」的语义不符；只有一个次级按钮时也不会被染成警示色。
     *
     * dismissible 为 false 时返回键与点击外部都不关闭，只能按按钮离开（启动阻塞门这类）。
     *
     * [confirmLabel] 和 [secondaryLabel] 至少提供一个。只有取消按钮时，COUI 将次按钮放入
     * 库要求的确认位，Material 直接使用取消位。
     * [confirmEnabled] / [secondaryEnabled] 分别管两个操作位的可用态（例如加载中禁用）。
     *
     * [confirmAnchor] 非空时把确认按钮变成菜单触点：点击时记录触点，供不画触发器的菜单按点击位置
     * 展开；不传时菜单没有触点，退回默认位置。
     * [childDialogs] 声明在当前卡片上继续打开的弹窗，COUI 为它们单独录制卡片背景。
     */
    @Composable
    fun Alert(
        onDismissRequest: () -> Unit,
        confirmLabel: String? = null,
        onConfirm: (() -> Unit)? = null,
        modifier: Modifier = Modifier,
        title: String? = null,
        message: String? = null,
        secondaryLabel: String? = null,
        onSecondary: (() -> Unit)? = null,
        confirmEnabled: Boolean = true,
        secondaryEnabled: Boolean = true,
        dismissible: Boolean = true,
        bodyScrollable: Boolean = true,
        confirmAnchor: MenuAnchor? = null,
        childDialogs: (@Composable () -> Unit)? = null,
        content: (@Composable ColumnScope.() -> Unit)? = null,
    )

    /**
     * 忙碌弹窗：只有转圈与一行进度说明，没有可点动作、也不能关掉。
     *
     * [message] 是当前进度文字，为空时只画转圈。
     */
    @Composable
    fun Busy(title: String, modifier: Modifier = Modifier, message: String = "")

    /**
     * 弹窗正文里的一段文字。
     *
     * 只有两条线的正文文字角色不同、又需要调用方自己带手势（长按解锁）时才用它；
     * 普通正文交给 [Alert] 的 message 槽。
     */
    @Composable
    fun BodyText(text: String, modifier: Modifier)

    /**
     * 单值输入弹窗：值、占位、校验与落盘时机仍由调用方持有。
     *
     * [maxLines] > 1 时两条线都换成可换行的多行输入框；COUI 库自带的输入弹窗只有单行，
     * 多行由通用弹窗外壳承载，因此多行下没有清空键。
     * [clearContentDescription] 是 COUI 线单行输入框清空键的无障碍描述，material 线与多行用不上；
     * 省略时用通用的「清除」，不需要每处调用都传。
     */
    @Composable
    fun Input(
        title: String,
        value: String,
        onValueChange: (String) -> Unit,
        onDismissRequest: () -> Unit,
        confirmLabel: String,
        onConfirm: () -> Unit,
        modifier: Modifier = Modifier,
        message: String? = null,
        hint: String? = null,
        clearContentDescription: String? = null,
        dismissLabel: String? = null,
        keyboardType: KeyboardType = KeyboardType.Text,
        maxLines: Int = 1,
    )
}

/** 当前外观线对应的弹窗版式 */
@Composable
internal fun currentDialogStyle(): DialogStyle = when (LocalUiMode.current) {
    UiMode.Coui -> CouiDialogStyle
    UiMode.Material -> MaterialDialogStyle
}