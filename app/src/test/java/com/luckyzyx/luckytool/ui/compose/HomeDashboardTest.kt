package com.luckyzyx.luckytool.ui.compose

import android.app.Application
import android.os.Bundle
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.itos.coui.layout.CouiPageDefaults
import com.luckyzyx.luckytool.R
import com.luckyzyx.luckytool.ui.compose.pages.HomeDashboard
import com.luckyzyx.luckytool.ui.compose.pages.HomeDashboardState
import com.luckyzyx.luckytool.ui.shell.FloatingBottomBarStyle
import com.luckyzyx.luckytool.ui.shell.LocalEnableFloatingBottomBar
import com.luckyzyx.luckytool.ui.shell.LocalFloatingBottomBarStyle
import com.luckyzyx.luckytool.ui.theme.AppSettings
import com.luckyzyx.luckytool.ui.theme.ColorMode
import com.luckyzyx.luckytool.ui.theme.LocalUiMode
import com.luckyzyx.luckytool.ui.theme.AppTheme
import com.luckyzyx.luckytool.ui.theme.UiMode
import com.luckyzyx.luckytool.utils.DeviceInfoEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
class HomeDashboardTest {

    companion object {
        private const val model = "realme RMX5200 真我 GT8 Pro"
        private const val rootLine = "Root来源: 3.3.1 (32680)"
        private const val frameworkLine = "框架版本: LSPosed v2.2.1 (7912)"
        private val sample = HomeDashboardState(
            moduleActive = true, moduleVersion = "1.3.5_beta (22848)",
            rootVersion = "Root 来源：3.3.1 (32680)", frameworkVersion = "框架版本：LSPosed v2.2.1 (7912)",
            showNotice = true,
            deviceInfo = listOf(
                DeviceInfoEntry(R.string.model, model),
                DeviceInfoEntry(R.string.system, "Android 17 (37) · OS V17.0.0 (40)"),
                DeviceInfoEntry(R.string.version, "RMX5200_11.C.27_1270_202610051850"),
                DeviceInfoEntry(R.string.product, "RMX5200 RE6030L1 SM8850 24624 B"),
                DeviceInfoEntry(R.string.build_version, "RMX5200_17.0.0.106(CN01) 97 b45da55c"),
                DeviceInfoEntry(R.string.flash, "SKhynix HN8T274EJKX130 A401"),
                DeviceInfoEntry(R.string.home_device_pos, "SAMPLE-PCB-000001"),
                DeviceInfoEntry(R.string.home_device_sas, "SAMPLE-SERIAL-000001 SAMPLE-CHIP-000001"),
            ),
        )
    }

    @Test
    fun `both themes present device values as body text in light and dark appearances`() {
        for (mode in UiMode.entries) {
            for (color in listOf(ColorMode.LIGHT, ColorMode.DARK)) {
                HomeHost(mode, color).use { h ->
                    assertNotNull(h.ui.textNode("模块已激活"))
                    if (mode == UiMode.Coui) {
                        // 状态、设备与操作行均使用 Kit 自带图标槽，正文起点应一致。
                        val inset = with(CouiPageDefaults) { horizontalMargin + rowPadding + iconSize + iconSpacing }
                        val expected = with(Density(2f)) { inset.toPx() }
                        for (label in listOf("模块已激活", "型号", "支持开发")) {
                            assertEquals(label, expected, requireNotNull(h.ui.textNode(label)).boundsInRoot.left, 1f)
                        }
                    }
                    assertNull(h.ui.textNode("RMX5200_17.0.0.106(CN01) 97 b45da55c"))
                    h.scrollTo(model)
                    val body = h.layout(model)
                    assertEquals(FontWeight.Normal, body.layoutInput.style.fontWeight)
                    h.ui.snapshot("home-${mode.name.lowercase()}-${color.name.lowercase()}")
                    assertFalse("$mode ${body.size} paragraph=${body.multiParagraph.width}x${body.multiParagraph.height} lines=${body.lineCount}", body.hasVisualOverflow)
                    h.scrollTo("更多设备信息")
                    h.ui.clickText("更多设备信息")
                    h.ui.advance()
                    h.scrollTo("RMX5200_17.0.0.106(CN01) 97 b45da55c")
                    assertEquals(FontWeight.Normal, h.layout("RMX5200_17.0.0.106(CN01) 97 b45da55c").layoutInput.style.fontWeight)
                    h.ui.snapshot("home-${mode.name.lowercase()}-${color.name.lowercase()}-details")
                }
            }
        }
    }

    @Test
    fun `home actions remain available and expansion survives theme changes and recreation`() {
        val saved: Bundle
        // 弹层断言跑在 material 外观下：COUI 菜单在 SDK≥34 用 Mesh 画阴影，Robolectric 构造即抛
        // IllegalArgumentException: MeshSpecification construction failed；COUI 页面渲染由其余用例覆盖。
        HomeHost(UiMode.Material, ColorMode.LIGHT, update = true).use { h ->
            // 重启键先弹菜单，选中「重启系统」才回传动作
            h.ui.clickLabel(h.ui.activity.getString(R.string.menu_reboot))
            h.ui.advance()
            h.ui.clickText(h.ui.activity.getString(R.string.reboot))
            h.ui.advance()
            h.ui.clickLabel(h.ui.activity.getString(R.string.about_title))
            assertEquals(1, h.restart)
            assertEquals("reboot", h.restartAction)
            assertEquals(1, h.about)
            h.longClick("模块已激活")
            assertEquals(1, h.status)
            h.scrollTo("检测到新版本!")
            h.ui.clickText("检测到新版本!")
            assertEquals(1, h.update)
            h.scrollTo(model)
            h.longClick(model)
            assertEquals(1, h.copy)
            h.scrollTo("更多设备信息")
            h.ui.clickText("更多设备信息")
            h.ui.advance()
            h.scrollTo(frameworkLine)
            assertNotNull(h.ui.textNode(rootLine))
            h.mode = UiMode.Coui
            h.ui.advance()
            h.scrollTo("收起详细信息")
            assertNotNull(h.ui.textNode("收起详细信息"))
            h.ui.clickText("收起详细信息")
            h.ui.advance()
            h.scrollTo("支持开发")
            assertNotNull(h.ui.textNode("忆清鸣 · luckyzyx · ItosEO"))
            h.ui.clickText("支持开发")
            h.longClick("支持开发")
            assertEquals(1, h.donate)
            assertEquals(1, h.donateMethods)
            h.scrollTo("更多设备信息")
            h.ui.clickText("更多设备信息")
            h.ui.advance()
            saved = h.ui.saveAndClose()
        }
        HomeHost(UiMode.Material, ColorMode.LIGHT, saved = saved, update = true).use { h ->
            h.scrollTo("收起详细信息")
            assertNotNull(h.ui.textNode("收起详细信息"))
        }
    }

    @Test
    fun `device rows toggle details expansion in both themes`() {
        val buildValue = "RMX5200_17.0.0.106(CN01) 97 b45da55c"
        val flashValue = "SKhynix HN8T274EJKX130 A401"
        for (mode in UiMode.entries) {
            HomeHost(mode, ColorMode.LIGHT).use { h ->
                assertNull(h.ui.textNode(buildValue))
                // 点击主区设备参数即可展开明细
                h.scrollTo(model)
                h.ui.clickText(model)
                h.ui.advance()
                h.scrollTo(buildValue)
                assertNotNull(h.ui.textNode(buildValue))
                // 点击已展开的明细行同样可以折叠
                h.ui.clickText(buildValue)
                h.ui.advance()
                assertNull(h.ui.textNode(buildValue))
                // 底部切换文案展开后，再点主区设备参数也能折叠
                h.scrollTo("更多设备信息")
                h.ui.clickText("更多设备信息")
                h.ui.advance()
                h.scrollTo(flashValue)
                assertNotNull(h.ui.textNode(flashValue))
                h.scrollTo(model)
                h.ui.clickText(model)
                h.ui.advance()
                assertNull(h.ui.textNode(flashValue))
                // 卡片可点后长按仍转发复制设备信息
                h.longClick(model)
                assertEquals(1, h.copy)
            }
        }
    }

    @Test
    fun `inactive and loading states remain readable with large text on narrow RTL screens`() {
        for (mode in UiMode.entries) {
            HomeHost(mode, ColorMode.DARK, width = 720, fontScale = 1.4f, rtl = true).use { h ->
                h.data = h.data.copy(moduleActive = false, deviceInfo = null, rootVersion = null, frameworkVersion = null)
                h.ui.advance()
                assertNotNull(h.ui.textNode(h.ui.activity.getString(R.string.module_is_disabled)))
                h.scrollTo("正在读取设备信息…")
                assertNotNull(h.ui.textNode("正在读取设备信息…"))
                assertNull(h.ui.textNode("更多设备信息"))
                h.data = sample.copy(moduleActive = false)
                h.ui.advance()
                h.scrollTo(model)
                assertFalse(h.layout(model).hasVisualOverflow)
                val bounds = h.ui.textNode(model)!!.boundsInRoot
                assertTrue(bounds.left >= 0 && bounds.right <= 720)
                h.ui.snapshot("home-${mode.name.lowercase()}-large-rtl")
                h.scrollTo("支持开发")
                assertFalse(h.layout("忆清鸣 · luckyzyx · ItosEO").hasVisualOverflow)
                h.ui.clickText("支持开发")
                assertEquals(1, h.donate)
            }
        }
    }

    @Test
    fun `Coui active status stays readable with large text and dynamic colors`() {
        for (color in listOf(ColorMode.LIGHT, ColorMode.DARK, ColorMode.MONET_LIGHT, ColorMode.MONET_DARK)) {
            HomeHost(UiMode.Coui, color, width = 720, fontScale = 1.4f, rtl = true).use { h ->
                val version = "${h.ui.activity.getString(R.string.version)}: 1.3.5_beta (22848)"
                val framework = "${h.ui.activity.getString(R.string.framework_version)} LSPosed v2.2.1 (7912)"
                assertFalse(h.layout(version).hasVisualOverflow)
                assertFalse(h.layout(framework).hasVisualOverflow)
                assertTrue(h.ui.textNode(version)!!.boundsInRoot.bottom <= h.ui.textNode(framework)!!.boundsInRoot.top)
                h.longClick("模块已激活")
                assertEquals(1, h.status)
                h.ui.snapshot("home-status-${color.name.lowercase()}-large-rtl")
            }
        }
    }

    @Test
    fun `build type badge sits after module status and long version stays on one line on narrow screens`() {
        for (mode in UiMode.entries) {
            for (buildType in listOf("DEBUG", "RELEASE")) {
                for (moduleVersion in listOf("1.3.5_beta (22848)", "1.3.5_beta_ci2612051454 (24512)")) {
                    HomeHost(mode, ColorMode.LIGHT, width = 720, fontScale = 1f).use { h ->
                        h.data = sample.copy(moduleVersion = moduleVersion, buildType = buildType)
                        h.ui.advance()
                        val status = h.ui.activity.getString(R.string.module_isactivated)
                        val version = "${h.ui.activity.getString(R.string.version)}: $moduleVersion"
                        val versionNode = h.ui.textNode(version)!!
                        val statusNode = requireNotNull(h.ui.textNode(status)) { "Missing $status in $mode" }
                        val badge = requireNotNull(h.ui.textNode(buildType)) { "Missing $buildType badge in $mode" }
                        // 100% 字体缩放下，360dp 窄屏的本地与 CI 版本行都不应折行；徽标在模块状态文字之后同一行。
                        assertEquals(1, h.layout(version).lineCount)
                        assertEquals(1, h.layout(buildType).lineCount)
                        assertTrue(badge.boundsInRoot.right <= 720f)
                        assertTrue(badge.boundsInRoot.left >= statusNode.boundsInRoot.right)
                        assertTrue(badge.boundsInRoot.bottom > statusNode.boundsInRoot.top)
                        assertTrue(badge.boundsInRoot.top < statusNode.boundsInRoot.bottom)
                        // 徽标随模块状态行位于版本行上方，版本行不再与徽标共用一行。
                        assertTrue(badge.boundsInRoot.bottom <= versionNode.boundsInRoot.top)
                    }
                }
            }
        }
    }

    private class HomeHost(
        mode: UiMode,
        color: ColorMode,
        saved: Bundle? = null,
        width: Int = 822,
        fontScale: Float = 1f,
        rtl: Boolean = false,
        update: Boolean = false,
    ) : AutoCloseable {
        val ui = ComposeGestureHost(saved, width)
        var mode by mutableStateOf(mode)
        var data by mutableStateOf(sample.copy(updateVersion = if (update) "1.3.6 (22900)" else null))
        var restart = 0
        var restartAction: String? = null
        var about = 0
        var status = 0
        var update = 0
        var copy = 0
        var donate = 0
        var donateMethods = 0

        init {
            ui.setContent {
                CompositionLocalProvider(
                    LocalDensity provides Density(2f, fontScale),
                    LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
                    LocalUiMode provides this.mode,
                    LocalEnableFloatingBottomBar provides (this.mode == UiMode.Material),
                    LocalFloatingBottomBarStyle provides FloatingBottomBarStyle.LiquidGlass,
                ) {
                    AppTheme(AppSettings(colorMode = color, dynamicColor = false), uiMode = this.mode) {
                        val pager = rememberMainPagerState(rememberPagerState(initialPage = 2) { 5 })
                        MainTabs(pager, isActive = true) { tab, _ ->
                            if (tab == MainTab.Home) {
                                HomeDashboard(
                                    state = data,
                                    onRestart = { restartAction = it; restart++ },
                                    onAbout = { about++ }, onUpdate = { this.update++ },
                                    onStatusLongClick = { status++ }, onCopyDeviceInfo = { copy++ },
                                    onDonate = { donate++ }, onDonateMethods = { donateMethods++ }, onOpenNotice = {},
                                )
                            } else Text(tab.name)
                        }
                    }
                }
            }
            ui.advance()
        }

        fun scrollTo(text: String) {
            repeat(15) {
                val node = ui.textNode(text)
                if (node != null && node.boundsInRoot.top in 180f..1300f) return
                val up = node != null && node.boundsInRoot.top < 180f
                ui.drag(360f, if (up) 500f else 1400f, 360f, if (up) 1250f else 500f)
            }
            check(ui.textNode(text) != null) { "Missing $text" }
        }

        fun layout(text: String): TextLayoutResult {
            val results = mutableListOf<TextLayoutResult>()
            check(ui.textNode(text)!!.config.getOrNull(SemanticsActions.GetTextLayoutResult)!!.action!!.invoke(results))
            return results.single()
        }

        fun longClick(text: String) {
            var node = requireNotNull(ui.textNode(text))
            while (node.config.getOrNull(SemanticsActions.OnLongClick)?.action == null) {
                node = requireNotNull(node.parent)
            }
            check(node.config.getOrNull(SemanticsActions.OnLongClick)!!.action!!.invoke())
        }

        override fun close() = ui.close()
    }
}