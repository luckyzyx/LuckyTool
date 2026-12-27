package com.luckyzyx.luckytool.ui.compose

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import com.itos.coui.layout.CouiPageDefaults
import com.luckyzyx.luckytool.ui.compose.components.ChoiceItem
import com.luckyzyx.luckytool.ui.compose.components.MultiChoiceDialog
import com.luckyzyx.luckytool.ui.compose.pages.ShortcutPinButton
import com.luckyzyx.luckytool.ui.compose.special.PermissionGroup
import com.luckyzyx.luckytool.ui.compose.special.PermissionRowState
import com.luckyzyx.luckytool.ui.theme.AppSettings
import com.luckyzyx.luckytool.ui.theme.AppTheme
import com.luckyzyx.luckytool.ui.theme.ColorMode
import com.luckyzyx.luckytool.ui.theme.LocalUiMode
import com.luckyzyx.luckytool.ui.theme.UiMode
import com.luckyzyx.luckytool.utils.AppPermission
import com.luckyzyx.luckytool.utils.PrefState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "zh-rCN-w411dp-h880dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PermissionAndShortcutTest {
    @Test
    fun `permission rows keep their height and only missing permissions launch actions`() {
        for (mode in UiMode.entries) ComposeGestureHost().use { ui ->
            val state = PrefState.of(ui.activity, "permission-test")
            var statuses by mutableStateOf(mapOf(
                AppPermission.MANAGE_EXTERNAL_STORAGE to PermissionRowState.Granted,
                AppPermission.REQUEST_INSTALL_PACKAGES to PermissionRowState.Request,
                AppPermission.GET_INSTALLED_APPS to PermissionRowState.OpenSettings,
                AppPermission.NOTIFICATION_SERVICE to PermissionRowState.Granted,
            ))
            val requests = mutableListOf<AppPermission>()
            val settings = mutableListOf<AppPermission>()
            var color by mutableStateOf(ColorMode.LIGHT)
            var blocking by mutableStateOf(false)
            ui.setContent {
                CompositionLocalProvider(LocalUiMode provides mode) {
                    AppTheme(AppSettings(colorMode = color, couiContourGlow = false), mode) {
                        val background = if (mode == UiMode.Coui) CouiPageDefaults.themeColors().background
                        else androidx.compose.material3.MaterialTheme.colorScheme.background
                        Box(Modifier.fillMaxSize().background(background)) {
                            PermissionGroup(state, blocking, statuses, { requests += it }, { settings += it })
                        }
                    }
                }
            }
            ui.advance()
            ui.snapshot("permissions-$mode-light")
            assertNull(ui.textNode("检查并授予模块所需的权限"))
            assertNull(ui.textNode("未授予"))
            assertEquals(2, ui.nodes().count { node ->
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "已授予" } == true
            })
            fun centers() = AppPermission.entries.map {
                requireNotNull(ui.textNode(ui.activity.getString(it.labelRes))).boundsInRoot.center.y
            }
            val initial = centers()
            // 两行中心的距离包括 COUI 的 1px 分隔线或 Material 的 2dp 卡片间隔。
            assertEquals(if (mode == UiMode.Coui) 130f else 148f, initial[2] - initial[1], 0f)
            ui.clickText("授权")
            ui.clickText("去设置")
            ui.clickText("应用安装权限")
            ui.clickText("读取应用列表权限")
            assertEquals(List(2) { AppPermission.REQUEST_INSTALL_PACKAGES }, requests)
            assertEquals(List(2) { AppPermission.GET_INSTALLED_APPS }, settings)
            color = ColorMode.DARK
            ui.advance()
            ui.snapshot("permissions-$mode-dark")
            statuses = AppPermission.entries.associateWith { PermissionRowState.Granted }
            ui.advance()
            assertEquals(initial, centers())
            assertNull(ui.textNode("授权"))
            assertNull(ui.textNode("去设置"))
            assertEquals(4, ui.nodes().count { node -> node.config.contains(SemanticsProperties.Disabled) })
            blocking = true
            ui.advance()
            assertNotNull(ui.textNode("需要授予权限"))
        }
    }

    @Test
    fun `shortcut pin has a compact icon and does not toggle the choice`() {
        for (mode in UiMode.entries) ComposeGestureHost().use { ui ->
            val items = listOf(ChoiceItem("one", "模块设置"), ChoiceItem("two", "应用权限"))
            var pinned = ""
            var confirmed: Set<String>? = null
            var color by mutableStateOf(ColorMode.LIGHT)
            ui.setContent {
                CompositionLocalProvider(LocalUiMode provides mode) {
                    AppTheme(AppSettings(colorMode = color, couiContourGlow = false), mode) {
                        MultiChoiceDialog(
                            title = "设置模块快捷方式",
                            items = items,
                            selectedKeys = setOf("two"),
                            onDismiss = {},
                            onConfirm = { confirmed = it },
                            itemActions = { item -> ShortcutPinButton { pinned = item.key } },
                        )
                    }
                }
            }
            ui.advance()
            ui.snapshot("shortcut-$mode-light")
            val pins = ui.nodes().filter {
                it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("固定快捷方式") == true
            }
            assertEquals(2, pins.size)
            assertEquals(40f, pins.first().boundsInRoot.width, 1f)
            ui.clickLabel("固定快捷方式")
            assertEquals("one", pinned)
            color = ColorMode.DARK
            ui.advance()
            ui.snapshot("shortcut-$mode-dark")
            ui.clickText(ui.activity.getString(android.R.string.ok))
            assertEquals(setOf("two"), confirmed)
        }
    }
}
