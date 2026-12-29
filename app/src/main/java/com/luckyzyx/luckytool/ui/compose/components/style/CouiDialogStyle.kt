package com.luckyzyx.luckytool.ui.compose.components.style

import android.view.WindowManager
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider
import com.itos.coui.button.CouiButtonDefaults
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.dialog.CouiDialogActionStyle
import com.itos.coui.dialog.CouiDialogDefaults
import com.itos.coui.dialog.CouiDialogPlacement
import com.itos.coui.dialog.InputDialog as CouiInputDialog
import com.itos.coui.menu.rememberCouiWindowBackdrop
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text as CouiText
import com.itos.coui.theme.CouiTheme
import com.luckyzyx.luckytool.R
import com.luckyzyx.luckytool.ui.compose.components.DialogStyle
import com.luckyzyx.luckytool.ui.compose.components.LocalDialogPresentation
import com.luckyzyx.luckytool.ui.compose.components.MenuAnchor
import com.luckyzyx.luckytool.ui.compose.components.coui.CouiAlertDialog
import com.luckyzyx.luckytool.ui.compose.components.coui.CouiProgressDialog
import com.luckyzyx.luckytool.ui.compose.components.coui.CouiTextField
import com.luckyzyx.luckytool.ui.compose.components.rememberSyncedTextFieldState

/** COUI 弹窗：按钮行由库按自身规范绘制，主操作是 Primary 样式 */
internal object CouiDialogStyle : DialogStyle {

    /**
     * 弹出 COUI 确认弹窗：主操作走 Primary 动作，次级操作走默认动作样式。
     *
     * 只有取消时仍使用标准次按钮，`dismissible = false` 时吞掉返回键与外部点击。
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
        val confirmClick = onConfirm ?: onDismissRequest
        val confirmAction = confirmLabel?.let { label ->
            CouiDialogAction(
                text = label,
                // 有菜单要按点击位置展开时经锚点转交点击：先把这次触点复制成菜单锚点再执行原动作
                onClick = if (confirmAnchor != null) {
                    { confirmAnchor.open(confirmClick) }
                } else {
                    confirmClick
                },
                enabled = confirmEnabled,
                style = CouiDialogActionStyle.Primary,
                colors = CouiDialogDefaults.primaryActionColors(CouiTheme.colorScheme.accent),
            )
        }
        val dismissAction = secondaryLabel?.let { label ->
            secondaryAction(label, onSecondary ?: onDismissRequest, secondaryEnabled)
        }
        // 动作列表只有取消按钮，借用库必填的确认位，仍保留次按钮的颜色和回调。
        val requiredConfirmAction = confirmAction ?: requireNotNull(dismissAction)
        CouiAlertDialog(
            // 库只在返回键/点击外部时回调 onDismissRequest，空实现即等于不可取消
            onDismissRequest = { if (dismissible) onDismissRequest() },
            modifier = modifier,
            title = title,
            message = message,
            confirmAction = requiredConfirmAction,
            dismissAction = if (confirmAction == null) null else dismissAction,
            menuAnchor = confirmAnchor,
            childDialogs = childDialogs,
            // 库的 content 槽不给任何留白：有标题或说明时正文跟在它们下面，与 24dp 的文字列对齐；
            // 只有自定义正文时它就是整张卡片的正文，横向贴到按钮行外沿（16dp），上下补上卡片的正文留白，
            // 否则内容会贴着卡片顶边、宽度又比按钮行窄一圈（material 的 text 槽自带 24dp）
            content = if (content == null) {
                {}
            } else {
                {
                    val standalone = title.isNullOrEmpty() && message.isNullOrEmpty()
                    Column(
                        Modifier.padding(
                            start = if (standalone) CouiDialogDefaults.buttonEdgePadding else CouiDialogDefaults.contentPadding,
                            top = if (standalone) CouiDialogDefaults.messageTopWithoutTitle else 0.dp,
                            end = if (standalone) CouiDialogDefaults.buttonEdgePadding else CouiDialogDefaults.contentPadding,
                            bottom = if (standalone) CouiDialogDefaults.messageBottom else 0.dp,
                        )
                    ) {
                        content()
                    }
                }
            },
        )
    }

    /** 加载中弹窗：转圈与说明文字由 COUI 进度弹窗绘制，不提供关闭入口。 */
    @Composable
    override fun Busy(title: String, modifier: Modifier, message: String) {
        CouiProgressDialog(title = title, modifier = modifier, message = message)
    }

    /** 弹窗正文：按 COUI 搜索正文样式渲染，上下各留 16dp 空白。 */
    @Composable
    override fun BodyText(text: String, modifier: Modifier) {
        CouiText(
            modifier = modifier.padding(vertical = 16.dp),
            text = text,
            kind = CouiTextKind.Search,
            color = CouiTheme.colorScheme.onSurface,
        )
    }

    /**
     * 输入弹窗：单行走 COUI 自带的输入弹窗，多行改走 [MultilineInputDialog] 以支持换行输入。
     *
     * 单行时 `clearContentDescription` 必须非空，缺省退回通用「清除」文案。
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
        if (maxLines > 1) {
            MultilineInputDialog(
                title = title,
                value = value,
                onValueChange = onValueChange,
                onDismissRequest = onDismissRequest,
                confirmLabel = confirmLabel,
                onConfirm = onConfirm,
                message = message,
                hint = hint,
                dismissLabel = dismissLabel,
                keyboardType = keyboardType,
                maxLines = maxLines,
            )
            return
        }
        // COUI 的输入弹窗固定单行，多行内容走 MultilineInputDialog
        val backdrop = rememberCouiWindowBackdrop()
        val presentation = LocalDialogPresentation.current
        CouiInputDialog(
            modifier = modifier.then(presentation.panel),
            visible = presentation.visible,
            state = rememberSyncedTextFieldState(value, onValueChange),
            backdrop = backdrop,
            material = if (backdrop != null && CouiDialogDefaults.isMaterialSupported()) {
                CouiDialogDefaults.material(CouiTheme.isDark)
            } else null,
            onDismissRequest = { if (presentation.visible) onDismissRequest() },
            confirmAction = CouiDialogAction(
                text = confirmLabel,
                onClick = { if (presentation.visible) onConfirm() },
                style = CouiDialogActionStyle.Primary,
                colors = CouiDialogDefaults.primaryActionColors(CouiTheme.colorScheme.accent),
            ),
            // 库要求清空键的无障碍描述非空，空串会直接抛 IllegalArgumentException；调用方没给时退回通用「清除」
            clearContentDescription = clearContentDescription ?: stringResource(R.string.clear),
            title = title,
            message = message,
            placeholder = hint,
            dismissAction = dismissLabel?.let { label ->
                secondaryAction(label, { if (presentation.visible) onDismissRequest() })
            },
            dark = CouiTheme.isDark,
            accent = CouiTheme.colorScheme.accent,
        )
    }
}

/** 先将标准次按钮的中性色叠在主题表面上，避免背景明暗改变取消按钮的底色。 */
@Composable
private fun secondaryAction(text: String, onClick: () -> Unit, enabled: Boolean = true): CouiDialogAction {
    val colors = CouiButtonDefaults.secondaryColors()
    val surface = CouiDialogDefaults.themeColors().surface
    return CouiDialogAction(
        text = text,
        onClick = onClick,
        enabled = enabled,
        style = CouiDialogActionStyle.Secondary,
        colors = colors.copy(
            surface = colors.surface.compositeOver(surface),
            disabledSurface = colors.disabledSurface.compositeOver(surface),
        ),
    )
}

/**
 * COUI 线的多行输入弹窗。
 *
 * 库的输入弹窗把输入框写死成单行（BasicTextField singleLine = true），换行只能盲输、看不见后面的行，
 * 所以 maxLines > 1 时换成普通弹窗外壳：标题、说明与按钮仍由 COUI 画，正文槽里放可换行的 [CouiTextField]。
 *
 * 编辑态存在 [rememberSyncedTextFieldState] 给出的 TextFieldState 里（光标与撤销栈都在其中），
 * 只用 [onValueChange] 把纯文本交回调用方；只有外部值变化时才回写输入层，输入过程中的重组不会挪走光标。
 */
@Composable
private fun MultilineInputDialog(
    title: String,
    value: String,
    onValueChange: (String) -> Unit,
    onDismissRequest: () -> Unit,
    confirmLabel: String,
    onConfirm: () -> Unit,
    message: String?,
    hint: String?,
    dismissLabel: String?,
    keyboardType: KeyboardType,
    maxLines: Int,
) {
    val field = rememberSyncedTextFieldState(value, onValueChange)
    val visible = LocalDialogPresentation.current.visible
    CouiAlertDialog(
        onDismissRequest = onDismissRequest,
        confirmAction = CouiDialogAction(
            text = confirmLabel,
            onClick = onConfirm,
            style = CouiDialogActionStyle.Primary,
            colors = CouiDialogDefaults.primaryActionColors(CouiTheme.colorScheme.accent),
        ),
        title = title,
        message = message,
        dismissAction = dismissLabel?.let { label ->
            secondaryAction(label, onDismissRequest)
        },
        // 与库的输入弹窗一致从底部弹出，换行输入时视线不用上下跳
        placement = CouiDialogPlacement.Bottom,
        content = {
            // 在子窗口中取 View 和焦点管理器，避免改到宿主的软键盘策略。
            val view = LocalView.current
            val focus = LocalFocusManager.current
            val keyboard = LocalSoftwareKeyboardController.current
            SideEffect {
                (view.parent as? DialogWindowProvider)?.window?.setSoftInputMode(
                    WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
                        if (visible) WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE
                        else WindowManager.LayoutParams.SOFT_INPUT_STATE_UNCHANGED,
                )
            }
            LaunchedEffect(visible) {
                if (!visible) {
                    keyboard?.hide()
                    focus.clearFocus(force = true)
                }
            }
            CouiTextField(
                state = field,
                // 正文槽只给 message 留左右白，自定义内容自己补；底部留白对齐库输入框的 18dp
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = CouiDialogDefaults.contentPadding)
                    .padding(bottom = 18.dp),
                placeholder = hint,
                singleLine = false,
                maxLines = maxLines,
                keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
                autoFocus = visible,
                readOnly = !visible,
            )
        },
    )
}