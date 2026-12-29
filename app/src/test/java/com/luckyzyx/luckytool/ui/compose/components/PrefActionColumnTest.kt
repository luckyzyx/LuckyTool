package com.luckyzyx.luckytool.ui.compose.components

import android.app.Application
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
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.unit.dp
import com.luckyzyx.luckytool.ui.compose.ComposeGestureHost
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
    fun `action sits between content and footer and scrolls with the page`() {
        ComposeGestureHost().use { ui ->
            val state = PrefState.of(ui.activity, "action-column")
            var long by mutableStateOf(false)
            var clicks = 0
            ui.setContent {
                CompositionLocalProvider(LocalUiMode provides UiMode.Coui) {
                    AppTheme(AppSettings(couiContourGlow = false), UiMode.Coui) {
                        PageScreen(state, Modifier.fillMaxSize()) {
                            custom(key = "action") {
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
            // 长正文先把按钮推到首屏之外，上滑到按钮入屏后再比较滚动前后的位置。
            ui.drag(400f, 1500f, 400f, 500f)
            val scrolled = bounds("恢复默认")
            assertTrue(scrolled.bottom < ui.height)
            assertTrue(bounds("最后一项").bottom < scrolled.top)
            assertTrue(scrolled.bottom < bounds("操作说明").top)
            // 再继续上滑：按钮跟着页面一起上移，而不是停在视口底部不动。
            ui.drag(400f, 1480f, 400f, 200f)
            val end = bounds("恢复默认")
            assertTrue(end.top < scrolled.top - 100f)
            assertTrue(bounds("最后一项").bottom < end.top)
            assertTrue(end.bottom < bounds("操作说明").top)
            ui.clickText("恢复默认")
            assertEquals(1, clicks)
        }
    }
}