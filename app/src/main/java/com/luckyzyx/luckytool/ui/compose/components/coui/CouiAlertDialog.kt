package com.luckyzyx.luckytool.ui.compose.components.coui

import android.content.res.Configuration
import android.os.Build
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog as ComposeDialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.itos.coui.backdrop.couiBackdrop
import com.itos.coui.backdrop.rememberCouiBackdrop
import com.itos.coui.button.Button
import com.itos.coui.button.CouiButtonDefaults
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.dialog.CouiDialogColors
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
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text as CouiText
import com.itos.coui.theme.CouiTheme
import com.luckyzyx.luckytool.ui.compose.components.MenuAnchor

/** 横屏放大时卡片的宽度上限：比竖屏的 392dp 更宽，让取色面板在平板横屏上铺得更开。 */
private val LandscapeMaxWidth = 480.dp

/** 横屏放大时卡片上下各留出的空隙；卡片高度上限 = 屏幕高度 − 该值。 */
private val LandscapeVerticalMargin = 48.dp

/**
 * COUI 线的确认弹窗，默认居中摆放。
 *
 * 标题、正文与按钮都由 COUI 的 Dialog 绘制：正文超长时只有正文滚动，按钮区固定在窗口底部；
 * 按钮放不下时自动改成竖排。content 落进 Dialog 的正文槽，用来塞列表、输入框等自定义内容，
 * 它与 message 可以同时给，自定义内容排在 message 之后。
 *
 * 横屏时统一改用自建外壳绘制弹窗：库把横屏上限硬编码成 landscapeMaxHeight（306dp，为手机横屏
 * 设计），平板横屏可用高度远大于它，正文会被压扁滚动。自建外壳把上限放开到「屏幕高度减上下
 * 留白」，并加宽卡片，让取色器、列表这类内容在平板横屏上一次铺开。
 *
 * [menuAnchor] 非空时在卡片上挂菜单触点锚点，并在弹窗自己的窗口子组合里绑定 COUI 锚点，
 * 让不画触发器的弹层按按钮点击位置展开；没有触点时弹层退回默认位置。
 */
@Composable
internal fun CouiAlertDialog(
    onDismissRequest: () -> Unit,
    confirmAction: CouiDialogAction,
    modifier: Modifier = Modifier,
    title: String? = null,
    message: String? = null,
    dismissAction: CouiDialogAction? = null,
    neutralAction: CouiDialogAction? = null,
    placement: CouiDialogPlacement = CouiDialogPlacement.Center,
    menuAnchor: MenuAnchor? = null,
    content: @Composable ColumnScope.() -> Unit = {},
) {
    val dark = CouiTheme.isDark
    val configuration = LocalConfiguration.current
    val backdrop = rememberCouiWindowBackdrop()
    // 更新源菜单需采样弹窗与宿主两层。仅菜单消费卡片源，弹窗自身仍采样外层窗口。
    val menuSource = if (menuAnchor != null && backdrop != null) rememberCouiBackdrop(parent = backdrop) else null
    val panel = if (menuSource != null) modifier.couiBackdrop(menuSource) else modifier
    // 菜单锚点由弹窗窗口内的内容创建，再挂到卡片上观察触点：卡片包住按钮，按下事件先经过它再到按钮
    val couiAnchor = menuAnchor?.coui
    val anchoredModifier = if (couiAnchor == null) panel else panel.couiMenuAnchor(couiAnchor)
    val anchoredContent: @Composable ColumnScope.() -> Unit = {
        if (menuAnchor != null) BindCouiMenuAnchor(menuAnchor)
        if (menuSource != null) {
            ProvideCouiMenuBackdrop(menuSource) { content() }
        } else {
            content()
        }
    }
    // 横屏走放宽尺寸上限的自建外壳；竖屏直接用库弹窗，拿到原厂尺寸与动效
    if (configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) {
        LandscapeDialog(
            onDismissRequest = onDismissRequest,
            confirmAction = confirmAction,
            dismissAction = dismissAction,
            neutralAction = neutralAction,
            title = title,
            message = message,
            dark = dark,
            modifier = anchoredModifier,
            content = anchoredContent,
        )
    } else {
        Dialog(
            modifier = anchoredModifier,
            backdrop = backdrop,
            material = if (backdrop != null && CouiDialogDefaults.isMaterialSupported()) {
                CouiDialogDefaults.material(dark)
            } else null,
            onDismissRequest = onDismissRequest,
            confirmAction = confirmAction,
            // 显式传当前主题深浅色：宿主可能覆盖过色板，不能让 Dialog 的默认参数自己判断。
            dark = dark,
            title = title,
            message = message,
            dismissAction = dismissAction,
            neutralAction = neutralAction,
            placement = placement,
            content = anchoredContent,
        )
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

/**
 * 横屏放大用的自建弹窗外壳：窗口遮罩、圆角卡片、标题、正文滚动区与底部按钮按 COUI 弹窗的
 * 尺寸与配色绘制，只是卡片高度上限按屏幕高度放开，宽度加宽到 [LandscapeMaxWidth]。
 */
@Composable
private fun LandscapeDialog(
    onDismissRequest: () -> Unit,
    confirmAction: CouiDialogAction,
    dismissAction: CouiDialogAction?,
    neutralAction: CouiDialogAction?,
    title: String?,
    message: String?,
    dark: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = CouiDialogDefaults.themeColors(dark)
    // 高度上限按屏幕高度减去上下留白计算，但不低于库的手机横屏上限，避免小屏反而更矮
    val maxCardHeight = (LocalConfiguration.current.screenHeightDp.dp - LandscapeVerticalMargin)
        .coerceAtLeast(CouiDialogDefaults.landscapeMaxHeight)
    ComposeDialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect {
            window?.setDimAmount(colors.dimAmount)
            window?.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        }
        Box(
            modifier
                .widthIn(max = LandscapeMaxWidth)
                .fillMaxWidth()
                .heightIn(max = maxCardHeight)
                .couiDialogPanel(colors.surface),
        ) {
            Column(Modifier.fillMaxWidth()) {
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                    if (!title.isNullOrEmpty()) {
                        Box(
                            Modifier.fillMaxWidth().padding(
                                start = CouiDialogDefaults.contentPadding,
                                end = CouiDialogDefaults.contentPadding,
                                top = CouiDialogDefaults.titleTop,
                                bottom = CouiDialogDefaults.titleBottom,
                            ),
                        ) {
                            CouiText(
                                text = title,
                                kind = CouiTextKind.TopBar,
                                color = colors.title,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                    if (!message.isNullOrEmpty()) {
                        CouiText(
                            text = message,
                            kind = CouiTextKind.ItemSummary,
                            color = colors.message,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = CouiDialogDefaults.contentPadding)
                                .padding(bottom = CouiDialogDefaults.messageBottom),
                        )
                    }
                    content()
                }
                LandscapeDialogActions(
                    confirmAction = confirmAction,
                    dismissAction = dismissAction,
                    neutralAction = neutralAction,
                    colors = colors,
                    dark = dark,
                )
            }
        }
    }
}

/**
 * 自建外壳的底部操作区：两个按钮横排，单个或三个按钮竖排；横排时两按钮等宽，外边距与
 * 按钮间距取 [CouiDialogDefaults] 的 buttonEdgePadding / buttonInsidePadding。
 */
@Composable
private fun LandscapeDialogActions(
    confirmAction: CouiDialogAction,
    dismissAction: CouiDialogAction?,
    neutralAction: CouiDialogAction?,
    colors: CouiDialogColors,
    dark: Boolean,
) {
    // 正好两个按钮时横排等宽；只有一个或三个按钮时改为竖排，给文字留出整行宽度
    val horizontal = listOfNotNull(dismissAction, neutralAction, confirmAction)
    if (horizontal.size == 2) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start) {
            horizontal.forEachIndexed { index, action ->
                Box(
                    Modifier.weight(1f).padding(
                        start = if (index == 0) CouiDialogDefaults.buttonEdgePadding
                            else CouiDialogDefaults.buttonInsidePadding,
                        end = if (index == horizontal.lastIndex) CouiDialogDefaults.buttonEdgePadding
                            else CouiDialogDefaults.buttonInsidePadding,
                        top = CouiDialogDefaults.buttonTopPadding,
                        bottom = CouiDialogDefaults.buttonBottomPadding,
                    ),
                ) {
                    LandscapeDialogButton(
                        action = action,
                        colors = if (action === neutralAction) colors.copy(action = colors.destructive) else colors,
                        dark = dark,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    } else {
        val vertical = listOfNotNull(neutralAction, confirmAction, dismissAction)
        Column(Modifier.fillMaxWidth()) {
            vertical.forEachIndexed { index, action ->
                Box(
                    Modifier.fillMaxWidth().padding(
                        start = CouiDialogDefaults.buttonEdgePadding,
                        end = CouiDialogDefaults.buttonEdgePadding,
                        top = CouiDialogDefaults.buttonTopPadding,
                        bottom = if (index == vertical.lastIndex) CouiDialogDefaults.buttonBottomPadding
                            else CouiDialogDefaults.buttonTopPadding,
                    ),
                ) {
                    LandscapeDialogButton(
                        action = action,
                        colors = if (action === neutralAction) colors.copy(action = colors.destructive) else colors,
                        dark = dark,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

/** 横屏自定义布局沿用库按钮的按压反馈与半透明次操作层，避免盖住弹窗底图。 */
@Composable
private fun LandscapeDialogButton(
    action: CouiDialogAction,
    colors: CouiDialogColors,
    dark: Boolean,
    modifier: Modifier = Modifier,
) {
    val actionColors = action.colors ?: when (action.style) {
        CouiButtonStyle.Primary -> CouiButtonDefaults.primaryColors(dark)
        CouiButtonStyle.Secondary -> CouiButtonDefaults.secondaryColors(dark)
            .copy(content = colors.action, disabledContent = colors.disabledAction)
        CouiButtonStyle.Transparent -> CouiButtonDefaults.transparentColors(dark)
            .copy(content = colors.action, disabledContent = colors.disabledAction)
    }
    Button(
        modifier = modifier,
        onClick = action.onClick,
        enabled = action.enabled,
        style = action.style,
        colors = actionColors,
    ) {
        CouiText(text = action.text, kind = CouiTextKind.Button)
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
