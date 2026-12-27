package com.luckyzyx.luckytool.ui.compose.components

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.dp
import com.luckyzyx.luckytool.ui.compose.ComposeGestureHost
import com.luckyzyx.luckytool.ui.compose.components.coui.LocalActionBackdrop
import com.luckyzyx.luckytool.ui.theme.AppSettings
import com.luckyzyx.luckytool.ui.theme.AppTheme
import com.luckyzyx.luckytool.ui.theme.LocalUiMode
import com.luckyzyx.luckytool.ui.theme.UiMode
import com.luckyzyx.luckytool.utils.PrefState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "zh-rCN-w411dp-h880dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PrefActionColumnTest {
    // Robolectric 不支持 COUI 阴影的 MeshSpecification。按钮用兼容绘制路径，采样另在 API 35 验证。
    @Config(sdk = [32])
    @Test
    fun `action stays below short content and above the footer at the end of long content`() {
        ComposeGestureHost().use { ui ->
            val state = PrefState.of(ui.activity, "action-column")
            var long by mutableStateOf(false)
            var clicks = 0
            ui.setContent {
                CompositionLocalProvider(LocalUiMode provides UiMode.Coui) {
                    AppTheme(AppSettings(couiContourGlow = false), UiMode.Coui) {
                        PageScreen(state, Modifier.fillMaxSize()) {
                            custom(key = "action", fillViewport = true) {
                                PrefActionColumn(
                                    padding = PaddingValues(vertical = 8.dp),
                                    spacing = 8.dp,
                                    action = {
                                        PrefButton("恢复默认", { clicks++ }, Modifier.fillMaxWidth().pageInset())
                                    },
                                    footer = { Text("操作说明", Modifier.height(60.dp)) },
                                ) {
                                    Box(Modifier.fillMaxWidth().height(if (long) 1250.dp else 80.dp)) {
                                        Text("正文")
                                    }
                                    Text("最后一项")
                                }
                            }
                        }
                    }
                }
            }
            fun bounds(label: String) = requireNotNull(ui.textNode(label)) { label }.boundsInRoot
            ui.advance(400)
            val short = bounds("恢复默认")
            assertTrue(bounds("最后一项").bottom < short.top)
            assertTrue(short.bottom < bounds("操作说明").top)
            assertTrue(short.bottom < ui.height / 2f)

            long = true
            ui.advance(400)
            val floating = bounds("恢复默认")
            assertTrue(floating.top > ui.height * 0.8f)
            ui.drag(400f, 1000f, 400f, 700f)
            assertEquals(floating.top, bounds("恢复默认").top, 1f)
            ui.clickText("恢复默认")
            ui.drag(400f, 1480f, 400f, 200f)
            val end = bounds("恢复默认")
            assertTrue(end.bottom < floating.top)
            assertTrue(bounds("最后一项").bottom < end.top)
            assertTrue(end.bottom < bounds("操作说明").top)
            ui.clickText("恢复默认")
            assertEquals(2, clicks)
        }
    }
    @Test
    fun `the action samples moving page content without recording itself`() {
        ComposeGestureHost().use { ui ->
            val state = PrefState.of(ui.activity, "action-source")
            lateinit var target: LayoutCoordinates
            ui.setContent {
                CompositionLocalProvider(LocalUiMode provides UiMode.Coui) {
                    AppTheme(AppSettings(couiContourGlow = false), UiMode.Coui) {
                        PageScreen(state, Modifier.fillMaxSize()) {
                            custom(key = "action", fillViewport = true) {
                                PrefActionColumn(
                                    padding = PaddingValues(16.dp),
                                    action = {
                                        val source = checkNotNull(LocalActionBackdrop.current)
                                        // 用黑色覆盖下层，只有采样成功才会看到正文颜色。
                                        Box(
                                            Modifier.fillMaxWidth().height(48.dp).clipToBounds()
                                                .onGloballyPositioned { target = it }
                                                .background(Color.Black)
                                                .drawBehind { source.draw(this, target) },
                                        )
                                    },
                                ) {
                                    Box(Modifier.fillMaxWidth().height(1000.dp).background(Color.Red))
                                    Box(Modifier.fillMaxWidth().height(800.dp).background(Color.Blue))
                                }
                            }
                        }
                    }
                }
            }
            val frame = Bitmap.createBitmap(ui.width, ui.height, Bitmap.Config.ARGB_8888)
            fun sample(): Int {
                ui.view.draw(Canvas(frame))
                val center = target.boundsInRoot().center
                return frame.getPixel(center.x.toInt(), center.y.toInt())
            }
            ui.advance(400)
            assertEquals(Color.Red.toArgb(), sample())
            ui.drag(400f, 1400f, 400f, 500f)
            assertEquals(Color.Blue.toArgb(), sample())
        }
    }
}
