package com.luckyzyx.luckytool.ui.compose

import android.app.Application
import android.os.Bundle
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import com.luckyzyx.luckytool.ui.compose.pages.ThemeScreen
import com.luckyzyx.luckytool.ui.shell.FloatingBottomBarStyle
import com.luckyzyx.luckytool.ui.shell.LocalFloatingBottomBarStyle
import com.luckyzyx.luckytool.ui.shell.LocalEnableBlur
import com.luckyzyx.luckytool.ui.shell.LocalShowBottomBarLabels
import com.luckyzyx.luckytool.ui.shell.ShellSettingsController
import com.luckyzyx.luckytool.ui.theme.ColorMode
import com.luckyzyx.luckytool.ui.theme.AppTheme
import com.luckyzyx.luckytool.ui.theme.ThemeController
import com.luckyzyx.luckytool.ui.theme.UiMode
import com.luckyzyx.luckytool.utils.SettingsPrefs
import com.luckyzyx.luckytool.utils.appPrefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "zh-rCN-w411dp-h880dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ThemeGesturesTest {
    /** 实际操作缩放滑条，检查两种外观的显示、偏好与应用密度同步，系统字体缩放不变。 */
    @Test
    fun `both appearances start at system size and return to it when the slider reads 100 percent`() {
        for (mode in UiMode.entries) {
            val system = Density(2f, fontScale = 1.3f)
            ThemeHost(mode, ColorMode.LIGHT, systemDensity = system).use { h ->
                assertSame(system, h.appliedDensity)
                h.scrollTo("100%")
                h.setPageScale(0.90f)
                assertNotNull(h.ui.textNode("90%"))
                assertEquals(1.8f, h.appliedDensity.density, 0.0001f)
                assertEquals(system.fontScale, h.appliedDensity.fontScale, 0f)
                h.setPageScale(0.998f)
                assertSame(system, h.appliedDensity)
                val prefs = h.ui.activity.appPrefs(SettingsPrefs)
                assertEquals(1f, prefs.getFloat(ShellSettingsController.KEY_PAGE_SCALE, 0f), 0f)
                // 放大后末行可能被推到视口外，重新滚到缩放行检查当前读数。
                h.scrollTo("100%")
            }
        }
    }

    @Test
    // 需要「低于预测性返回 API」的系统环境，返回手势才以开关呈现而不是系统提示。
    @Config(sdk = [32])
    fun `both appearances expose working gesture preferences below the predictive back API level`() {
        for (mode in UiMode.entries) {
            for (color in listOf(ColorMode.LIGHT, ColorMode.DARK)) {
                ThemeHost(mode, color).use { h ->
                    h.scrollTo("悬浮底栏")
                    assertNull("Below the predictive back API the switch is not offered", h.ui.textNode("预测性返回手势"))
                    assertNull("Pager gesture modes were removed", h.ui.textNode("页面切换手势"))
                    h.ui.snapshot("theme-${mode.name.lowercase()}-${color.name.lowercase()}")
                    assertFalse("These preferences must not recreate the activity", h.ui.activity.isChangingConfigurations)
                }
            }
        }
    }

    @Test
    @Config(sdk = [35])
    fun `supported Android shows predictive back and no pager gesture picker`() {
        for (mode in UiMode.entries) {
            ThemeHost(mode, ColorMode.LIGHT).use { h ->
                h.scrollTo("预测性返回手势")
                assertNotNull(h.ui.textNode("预测性返回手势"))
                assertNull("Pager gesture modes were removed", h.ui.textNode("页面切换手势"))
            }
        }
    }

    @Test
    fun `floating styles are revealed by the switch and persist with independent global blur`() {
        val saved: Bundle
        ThemeHost(UiMode.Material, ColorMode.LIGHT).use { h ->
            h.scrollTo("悬浮底栏")
            assertNull(h.ui.textNode("悬浮底栏样式"))
            h.ui.clickText("悬浮底栏")
            h.ui.advance()
            h.scrollTo("悬浮底栏样式")
            for ((style, label) in listOf(
                FloatingBottomBarStyle.LiquidGlass to "液态玻璃",
                FloatingBottomBarStyle.Classic to "经典",
                FloatingBottomBarStyle.LiquidGlass to "液态玻璃",
            )) {
                h.ui.clickText("悬浮底栏样式")
                h.ui.advance()
                h.ui.snapshot("theme-floating-style-menu")
                h.ui.clickText(label)
                h.ui.advance()
                assertEquals(style, h.floatingStyle)
                assertEquals(style, ShellSettingsController.get(h.ui.activity).floatingBottomBarStyle)
                assertFalse("Style choice must not turn on global blur", h.blur)
            }
            h.ui.clickText("模糊")
            h.ui.advance()
            assertTrue(h.blur)
            assertEquals(FloatingBottomBarStyle.LiquidGlass, h.floatingStyle)
            h.ui.snapshot("theme-floating-style-selected")
            saved = h.ui.saveAndClose()
        }
        ThemeHost(UiMode.Material, ColorMode.LIGHT, saved).use { h ->
            assertEquals(FloatingBottomBarStyle.LiquidGlass, h.floatingStyle)
            assertTrue(h.blur)
            assertTrue(ShellSettingsController.get(h.ui.activity).enableFloatingBottomBar)
        }
    }

    @Test
    fun `coui owns its bottom navigation so the floating bar settings are hidden`() {
        ThemeHost(UiMode.Coui, ColorMode.LIGHT).use { h ->
            repeat(8) { h.ui.drag(420f, 1400f, 420f, 650f) }
            assertNull(h.ui.textNode("悬浮底栏"))
            assertNull(h.ui.textNode("悬浮底栏样式"))
            h.ui.snapshot("theme-coui-without-floating-bar")
        }
    }

    @Test
    fun `bottom labels default on and change independently of category colors across recreation`() {
        val saved: Bundle
        ThemeHost(UiMode.Coui, ColorMode.LIGHT).use { h ->
            h.scrollTo("显示底栏标签")
            val colors = requireNotNull(h.ui.textNode("多彩分类图标")).boundsInRoot
            val labels = requireNotNull(h.ui.textNode("显示底栏标签")).boundsInRoot
            assertTrue(colors.bottom < labels.top)
            assertEquals(colors.left, labels.left, 0.5f)
            assertTrue(h.showLabels)
            h.ui.clickText("显示底栏标签")
            h.ui.advance()
            assertFalse(h.showLabels)
            val settings = ShellSettingsController.get(h.ui.activity)
            assertFalse(settings.showBottomBarLabels)
            assertTrue(settings.categoryBadgeColors)
            h.ui.snapshot("theme-labels-off")
            saved = h.ui.saveAndClose()
        }
        ThemeHost(UiMode.Coui, ColorMode.DARK, saved).use { h ->
            assertFalse(h.showLabels)
            h.scrollTo("显示底栏标签")
            h.ui.clickText("显示底栏标签")
            h.ui.advance()
            assertTrue(h.showLabels)
        }
        ThemeHost(UiMode.Material, ColorMode.LIGHT).use { h ->
            h.scrollTo("悬浮底栏")
            assertNull(h.ui.textNode("显示底栏标签"))
        }
    }

    private class ThemeHost(
        mode: UiMode,
        color: ColorMode,
        saved: Bundle? = null,
        systemDensity: Density = Density(2f),
    ) : AutoCloseable {
        val ui = ComposeGestureHost(saved)
        /** 主题实际给界面提供的密度。 */
        lateinit var appliedDensity: Density
        var floatingStyle = FloatingBottomBarStyle.Classic
        var blur = false
        var showLabels = false

        init {
            if (saved == null) {
                ui.activity.appPrefs(SettingsPrefs).edit().clear()
                    .putString(ThemeController.KEY_UI_MODE, mode.value)
                    .putString("dark_theme", color.value.toString())
                    .putBoolean("use_dynamic_color", false)
                    .commit()
            }
            ui.setContent {
                CompositionLocalProvider(LocalDensity provides systemDensity) {
                    AppTheme {
                        val density = LocalDensity.current
                        val style = LocalFloatingBottomBarStyle.current
                        val blurEnabled = LocalEnableBlur.current
                        val labels = LocalShowBottomBarLabels.current
                        SideEffect {
                            appliedDensity = density
                            floatingStyle = style
                            blur = blurEnabled
                            showLabels = labels
                        }
                        androidx.compose.material3.Scaffold(contentWindowInsets = WindowInsets(0, 0, 0, 0)) {
                            ThemeScreen(onBack = {})
                        }
                    }
                }
            }
            ui.advance()
        }

        /** 走滑条的无障碍操作，覆盖松手写入和主题重组。 */
        fun setPageScale(value: Float) {
            val change = ui.nodes().firstNotNullOf { it.config.getOrNull(SemanticsActions.SetProgress)?.action }
            assertTrue(change(value))
            ui.advance()
        }

        fun scrollTo(text: String) {
            repeat(8) {
                val node = ui.textNode(text)
                if (node != null && node.boundsInRoot.top in 250f..1200f) return
                ui.drag(420f, 1400f, 420f, 650f)
            }
            check(ui.textNode(text) != null) { "Could not scroll to $text" }
        }

        override fun close() = ui.close()
    }
}
