package com.luckyzyx.luckytool.ui.compose.components.coui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.itos.coui.button.Button
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.effect.couiButtonFeedback
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text as CouiText
import com.itos.coui.theme.CouiTheme

/**
 * 文字按钮：库胶囊按钮的 Transparent 层级（无底色，文字取主题 onSurface）。
 *
 * 用于弹窗的次要动作、行末的轻量操作。尺寸、禁用配色、触感与焦点光斑都由库给，
 * 这里只固定层级，调用点不用重复声明 style。
 */
@Composable
internal fun CouiTextButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Button(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        style = CouiButtonStyle.Transparent,
    ) {
        CouiText(text = text, kind = CouiTextKind.Button)
    }
}

/**
 * 强调按钮：库胶囊按钮的 Primary 层级（强调色填色 + 白字）。
 *
 * 一屏只放一个主操作；禁用态的底色透明度与文字色由库按原厂比例给。
 */
@Composable
internal fun CouiFilledButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Button(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        style = CouiButtonStyle.Primary,
    ) {
        CouiText(text = text, kind = CouiTextKind.Button)
    }
}

/**
 * 图标按钮：40dp 方形点击面 + 圆形按压高光，内容（图标）由调用方给。
 *
 * 点击面固定 40dp，图标建议 24dp；contentDescription 为重读屏文案，
 * 若内容自带语义（图标自身已声明），这里传 null 就不会重复播报。
 */
@Composable
internal fun CouiIconButton(
    onClick: () -> Unit,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    val dark = CouiTheme.isDark
    val interactionSource = remember { MutableInteractionSource() }
    val description = contentDescription
    Box(
        modifier = modifier
            .size(40.dp)
            .clip(CircleShape)
            .couiButtonFeedback(dark = dark, interactionSource = interactionSource, enabled = enabled)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .then(
                // 只有调用方给了描述才加语义，避免与内容自带语义重复播报
                if (description != null) {
                    Modifier.semantics { this.contentDescription = description }
                } else {
                    Modifier
                }
            ),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}