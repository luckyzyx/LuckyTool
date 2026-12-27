package com.luckyzyx.luckytool.ui.compose.components.coui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.itos.coui.backdrop.CouiBackdrop
import com.itos.coui.button.Button
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text as CouiText

/** 仅向正文同级的操作槽提供背景，弹窗内的按钮沿用所在面板的材质。 */
internal val LocalActionBackdrop = compositionLocalOf<CouiBackdrop?> { null }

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
    Button(
        modifier = modifier,
        onClick = onClick,
        enabled = enabled,
        style = style,
        backdrop = LocalActionBackdrop.current,
    ) {
        CouiText(text = text, kind = CouiTextKind.Button)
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
