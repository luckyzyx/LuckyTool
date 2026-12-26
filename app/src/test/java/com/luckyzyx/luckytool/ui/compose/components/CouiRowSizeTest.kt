package com.luckyzyx.luckytool.ui.compose.components

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import com.luckyzyx.luckytool.R
import com.luckyzyx.luckytool.ui.compose.ComposeGestureHost
import com.luckyzyx.luckytool.ui.theme.AppSettings
import com.luckyzyx.luckytool.ui.theme.AppTheme
import com.luckyzyx.luckytool.ui.theme.UiMode
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 核对 COUI 行首图形、文字起点和动态分组的点击区域。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "zh-rCN-w411dp-h880dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CouiRowSizeTest {
    @Test
    fun `only the leading glyph shrinks while the label and trailing action stay in place`() {
        ComposeGestureHost(width = 400, height = 128).use { host ->
            host.setContent {
                AppTheme(appSettings = AppSettings(), uiMode = UiMode.Coui) {
                    AppFlatRows {
                        AppListItem(
                            leadingContent = { PrefIcon(Icons.Rounded.Route, R.drawable.item_route_filled) },
                            headlineContent = { Text("代理模式") },
                            trailingContent = {
                                PrefIcon(Icons.Rounded.Route, R.drawable.item_route_filled, isLeading = false)
                            },
                        )
                    }
                }
            }

            // 行首仍占 24dp，文字从 16dp 行内距 + 24dp 图标槽 + 16dp 间距处开始。
            assertEquals(56f, requireNotNull(host.textNode("代理模式")).boundsInRoot.left / 2f, 0.01f)
            val bitmap = Bitmap.createBitmap(host.width, host.height, Bitmap.Config.ARGB_8888)
            try {
                host.view.draw(Canvas(bitmap))
                fun inkHeight(columns: IntRange) = (0 until bitmap.height).count { y ->
                    columns.any { x -> Color.alpha(bitmap.getPixel(x, y)) >= 128 }
                }

                // route 原图高 22/24。在 xhdpi 上行首约 38px，行尾保留 44px，转弯之间留空。
                assertEquals(38f, inkHeight(32 until 80).toFloat(), 1f)
                assertEquals(44f, inkHeight(320 until 368).toFloat(), 1f)
                assertEquals(0, Color.alpha(bitmap.getPixel(56, 42)))
            } finally {
                bitmap.recycle()
            }
        }
    }

    @Test
    fun `only visible first and last rows gain two dp of clickable height`() {
        ComposeGestureHost().use { host ->
            var visible by mutableStateOf(1..3)
            host.setContent {
                AppTheme(appSettings = AppSettings(), uiMode = UiMode.Coui) {
                    Column {
                        CouiRowsColumn((0..4).map { index ->
                            PrefCardRow(key = index, visible = index in visible) {
                                AppListItem(onClick = {}, headlineContent = { Text("项目 $index") })
                            }
                        })
                    }
                }
            }

            // xhdpi 下从点击语义节点量取行高，确保没有把留白加在点击范围外面。
            fun heights() = host.nodes()
                .filter { it.config.getOrNull(SemanticsActions.OnClick) != null }
                .map { it.boundsInRoot.height / 2f }

            assertEquals(listOf(50f, 48f, 50f), heights())
            visible = 2..3
            host.advance()
            assertEquals(listOf(50f, 50f), heights())
            visible = 2..2
            host.advance()
            assertEquals(listOf(48f), heights())
        }
    }
}