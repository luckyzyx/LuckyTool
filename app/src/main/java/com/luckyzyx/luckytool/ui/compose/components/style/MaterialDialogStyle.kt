package com.luckyzyx.luckytool.ui.compose.components.style

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.luckyzyx.luckytool.ui.compose.components.DialogStyle
import com.luckyzyx.luckytool.ui.compose.components.MenuAnchor
import com.luckyzyx.luckytool.ui.compose.components.dialogBodyMaxHeight
import com.luckyzyx.luckytool.ui.compose.components.trackMenuPress

/** material 弹窗：正文是普通文字时自带滚动与高度上限，操作按钮固定在卡片底部 */
internal object MaterialDialogStyle : DialogStyle {

    /**
     * 弹出 Material 确认弹窗：正文在 `bodyScrollable` 时套高度上限并自行滚动，按钮固定在卡片底部。
     *
     * `dismissible = false` 时同时禁用返回键与点击外部关闭；没有确认文案时确认槽留空不绘制。
     */
    @Composable
    override fun Alert(
        onDismissRequest: () -> Unit,
        confirmLabel: String?,
        onConfirm: (() -> Unit)?,
        modifier: Modifier,
        title: String?,
        message: String?,
        secondaryLabel: String?,
        onSecondary: (() -> Unit)?,
        confirmEnabled: Boolean,
        secondaryEnabled: Boolean,
        dismissible: Boolean,
        bodyScrollable: Boolean,
        confirmAnchor: MenuAnchor?,
        childDialogs: (@Composable () -> Unit)?,
        content: (@Composable ColumnScope.() -> Unit)?,
    ) {
        val body: (@Composable () -> Unit)? = if (message == null && content == null) {
            null
        } else {
            {
                Column(
                    if (bodyScrollable) {
                        // 横屏/分屏窗口变矮时正文自己滚动，按钮行不会被顶出屏幕
                        Modifier
                            .fillMaxWidth()
                            .heightIn(max = dialogBodyMaxHeight(chrome = 160.dp))
                            .verticalScroll(rememberScrollState())
                    } else {
                        // 正文自带滚动：再套一层会内外同向抢手势
                        Modifier.fillMaxWidth()
                    },
                ) {
                    if (message != null) Text(message)
                    content?.invoke(this)
                }
            }
        }
        AlertDialog(
            onDismissRequest = onDismissRequest,
            modifier = modifier,
            properties = DialogProperties(
                dismissOnBackPress = dismissible,
                dismissOnClickOutside = dismissible,
            ),
            title = title?.let { { Text(it) } },
            text = body,
            // 没有确认位时给空槽：AlertDialog 的按钮槽不可省，留空即不画
            confirmButton = confirmLabel?.let { label ->
                {
                    TextButton(
                        onClick = {
                            // 有菜单要按点击位置展开时经锚点转交点击；没有锚点时保持原样
                            if (confirmAnchor != null) {
                                confirmAnchor.open { onConfirm?.invoke() }
                            } else {
                                onConfirm?.invoke()
                            }
                        },
                        modifier = if (confirmAnchor != null) Modifier.trackMenuPress(confirmAnchor) else Modifier,
                        enabled = confirmEnabled,
                    ) {
                        Text(label)
                    }
                }
            } ?: {},
            dismissButton = secondaryLabel?.let { label ->
                {
                    FilledTonalButton(onClick = onSecondary ?: onDismissRequest, enabled = secondaryEnabled) {
                        Text(label)
                    }
                }
            },
        )
        childDialogs?.invoke()
    }

    /** 加载中弹窗：不可取消，正文展示转圈与居中说明文字。 */
    @Composable
    override fun Busy(title: String, modifier: Modifier, message: String) {
        AlertDialog(
            onDismissRequest = {},
            modifier = modifier,
            properties = DialogProperties(
                dismissOnBackPress = false,
                dismissOnClickOutside = false,
            ),
            title = { Text(title) },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    CircularProgressIndicator()
                    Text(
                        text = message,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp),
                    )
                }
            },
            confirmButton = {},
        )
    }

    /** 弹窗正文：普通 Material 文本，四周留 20dp 空白。 */
    @Composable
    override fun BodyText(text: String, modifier: Modifier) {
        Text(text = text, modifier = modifier.padding(20.dp))
    }

    /**
     * 输入弹窗：长说明放进限高可滚动区域，输入框固定在下方不被挤出弹窗。
     *
     * `maxLines == 1` 时输入框按单行渲染，否则允许换行。
     */
    @Composable
    override fun Input(
        title: String,
        value: String,
        onValueChange: (String) -> Unit,
        onDismissRequest: () -> Unit,
        confirmLabel: String,
        onConfirm: () -> Unit,
        modifier: Modifier,
        message: String?,
        hint: String?,
        clearContentDescription: String?,
        dismissLabel: String?,
        keyboardType: KeyboardType,
        maxLines: Int,
    ) {
        AlertDialog(
            onDismissRequest = onDismissRequest,
            modifier = modifier,
            title = { Text(title) },
            text = {
                Column {
                    // 长说明放进「可滚动 + 只吃剩余高度」区域，先测量输入框，
                    // 避免说明把输入框挤出对话框
                    message?.takeIf { it.isNotEmpty() }?.let {
                        Box(
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .fillMaxWidth()
                                .heightIn(max = dialogBodyMaxHeight(chrome = 200.dp))
                                .verticalScroll(rememberScrollState()),
                        ) {
                            Text(
                                it,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    OutlinedTextField(
                        value = value,
                        onValueChange = onValueChange,
                        placeholder = hint?.let { { Text(it) } },
                        singleLine = maxLines == 1,
                        maxLines = maxLines,
                        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = onConfirm) { Text(confirmLabel) }
            },
            dismissButton = dismissLabel?.let { label ->
                {
                    FilledTonalButton(onClick = onDismissRequest) { Text(label) }
                }
            },
        )
    }
}