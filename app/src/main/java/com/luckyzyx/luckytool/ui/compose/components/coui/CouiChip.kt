package com.luckyzyx.luckytool.ui.compose.components.coui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.itos.coui.chip.Chip
import com.itos.coui.chip.CouiChipDefaults
import com.itos.coui.effect.couiButtonFeedback
import com.itos.coui.icon.Icon as CouiIcon
import com.itos.coui.shape.CouiCapsuleShape
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text as CouiText
import com.itos.coui.theme.CouiTheme

/** COUI Chip 负责排版与触摸反馈，筛选状态由面板控制；[trailingIcon] 非空时画在标签文字右侧。 */
@Composable
internal fun CouiFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    trailingIcon: ImageVector? = null,
) {
    val colors = CouiChipDefaults.colors()
    Chip(
        modifier = modifier.semantics { this.selected = selected },
        onClick = onClick,
        enabled = enabled,
        colors = if (selected) {
            colors.copy(
                container = CouiTheme.colorScheme.accent.copy(alpha = 0.15f),
                content = CouiTheme.colorScheme.accentOnSurface,
            )
        } else colors,
    ) {
        if (trailingIcon == null) {
            CouiText(
                text = label,
                kind = CouiTextKind.Chip,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        } else {
            // COUI Chip 只有前置图标槽，尾随箭头放进标签内容里：文字限宽省略，箭头始终留在右侧
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                CouiText(
                    text = label,
                    kind = CouiTextKind.Chip,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                CouiIcon(
                    modifier = Modifier.size(16.dp),
                    imageVector = trailingIcon,
                    contentDescription = null,
                )
            }
        }
    }
}

/**
 * 建议标签：点一下就执行某个动作，本身不保持选中态。
 *
 * 直接用 COUI Chip 渲染，底色取 Chip 的默认 container，和筛选标签区分开，
 * 避免用户以为它也是一组二选一的开关。
 */
@Composable
internal fun CouiSuggestionChip(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Chip(
        modifier = modifier,
        onClick = onClick,
        enabled = enabled,
    ) {
        CouiText(
            text = label,
            kind = CouiTextKind.Chip,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * 辅助标签：动作前可带一个图标，用于「添加 / 跳转」这类轻量入口。
 *
 * 图标尺寸由调用方决定，这里只在图标后留 4dp 间距；文字超长时省略而不是换行。
 */
@Composable
internal fun CouiAssistChip(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: (@Composable () -> Unit)? = null,
) {
    val colors = CouiTheme.colorScheme
    val contentColor = if (enabled) colors.onSurface else colors.onSurfaceVariant.copy(alpha = 0.38f)
    CouiChipSurface(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        background = colors.container,
    ) {
        if (leadingIcon != null) {
            leadingIcon()
            Spacer(Modifier.width(4.dp))
        }
        CouiText(
            text = label,
            kind = CouiTextKind.ItemValue,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * 标签的公共外壳：胶囊裁剪、底色、按压高光、点击语义与内边距。
 *
 * 高度至少 32dp，保证在密集列表里也点得准；内容水平居中排布。
 */
@Composable
private fun CouiChipSurface(
    onClick: () -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    background: Color,
    content: @Composable RowScope.() -> Unit,
) {
    val dark = CouiTheme.isDark
    val interactionSource = remember { MutableInteractionSource() }
    Row(
        modifier = modifier
            .heightIn(min = 32.dp)
            .clip(CouiCapsuleShape)
            .background(background)
            .couiButtonFeedback(dark = dark, interactionSource = interactionSource, enabled = enabled)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        content = content,
    )
}