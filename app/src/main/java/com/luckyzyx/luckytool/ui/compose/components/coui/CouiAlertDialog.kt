package com.luckyzyx.luckytool.ui.compose.components.coui

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import com.itos.coui.backdrop.couiBackdrop
import com.itos.coui.backdrop.rememberCouiBackdrop
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.dialog.CouiDialogDefaults
import com.itos.coui.dialog.CouiDialogPlacement
import com.itos.coui.dialog.Dialog
import com.itos.coui.effect.CouiFloatingRenderer
import com.itos.coui.effect.couiGlassPanel
import com.itos.coui.menu.ProvideCouiMenuBackdrop
import com.itos.coui.menu.couiMenuAnchor
import com.itos.coui.menu.rememberCouiMenuAnchor
import com.itos.coui.menu.rememberCouiWindowBackdrop
import com.itos.coui.shape.CouiShape
import com.itos.coui.theme.CouiTheme
import com.luckyzyx.luckytool.ui.compose.components.LocalDialogPresentation
import com.luckyzyx.luckytool.ui.compose.components.MenuAnchor

/** 横竖屏均使用库弹窗。当前卡片采样宿主窗口，子菜单和子弹窗叠加当前卡片。 */
@Composable
internal fun CouiAlertDialog(
    onDismissRequest: () -> Unit,
    confirmAction: CouiDialogAction,
    modifier: Modifier = Modifier,
    title: String? = null,
    message: String? = null,
    dismissAction: CouiDialogAction? = null,
    placement: CouiDialogPlacement = CouiDialogPlacement.Center,
    menuAnchor: MenuAnchor? = null,
    childDialogs: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit = {},
) {
    val dark = CouiTheme.isDark
    val backdrop = rememberCouiWindowBackdrop()
    val presentation = LocalDialogPresentation.current
    val childSource = if (backdrop != null && (menuAnchor != null || childDialogs != null)) {
        rememberCouiBackdrop(parent = backdrop)
    } else null
    val panel = if (childSource != null) modifier.couiBackdrop(childSource) else modifier
    // 菜单锚点由弹窗窗口内的内容创建，再挂到卡片上观察触点：卡片包住按钮，按下事件先经过它再到按钮
    val couiAnchor = menuAnchor?.coui
    val anchoredModifier = if (couiAnchor == null) panel else panel.couiMenuAnchor(couiAnchor)
    Dialog(
        modifier = anchoredModifier.then(presentation.panel),
        visible = presentation.visible,
        backdrop = backdrop,
        material = if (backdrop != null && CouiDialogDefaults.isMaterialSupported()) {
            CouiDialogDefaults.material(dark)
        } else null,
        onDismissRequest = { if (presentation.visible) onDismissRequest() },
        confirmAction = confirmAction,
        dark = dark,
        title = title,
        message = message,
        dismissAction = dismissAction,
        placement = placement,
    ) {
        if (menuAnchor != null) BindCouiMenuAnchor(menuAnchor)
        ProvideCouiMenuBackdrop(childSource ?: backdrop) {
            content()
            childDialogs?.invoke()
        }
    }
}

/**
 * 在弹窗自己的窗口子组合里创建 COUI 菜单锚点并交给 [menuAnchor]。
 * 库按锚点所在窗口读可见区域，在弹窗外创建会拿成宿主窗口；离开组合时解除绑定。
 */
@Composable
private fun BindCouiMenuAnchor(menuAnchor: MenuAnchor) {
    val anchor = rememberCouiMenuAnchor()
    SideEffect { menuAnchor.bindCoui(anchor) }
    DisposableEffect(menuAnchor, anchor) {
        onDispose { menuAnchor.unbindCoui(anchor) }
    }
}

/** 仅用于独立 Dialog 窗口内的自绘卡片，宿主窗口源不包含卡片本身。 */
@Composable
internal fun Modifier.couiDialogPanel(
    surface: Color,
    shape: Shape = CouiDialogDefaults.shape,
): Modifier {
    val backdrop = rememberCouiWindowBackdrop()
    if (Build.VERSION.SDK_INT >= 34 && backdrop != null && shape is CouiShape) {
        val renderer = remember { runCatching { CouiFloatingRenderer.standalone() }.getOrNull() }
        if (renderer != null) {
            return couiGlassPanel(backdrop = backdrop, renderer = renderer, shape = shape)
        }
    }
    return clip(shape).background(surface)
}
