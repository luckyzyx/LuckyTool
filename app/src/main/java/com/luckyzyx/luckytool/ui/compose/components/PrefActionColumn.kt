package com.luckyzyx.luckytool.ui.compose.components

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.itos.coui.backdrop.couiBackdrop
import com.itos.coui.backdrop.rememberCouiBackdrop
import com.itos.coui.button.CouiButtonDefaults
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.scroll.couiVerticalScroll
import com.luckyzyx.luckytool.ui.compose.components.coui.LocalActionBackdrop
import com.luckyzyx.luckytool.ui.theme.LocalUiMode
import com.luckyzyx.luckytool.ui.theme.UiMode

/** 单个主操作随正文滚动，正文超出视口时按钮靠底悬浮，到达原位置后与说明一起上移。 */
@Composable
internal fun PrefActionColumn(
    padding: PaddingValues,
    spacing: Dp = 0.dp,
    action: @Composable () -> Unit,
    footer: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val arrangement = Arrangement.spacedBy(spacing)
    if (LocalUiMode.current != UiMode.Coui) {
        Column(Modifier.fillMaxWidth().padding(padding), verticalArrangement = arrangement) {
            content()
            action()
            footer?.invoke()
        }
        return
    }

    val scroll = rememberScrollState()
    val density = LocalDensity.current
    val backdrop = if (Build.VERSION.SDK_INT >= 34 && LocalView.current.isHardwareAccelerated) {
        rememberCouiBackdrop()
    } else null
    var actionHeight by remember(density) { mutableIntStateOf(with(density) { CouiButtonDefaults.minHeight.roundToPx() }) }
    var footerHeight by remember { mutableIntStateOf(0) }
    // 外层接收列表视口的固定高度，内层按实际内容收缩，短页不会把按钮推到屏幕底部。
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.fillMaxWidth()
                    .then(if (backdrop == null) Modifier else Modifier.couiBackdrop(backdrop))
                    .background(CouiPageDefaults.themeColors().background)
                    .couiVerticalScroll(scroll)
                    .padding(padding),
                verticalArrangement = arrangement,
            ) {
                content()
                Spacer(Modifier.height(with(density) { actionHeight.toDp() }))
                if (footer != null) Box(Modifier.onSizeChanged { footerHeight = it.height }) { footer() }
            }
            Box(
                Modifier.align(Alignment.BottomCenter).padding(padding)
                    .offset {
                        val tail = if (footer == null) 0 else footerHeight + spacing.roundToPx()
                        val remaining = scroll.maxValue - scroll.value
                        IntOffset(0, -(tail - remaining).coerceAtLeast(0))
                    }
                    .onSizeChanged { actionHeight = it.height },
            ) {
                CompositionLocalProvider(LocalActionBackdrop provides backdrop, content = action)
            }
        }
    }
}
