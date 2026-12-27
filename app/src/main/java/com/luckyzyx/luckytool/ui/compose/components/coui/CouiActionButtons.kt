package com.luckyzyx.luckytool.ui.compose.components.coui

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider
import com.itos.coui.backdrop.couiBackdrop
import com.itos.coui.backdrop.rememberCouiBackdrop
import com.itos.coui.button.Button
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text as CouiText
import com.luckyzyx.luckytool.ui.compose.components.LocalCouiRowEdge
import com.luckyzyx.luckytool.ui.compose.components.LocalFlatRows

@Composable
internal fun CouiTextButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    CouiActionButton(text, onClick, modifier, enabled, CouiButtonStyle.Transparent)
}

@Composable
internal fun CouiFilledButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    CouiActionButton(text, onClick, modifier, enabled, CouiButtonStyle.Primary)
}

@Composable
private fun CouiActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    style: CouiButtonStyle,
) {
    val view = LocalView.current
    // 弹窗与平铺列表中的按钮透出父面板，避免在已模糊的窗口中再次采样。
    val useMaterial = Build.VERSION.SDK_INT >= 34 && view.isHardwareAccelerated &&
        view.parent !is DialogWindowProvider && !LocalFlatRows.current
    Box(modifier, propagateMinConstraints = true) {
        val source = if (useMaterial) {
            val colors = CouiPageDefaults.themeColors()
            val surface = if (LocalCouiRowEdge.current == null) colors.background else colors.card
            val backdrop = rememberCouiBackdrop()
            // 只录制按钮所在的页面或卡片底色，按钮本身不进入背景源。
            Box(Modifier.matchParentSize().couiBackdrop(backdrop).background(surface))
            backdrop
        } else null
        Button(onClick = onClick, enabled = enabled, style = style, backdrop = source) {
            CouiText(text = text, kind = CouiTextKind.Button)
        }
    }
}

/** 轻量图标操作直接透出父级底色；读屏名称由点击面或图标其中一方提供。 */
@Composable
internal fun CouiIconButton(
    onClick: () -> Unit,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    val semantics = if (contentDescription == null) Modifier else {
        Modifier.semantics { this.contentDescription = contentDescription }
    }
    Button(
        modifier = modifier.size(40.dp).then(semantics),
        onClick = onClick,
        enabled = enabled,
        style = CouiButtonStyle.Transparent,
        contentPadding = PaddingValues(0.dp),
    ) {
        content()
    }
}
