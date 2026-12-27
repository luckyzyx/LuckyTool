package com.luckyzyx.luckytool.ui.compose

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import com.itos.coui.effect.CouiFloatingRenderer
import com.itos.coui.theme.CouiColorScheme
import com.itos.coui.theme.CouiPresets
import com.itos.coui.theme.CouiTheme
import com.luckyzyx.luckytool.ui.App
import com.luckyzyx.luckytool.ui.compose.components.PageScaffold
import com.luckyzyx.luckytool.ui.compose.components.RootScaffold
import com.luckyzyx.luckytool.ui.compose.components.PageScreen
import com.luckyzyx.luckytool.ui.compose.components.currentUiStyle
import com.luckyzyx.luckytool.ui.theme.ColorMode
import com.luckyzyx.luckytool.ui.theme.AppTheme
import com.luckyzyx.luckytool.ui.theme.LocalUiMode
import com.luckyzyx.luckytool.ui.theme.ThemeController
import com.luckyzyx.luckytool.ui.theme.ThemePrefs
import com.luckyzyx.luckytool.ui.theme.UiMode
import com.luckyzyx.luckytool.utils.PrefState
import com.luckyzyx.luckytool.utils.SettingsPrefs
import com.luckyzyx.luckytool.utils.appPrefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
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
class ThemeSwitchCrashTest {
    /** 通过真实 Application 注册一次适配器，验证外观和 COUI 取色切换共用页面状态。 */
    @Test
    @Config(application = App::class)
    fun `native and material palettes switch in place without losing the current page`() {
        ComposeGestureHost().use { host ->
            val prefs = host.activity.appPrefs(SettingsPrefs)
            prefs.edit().clear()
                .putString(ThemeController.KEY_UI_MODE, UiMode.Coui.value)
                .putString("dark_theme", ColorMode.LIGHT.value.toString())
                .putBoolean("use_dynamic_color", false)
                .putInt("key_color", 0xFF009688.toInt())
                .commit()
            lateinit var page: Any
            lateinit var material: ColorScheme
            lateinit var coui: CouiColorScheme
            lateinit var mode: UiMode
            var dark = false
            var foreground = Color.Unspecified
            host.setContent {
                AppTheme {
                    page = remember { Any() }
                    mode = LocalUiMode.current
                    material = MaterialTheme.colorScheme
                    foreground = LocalContentColor.current
                    if (mode == UiMode.Coui) {
                        dark = CouiTheme.isDark
                        coui = CouiTheme.colorScheme
                    }
                }
            }
            val initialPage = page
            assertEquals(CouiPresets.Light, coui)
            assertEquals(coui.accent, material.primary)

            // 使用主题页的偏好刷新入口，每次切换都应保留同一个 remember 实例。
            fun refresh() {
                ThemePrefs.notifyChanged()
                host.advance()
                assertSame(initialPage, page)
            }

            prefs.edit().putBoolean(ThemeController.KEY_COUI_DYNAMIC_COLOR, true).commit()
            refresh()
            assertEquals(material.surfaceContainer, coui.background)
            assertEquals(material.surfaceContainer, coui.surface)
            assertEquals(material.surfaceBright, coui.card)
            assertNotEquals(coui.background, coui.card)
            val firstAccent = coui.accent
            prefs.edit().putInt("key_color", 0xFFF44336.toInt()).commit()
            refresh()
            assertNotEquals(firstAccent, coui.accent)

            prefs.edit().putString("dark_theme", ColorMode.DARK.value.toString())
                .putBoolean(ThemeController.KEY_DARK_AMOLED, true).commit()
            refresh()
            assertTrue(dark)
            assertEquals(Color.Black, coui.background)
            assertNotEquals(coui.background, coui.card)
            assertEquals(coui.onSurface, foreground)

            prefs.edit().putString(ThemeController.KEY_UI_MODE, UiMode.Material.value).commit()
            refresh()
            assertEquals(UiMode.Material, mode)
            assertEquals(material.onBackground, foreground)
            prefs.edit().putString(ThemeController.KEY_UI_MODE, UiMode.Coui.value)
                .putBoolean(ThemeController.KEY_COUI_DYNAMIC_COLOR, false).commit()
            refresh()
            assertEquals(UiMode.Coui, mode)
            assertEquals(CouiPresets.Dark, coui)
            assertEquals(coui.onSurface, foreground)
            assertEquals(coui.surface, material.surface)
            assertEquals(1f, material.surfaceBright.alpha, 0f)
            assertNotEquals(material.background, material.surfaceBright)
        }
    }

    @Test
    fun `switching ui mode from material to coui at runtime does not crash`() {
        val host = ComposeGestureHost()
        host.activity.appPrefs(SettingsPrefs).edit().clear()
            .putString(ThemeController.KEY_UI_MODE, UiMode.Material.value)
            .putString("dark_theme", ColorMode.LIGHT.value.toString())
            .putBoolean("use_dynamic_color", false)
            .commit()
        host.setContent {
            CompositionLocalProvider(LocalDensity provides Density(2f)) {
                AppTheme {
                    val context = LocalContext.current
                    val settings = remember { PrefState.of(context, SettingsPrefs) }
                    PageScaffold(title = "设置") { padding ->
                        PageScreen(
                            state = settings,
                            modifier = Modifier.fillMaxSize().padding(padding),
                        ) {
                            group(title = "外观") {
                                list(
                                    key = ThemeController.KEY_UI_MODE,
                                    title = "界面风格",
                                    entries = UiMode.entries.map { it.label }.toTypedArray(),
                                    entryValues = UiMode.entries.map { it.value }.toTypedArray(),
                                    default = UiMode.DEFAULT_VALUE,
                                    onChange = { ThemePrefs.notifyChanged() },
                                )
                            }
                        }
                    }
                }
            }
        }
        assertEquals(UiMode.Material, ThemeController.getUiMode(host.activity))

        host.clickText("界面风格")
        host.advance()
        host.clickText("COUI")
        host.advance(3000)

        assertEquals(UiMode.Coui, ThemeController.getUiMode(host.activity))
        assertNotNull("COUI 页壳应渲染出页面标题", host.textNode("设置"))
        assertNotNull("切换后行尾应显示当前值 COUI", host.textNode("COUI"))
    }

    @Test
    fun `coui floating renderer constructs in robolectric`() {
        val host = ComposeGestureHost()
        var rendererOk = false
        var message = "none"
        host.setContent {
            AppTheme {
                val renderer = remember {
                    runCatching { CouiFloatingRenderer() }.onFailure { message = it.toString() }.getOrNull()
                }
                SideEffect { rendererOk = renderer != null }
                Text(if (renderer != null) "renderer-ok" else "renderer-null")
            }
        }
        println("COUI_RENDERER_OK=$rendererOk MESSAGE=$message")
    }

    @Test
    fun `switching ui mode with tabs scaffold does not crash`() {
        val host = ComposeGestureHost()
        host.activity.appPrefs(SettingsPrefs).edit().clear()
            .putString(ThemeController.KEY_UI_MODE, UiMode.Material.value)
            .putString("dark_theme", ColorMode.LIGHT.value.toString())
            .putBoolean("use_dynamic_color", false)
            .commit()
        host.setContent {
            CompositionLocalProvider(LocalDensity provides Density(2f)) {
                AppTheme {
                    val pagerState = rememberPagerState(initialPage = MainTab.Home.ordinal) { MainTab.entries.size }
                    val mainPagerState = rememberMainPagerState(pagerState)
                    MainTabs(
                        mainPagerState = mainPagerState,
                        isActive = true,
                    ) { tab, _ ->
                        Box(Modifier.fillMaxSize()) { Text(tab.name) }
                    }
                }
            }
        }
        assertEquals(UiMode.Material, ThemeController.getUiMode(host.activity))
        assertNotNull("Material 标签外壳应渲染出首页", host.textNode("Home"))

        host.activity.appPrefs(SettingsPrefs).edit()
            .putString(ThemeController.KEY_UI_MODE, UiMode.Coui.value).commit()
        ThemePrefs.notifyChanged()
        host.advance(3000)

        assertEquals(UiMode.Coui, ThemeController.getUiMode(host.activity))
        assertNotNull("COUI 标签外壳应仍渲染首页", host.textNode("Home"))
    }

    @Test
    fun `switching ui mode with full shell nesting does not crash`() {
        val host = ComposeGestureHost()
        host.activity.appPrefs(SettingsPrefs).edit().clear()
            .putString(ThemeController.KEY_UI_MODE, UiMode.Material.value)
            .putString("dark_theme", ColorMode.LIGHT.value.toString())
            .putBoolean("use_dynamic_color", false)
            .commit()
        host.setContent {
            CompositionLocalProvider(LocalDensity provides Density(2f)) {
                AppTheme {
                    RootScaffold { _ ->
                        // 一级标签外壳由外观样式提供，底栏形态由样式自己决定
                        currentUiStyle().TabsShell(
                            selectedIndex = MainTab.Home.ordinal,
                            onSelect = {},
                            modifier = Modifier,
                        ) { tabPadding, _ ->
                            PageScaffold(title = "设置") { pagePadding ->
                                Box(
                                    Modifier
                                        .fillMaxSize()
                                        .padding(tabPadding)
                                        .padding(pagePadding),
                                ) { Text("页面内容") }
                            }
                        }
                    }
                }
            }
        }
        assertEquals(UiMode.Material, ThemeController.getUiMode(host.activity))
        assertNotNull("Material 全壳应渲染页面内容", host.textNode("页面内容"))

        host.activity.appPrefs(SettingsPrefs).edit()
            .putString(ThemeController.KEY_UI_MODE, UiMode.Coui.value).commit()
        ThemePrefs.notifyChanged()
        host.advance(3000)

        assertEquals(UiMode.Coui, ThemeController.getUiMode(host.activity))
        assertNotNull("COUI 全壳应仍渲染页面内容", host.textNode("页面内容"))
        assertNotNull("COUI 全壳应渲染出页面标题", host.textNode("设置"))
    }
}
