package com.luckyzyx.luckytool.ui.compose

import android.app.Application
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.sp
import com.itos.coui.effect.LocalCouiContourGlowEnabled
import com.itos.coui.menu.rememberCouiWindowBackdrop
import com.luckyzyx.luckytool.ui.compose.components.PageScaffold
import com.luckyzyx.luckytool.ui.compose.components.currentUiStyle
import com.luckyzyx.luckytool.ui.shell.LocalShowBottomBarLabels
import com.luckyzyx.luckytool.ui.theme.AppSettings
import com.luckyzyx.luckytool.ui.theme.AppTheme
import com.luckyzyx.luckytool.ui.theme.UiMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "zh-rCN-w411dp-h880dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CouiChromeTest {
    @Test
    fun `large title collapses to the page margin and subpages use the native compact type`() {
        ComposeGestureHost().use { ui ->
            var secondary by mutableStateOf(false)
            ui.setContent {
                AppTheme(AppSettings(), UiMode.Coui) {
                    PageScaffold(
                        title = if (secondary) "主题设置" else "主页",
                        onBack = if (secondary) ({}) else null,
                        collapseEnabled = !secondary,
                    ) { padding ->
                        LazyColumn(Modifier.fillMaxSize(), contentPadding = padding) {
                            items(100) { index -> Text("第 $index 行") }
                        }
                    }
                }
            }
            ui.drag(420f, 1400f, 420f, 600f)
            ui.snapshot("coui-title-compact")
            assertEquals(16f, requireNotNull(ui.textNode("主页")).boundsInRoot.left / 2f, 0.5f)
            secondary = true
            ui.advance()
            val results = mutableListOf<TextLayoutResult>()
            val title = requireNotNull(ui.textNode("主题设置"))
            assertTrue(title.config.getOrNull(SemanticsActions.GetTextLayoutResult)!!.action!!.invoke(results))
            assertEquals(18.sp, results.single().layoutInput.style.fontSize)
            ui.snapshot("coui-title-secondary")
        }
    }

    @Test
    fun `both palettes keep a window source even when contour glow is off`() {
        ComposeGestureHost().use { ui ->
            var dynamic by mutableStateOf(false)
            var glow by mutableStateOf(true)
            ui.setContent {
                AppTheme(AppSettings(couiDynamicColor = dynamic, couiContourGlow = glow), UiMode.Coui) {
                    assertNotNull(rememberCouiWindowBackdrop())
                    assertEquals(glow, LocalCouiContourGlowEnabled.current)
                }
            }
            glow = false
            ui.advance()
            dynamic = true
            ui.advance()
        }
    }

    @Test
    fun `hidden bottom labels keep tab actions accessible`() {
        ComposeGestureHost().use { ui ->
            var labels by mutableStateOf(true)
            var selected by mutableStateOf(MainTab.Home.ordinal)
            ui.setContent {
                CompositionLocalProvider(LocalShowBottomBarLabels provides labels) {
                    AppTheme(AppSettings(), UiMode.Coui) {
                        currentUiStyle().TabsShell(selected, { selected = it }, Modifier.fillMaxSize()) { _, _ -> }
                    }
                }
            }
            assertNotNull(ui.textNode("主页"))
            labels = false
            ui.advance()
            assertNull(ui.textNode("主页"))
            ui.clickLabel("搜索")
            ui.advance()
            assertEquals(MainTab.Search.ordinal, selected)
            ui.snapshot("coui-bottom-without-labels")
        }
    }
}
