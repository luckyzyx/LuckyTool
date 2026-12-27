package com.luckyzyx.luckytool.ui.compose.components.coui

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.itos.coui.textfield.CouiTextFieldDefaults
import com.itos.coui.textfield.CouiUnderlinedTextFieldColors
import com.itos.coui.textfield.UnderlinedTextField
import com.itos.coui.theme.CouiTheme
import com.luckyzyx.luckytool.ui.compose.components.handlerFor

/**
 * COUI 线的输入框：外观、焦点下划线、顶部小标题、前后图标槽全交给库的 [UnderlinedTextField]。
 *
 * 输入行本身不画卡片背景，底色由所在的弹窗卡片或分组卡片提供；[label] 走库的 `title`（带了标题就换成
 * 更紧凑的 [CouiTextFieldDefaults.titledContentPadding]），行数走库的 `minLines` / `maxLines` 契约
 * ——多行撑高到 [maxLines] 之后在输入区内部滚动。
 *
 * 注意：
 * - 清除键固定关掉：包名、Activity 这类格子要靠浮层接点击，输入框本身仍可聚焦，多出一个点不动的清除位只会误导。
 * - 库没有整体 isError 角色（只有 `counterIsError`），所以错误态复用它表达错误时那段红（`errorCounter`），
 *   正文、小标题与底部下划线一起变红。
 */
@Composable
internal fun CouiTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    label: String? = null,
    placeholder: String? = null,
    isError: Boolean = false,
    singleLine: Boolean = true,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    interactionSource: MutableInteractionSource? = null,
    autoFocus: Boolean = false,
    contentPadding: PaddingValues? = null,
) {
    UnderlinedTextField(
        modifier = modifier,
        value = value,
        onValueChange = onValueChange,
        enabled = enabled,
        readOnly = readOnly,
        autoFocus = autoFocus,
        clearable = false,
        minLines = 1,
        maxLines = if (singleLine) 1 else maxLines,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        interactionSource = interactionSource,
        dark = CouiTheme.isDark,
        colors = underlinedFieldColors(isError),
        contentPadding = contentPadding,
        title = label,
        placeholder = placeholder,
        leading = leadingIcon,
        trailing = trailingIcon,
    )
}

/**
 * 同一外观的宿主状态重载：编辑事务、选区、光标与撤销栈由 [state] 持有，组件不复制文本。
 *
 * 库的这条重载只收单个键盘动作（`onKeyboardAction`），这里按 [keyboardOptions] 的 imeAction 从
 * [keyboardActions] 里取，语义与值回调重载保持一致。
 */
@Composable
internal fun CouiTextField(
    state: TextFieldState,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    label: String? = null,
    placeholder: String? = null,
    isError: Boolean = false,
    singleLine: Boolean = false,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    autoFocus: Boolean = false,
) {
    UnderlinedTextField(
        modifier = modifier,
        state = state,
        enabled = enabled,
        readOnly = readOnly,
        autoFocus = autoFocus,
        clearable = false,
        minLines = 1,
        maxLines = if (singleLine) 1 else maxLines,
        keyboardOptions = keyboardOptions,
        onKeyboardAction = keyboardActions.handlerFor(keyboardOptions.imeAction),
        dark = CouiTheme.isDark,
        colors = underlinedFieldColors(isError),
        title = label,
        placeholder = placeholder,
    )
}

/** 输入行配色：错误态取库里表达错误计数的那段红（`errorCounter`），同时染正文、小标题与底部下划线。 */
@Composable
private fun underlinedFieldColors(isError: Boolean): CouiUnderlinedTextFieldColors {
    val base = CouiTextFieldDefaults.underlinedColors(CouiTheme.isDark)
    if (!isError) return base
    return base.copy(
        text = base.errorCounter,
        indicator = base.errorCounter,
        focusedIndicator = base.errorCounter,
    )
}