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
import com.luckyzyx.luckytool.utils.PrefState
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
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
                // 窗口源有不透明底色。用实际底色与图标实色的中点排除抗锯齿边缘。
                val background = bitmap.getPixel(0, 0)
                fun contrast(x: Int, y: Int): Int {
                    val pixel = bitmap.getPixel(x, y)
                    return abs(Color.red(pixel) - Color.red(background)) +
                        abs(Color.green(pixel) - Color.green(background)) +
                        abs(Color.blue(pixel) - Color.blue(background))
                }
                fun inkHeight(columns: IntRange): Int {
                    val rows = (0 until bitmap.height).map { y -> columns.maxOf { x -> contrast(x, y) } }
                    val full = rows.max()
                    return rows.count { it > 0 && it * 2 >= full }
                }

                // route 原图高 22/24。在 xhdpi 上行首约 38px，行尾保留 44px，转弯之间留空。
                assertEquals(38f, inkHeight(32 until 80).toFloat(), 1f)
                assertEquals(44f, inkHeight(320 until 368).toFloat(), 1f)
                assertEquals(background, bitmap.getPixel(56, 42))
            } finally {
                bitmap.recycle()
            }
        }
    }

    @Test
    fun `divider follows the icon slot on either side and skips hidden rows`() {
        ComposeGestureHost().use { host ->
            var visible by mutableStateOf(true)
            val prefs = PrefState.of(host.activity, "row-divider-test")
            host.setContent {
                AppTheme(appSettings = AppSettings(), uiMode = UiMode.Coui) {
                    PrefGroup(state = prefs) {
                        click(title = "第一行", onClick = {})
                        switch(
                            key = "middle", title = "图标行", visible = visible,
                            leading = { PrefIcon(Icons.Rounded.Route, R.drawable.item_route_filled) },
                        )
                        click(title = "最后一行", onClick = {})
                    }
                }
            }
            fun checkLines(title: String, count: Int) {
                val start = requireNotNull(host.textNode(title)).boundsInRoot.left.toInt()
                val buttons = host.nodes().filter { it.config.getOrNull(SemanticsActions.OnClick) != null }
                    .sortedBy { it.boundsInRoot.top }
                assertEquals(count + 1, buttons.size)
                val image = Bitmap.createBitmap(host.width, host.height, Bitmap.Config.ARGB_8888)
                try {
                    host.view.draw(Canvas(image))
                    buttons.dropLast(1).forEach { row ->
                        val y = row.boundsInRoot.bottom.toInt()
                        val card = image.getPixel(start, y - 3)
                        assertEquals(card, image.getPixel(start - 1, y))
                        assertNotEquals(card, image.getPixel(start, y))
                    }
                } finally {
                    image.recycle()
                }
            }
            checkLines("图标行", 2)
            visible = false
            host.advance()
            checkLines("第一行", 1)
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
