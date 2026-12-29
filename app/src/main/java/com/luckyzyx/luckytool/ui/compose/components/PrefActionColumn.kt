package com.luckyzyx.luckytool.ui.compose.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 页面主体列：按顺序承载正文、主操作按钮与说明文字，整列随页面一起滚动。
 *
 * 两条外观线共用同一排列与间距；[padding] 由页面声明（分组卡片与自绘按钮的水平内缩各自处理），
 * 这里只负责页级外边距，不判断外观线。按钮处在正文与说明之间的正常文档流里，不悬浮、不留占位。
 */
@Composable
internal fun PrefActionColumn(
    padding: PaddingValues,
    spacing: Dp = 0.dp,
    action: @Composable () -> Unit,
    footer: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(padding),
        verticalArrangement = Arrangement.spacedBy(spacing),
    ) {
        content()
        action()
        footer?.invoke()
    }
}