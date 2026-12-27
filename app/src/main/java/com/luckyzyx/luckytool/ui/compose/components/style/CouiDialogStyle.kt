package com.luckyzyx.luckytool.ui.compose.components.style

import android.view.WindowManager
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.dialog.CouiDialogActionStyle
import com.itos.coui.dialog.CouiDialogDefaults
import com.itos.coui.dialog.CouiDialogPlacement
import com.itos.coui.dialog.InputDialog as CouiInputDialog
import com.itos.coui.menu.rememberCouiWindowBackdrop
import com.itos.coui.shape.CouiShape
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text as CouiText
import com.itos.coui.theme.CouiTheme
import com.luckyzyx.luckytool.R
import com.luckyzyx.luckytool.ui.compose.components.DialogStyle
import com.luckyzyx.luckytool.ui.compose.components.MenuAnchor
import com.luckyzyx.luckytool.ui.compose.components.coui.CouiAlertDialog
import com.luckyzyx.luckytool.ui.compose.components.coui.CouiProgressDialog
import com.luckyzyx.luckytool.ui.compose.components.coui.CouiTextField
import com.luckyzyx.luckytool.ui.compose.components.coui.couiDialogPanel
import com.luckyzyx.luckytool.ui.compose.components.rememberSyncedTextFieldState

/** COUI 弹窗：按钮行由库按自身规范绘制，主操作是 Primary 样式 */
internal object CouiDialogStyle : DialogStyle {

    /**
     * 弹出 COUI 确认弹窗：主操作走 Primary 动作，次级操作走默认动作样式。
     *
     * 两个按钮都为 null 时退回无按钮的 [ButtonlessCard]；`dismissible = false` 时吞掉返回键与外部点击。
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
            CouiDialogAction(text = label, onClick = onSecondary ?: onDismissRequest, enabled = secondaryEnabled)
        }
        if (confirmAction == null && dismissAction == null) {
            // 确认位是 COUI 弹窗的必填项，画不出「零按钮」：改由裸 Dialog 承载一张配色卡片
            ButtonlessCard(
                onDismissRequest = { if (dismissible) onDismissRequest() },
                modifier = modifier,
                title = title,
                message = message,
                bodyScrollable = bodyScrollable,
                content = content,
            )
            return
        }
        // 确认位是库的必填参数：只剩一个次级操作时由它补位，用默认（次级）样式；两者皆无已在上方走 ButtonlessCard
        val requiredConfirmAction = confirmAction ?: dismissAction ?: return
        CouiAlertDialog(
            // 库只在返回键/点击外部时回调 onDismissRequest，空实现即等于不可取消
            onDismissRequest = { if (dismissible) onDismissRequest() },
            modifier = modifier,
            title = title,
            message = message,
            confirmAction = requiredConfirmAction,
            dismissAction = if (confirmAction == null) null else dismissAction,
            menuAnchor = confirmAnchor,
            // 库只给标题与正文加 24dp 内边距，content 槽是裸 ColumnScope：自定义内容自己补留白，
            // 否则两条外观线共用外壳时 COUI 侧内容会贴着卡片边缘（material 的 text 槽自带 24dp）
            content = if (content == null) {
                {}
            } else {
                {
                    Column(Modifier.padding(horizontal = CouiDialogDefaults.contentPadding)) {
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
        CouiInputDialog(
            state = rememberSyncedTextFieldState(value, onValueChange),
            backdrop = backdrop,
            material = if (backdrop != null && CouiDialogDefaults.isMaterialSupported()) {
                CouiDialogDefaults.material(CouiTheme.isDark)
            } else null,
            onDismissRequest = onDismissRequest,
            confirmAction = CouiDialogAction(
                text = confirmLabel,
                onClick = onConfirm,
                style = CouiDialogActionStyle.Primary,
                colors = CouiDialogDefaults.primaryActionColors(CouiTheme.colorScheme.accent),
            ),
            // 库要求清空键的无障碍描述非空，空串会直接抛 IllegalArgumentException；调用方没给时退回通用「清除」
            clearContentDescription = clearContentDescription ?: stringResource(R.string.clear),
            title = title,
            message = message,
            placeholder = hint,
            dismissAction = dismissLabel?.let { label ->
                CouiDialogAction(text = label, onClick = onDismissRequest)
            },
            dark = CouiTheme.isDark,
            accent = CouiTheme.colorScheme.accent,
        )
    }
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
    // 多行输入框比键盘高：让弹窗窗口随输入法缩高，输入区才不会被键盘整个盖住；
    // 聚焦与拉起键盘交给输入框的 autoFocus（等窗口获焦再请求焦点，与库输入弹窗同一套时序）
    val view = LocalView.current
    SideEffect {
        (view.parent as? DialogWindowProvider)?.window?.setSoftInputMode(
            WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
                WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE,
        )
    }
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
            CouiDialogAction(text = label, onClick = onDismissRequest)
        },
        // 与库的输入弹窗一致从底部弹出，换行输入时视线不用上下跳
        placement = CouiDialogPlacement.Bottom,
        content = {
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
                autoFocus = true,
            )
        },
    )
}

/**
 * 没有任何按钮的展示型弹层：一张 COUI 配色卡片，标题在上、正文在下，不留按钮区。
 *
 * COUI 弹窗的确认位必填，表达不了零按钮，所以这里自己画卡片。[onDismissRequest] 已经过
 * dismissible 判断。[bodyScrollable] 与普通弹窗同一含义：正文自带滚动时不要再套一层滚动。
 */
@Composable
private fun ButtonlessCard(
    onDismissRequest: () -> Unit,
    modifier: Modifier,
    title: String?,
    message: String?,
    bodyScrollable: Boolean,
    content: (@Composable ColumnScope.() -> Unit)?,
) {
    val scheme = CouiTheme.colorScheme
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = modifier
                .padding(horizontal = 24.dp)
                .fillMaxWidth()
                .couiDialogPanel(scheme.container, CouiShape(24.dp, 2f))
                .padding(vertical = 24.dp),
        ) {
            if (title != null) {
                CouiText(
                    text = title,
                    kind = CouiTextKind.ItemTitle,
                    color = scheme.onSurface,
                    modifier = Modifier.padding(horizontal = CouiDialogDefaults.contentPadding),
                )
                Spacer(Modifier.height(8.dp))
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (bodyScrollable) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                    // 与普通弹窗的正文槽一致：内容左右留白由卡片给，调用方不再补
                    .padding(horizontal = CouiDialogDefaults.contentPadding),
            ) {
                if (message != null) {
                    CouiText(text = message, kind = CouiTextKind.ItemSummary, color = scheme.onSurfaceVariant)
                }
                content?.invoke(this)
            }
        }
    }
}
