package com.luckyzyx.luckytool.ui.compose

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import com.luckyzyx.luckytool.data.AppVerInfo
import com.luckyzyx.luckytool.ui.theme.AppSettings
import com.luckyzyx.luckytool.ui.theme.AppTheme
import com.luckyzyx.luckytool.ui.theme.LocalUiMode
import com.luckyzyx.luckytool.ui.theme.UiMode
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
class VersionInfoTableTest {
    private val app = AppVerInfo("相机 | 测试", "com.example.camera", "17.0.5", 4_294_967_296L, "a4cf1")

    @Test
    fun `columns preserve literal app labels and long version codes without empty commit brackets`() {
        for (mode in UiMode.entries) {
            ComposeGestureHost().use { ui ->
                ui.setContent {
                    CompositionLocalProvider(LocalUiMode provides mode) {
                        AppTheme(appSettings = AppSettings(), uiMode = mode) {
                            VersionInfoTable(listOf(app, AppVerInfo("设置", "com.android.settings", "", 37, "")))
                        }
                    }
                }
                val name = requireNotNull(ui.textNode(app.name)).boundsInRoot
                val version = requireNotNull(ui.textNode(app.versionName)).boundsInRoot
                assertTrue(name.right <= version.left)
                assertNotNull(ui.textNode(app.packName))
                assertNotNull(ui.textNode("4294967296 · a4cf1"))
                assertNotNull(ui.textNode("—"))
                assertNotNull(ui.textNode("37"))
            }
        }
    }

    @Test
    fun `coui table scrolls independently of column headings and returns to the first row`() {
        val versions = List(15) { index -> app.copy(name = "应用 $index", packName = "com.example.app$index") }
        ComposeGestureHost(height = 750).use { ui ->
            ui.setContent {
                AppTheme(AppSettings(), UiMode.Coui) { VersionInfoTable(versions) }
            }
            val header = requireNotNull(ui.textNode("应用名")).boundsInRoot
            val first = requireNotNull(ui.textNode("应用 0")).boundsInRoot
            assertNull(ui.textNode("应用 14"))
            ui.drag(460f, 620f, 460f, 140f)
            assertNull(ui.textNode("应用 0"))
            assertEquals(header, requireNotNull(ui.textNode("应用名")).boundsInRoot)
            repeat(2) { ui.drag(460f, 100f, 460f, 700f) }
            assertEquals(first, requireNotNull(ui.textNode("应用 0")).boundsInRoot)
            ui.snapshot("version-table-restored")
        }
    }

    @Test
    fun `narrow layout gives the package its own line above the full version`() {
        val entry = app.copy(packName = "com.example.camera.extension.provider")
        for (mode in UiMode.entries) {
            ComposeGestureHost(width = 640).use { ui ->
                ui.setContent {
                    CompositionLocalProvider(
                        LocalUiMode provides mode,
                        LocalDensity provides Density(2f, fontScale = 1.4f),
                    ) {
                        AppTheme(appSettings = AppSettings(), uiMode = mode) {
                            VersionInfoTable(listOf(entry))
                        }
                    }
                }
                assertNull(ui.textNode("应用名"))
                val pkg = requireNotNull(ui.textNode(entry.packName)).boundsInRoot
                val version = requireNotNull(ui.textNode("版本 17.0.5 · 4294967296 · a4cf1")).boundsInRoot
                assertTrue(pkg.bottom <= version.top)
                assertTrue(version.left >= 0f && version.right <= ui.width)
            }
        }
    }
}
