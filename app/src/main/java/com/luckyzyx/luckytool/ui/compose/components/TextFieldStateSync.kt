package com.luckyzyx.luckytool.ui.compose.components

import androidx.compose.foundation.text.KeyboardActionScope
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.text.input.ImeAction
import kotlinx.coroutines.flow.filter

/**
 * 把「外部持有的文本 + 回调」接成 [TextFieldState]。
 *
 * state 版输入框自己持有文本、光标与撤销栈，外部值只是它的投影：外部值变了（恢复默认、程序改写、换了数据）
 * 才把文本推回输入层，用户输入则经 [onValueChange] 回报。
 *
 * 两个方向都先比文本再动手：外部值与输入层相同就不推，输入层文本与外部值相同就不回报；
 * 否则「用户输入 → 回调 → 外部重组写回」会在每次重组时把光标挪到行尾。
 */
@Composable
internal fun rememberSyncedTextFieldState(
    value: String,
    onValueChange: (String) -> Unit,
): TextFieldState {
    val state = rememberTextFieldState(value)
    val currentValue = rememberUpdatedState(value)
    val currentOnValueChange = rememberUpdatedState(onValueChange)
    // 输入层 → 外部：只在文本真的跟外部值不同才回报，断掉回写环
    LaunchedEffect(state) {
        snapshotFlow { state.text.toString() }
            .filter { it != currentValue.value }
            .collect { currentOnValueChange.value(it) }
    }
    // 外部 → 输入层：外部值被程序改写时把文本推回去，光标落到末尾（与「重新打开编辑」时一致）
    LaunchedEffect(state, value) {
        if (state.text.toString() != value) state.setTextAndPlaceCursorAtEnd(value)
    }
    return state
}

/**
 * 单行 / 多行输入框的行数限制。
 *
 * state 版把 singleLine / minLines / maxLines 合并成一个 [TextFieldLineLimits]：单行忽略换行并横向滚动，
 * 多行按 [minLines] 撑高、到 [maxLines] 后纵向滚动。
 */
internal fun lineLimitsFor(
    singleLine: Boolean,
    maxLines: Int,
    minLines: Int = 1,
): TextFieldLineLimits = if (singleLine) {
    TextFieldLineLimits.SingleLine
} else {
    TextFieldLineLimits.MultiLine(
        minHeightInLines = minLines.coerceAtLeast(1),
        maxHeightInLines = maxLines.coerceAtLeast(minLines.coerceAtLeast(1)),
    )
}

/**
 * 把 [KeyboardActions] 接成 state 版输入框的 [imeAction] 动作回调。
 *
 * state 版只回调「按了动作键」这一件事、不带具体动作，所以取 [KeyboardActions] 里与 [imeAction] 同名的那一个；
 * 没有对应回调时返回 null，让输入框走默认行为（Next / Previous 移焦、Done 收键盘），
 * 而不是装一个把一切都吞掉的回调。
 */
internal fun KeyboardActions.handlerFor(imeAction: ImeAction): KeyboardActionHandler? {
    val action = when (imeAction) {
        ImeAction.Done -> onDone
        ImeAction.Go -> onGo
        ImeAction.Next -> onNext
        ImeAction.Previous -> onPrevious
        ImeAction.Search -> onSearch
        ImeAction.Send -> onSend
        else -> null
    } ?: return null
    return KeyboardActionHandler { action.invoke(EmptyKeyboardActionScope) }
}

/** [KeyboardActions] 的回调可以调 defaultKeyboardAction 走默认实现；这条线不提供默认实现，调用即空操作。 */
private object EmptyKeyboardActionScope : KeyboardActionScope {
    /** 不执行任何默认动作：state 版输入框不接管 Next / Done 等默认行为，回调里调用它等同空操作。 */
    override fun defaultKeyboardAction(imeAction: ImeAction) = Unit
}