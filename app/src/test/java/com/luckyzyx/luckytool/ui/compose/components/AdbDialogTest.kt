package com.luckyzyx.luckytool.ui.compose.components

import android.app.Application
import android.content.ClipboardManager
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import com.luckyzyx.luckytool.IAdbDebugController
import com.luckyzyx.luckytool.R
import com.luckyzyx.luckytool.ui.compose.ComposeGestureHost
import com.luckyzyx.luckytool.ui.theme.AppSettings
import com.luckyzyx.luckytool.ui.theme.AppTheme
import com.luckyzyx.luckytool.ui.theme.ColorMode
import com.luckyzyx.luckytool.ui.theme.LocalUiMode
import com.luckyzyx.luckytool.ui.theme.UiMode
import com.luckyzyx.luckytool.utils.PrefState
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
class AdbDialogTest {
    private class Controller(private val port: Int) : IAdbDebugController.Stub() {
        override fun getAdbPort() = port
        override fun getWifiIP() = "192.0.2.123"
        override fun setAdbPort(port: Int) = error("界面检查不应修改调试端口")
        override fun restartAdb() = error("界面检查不应启动调试服务")
    }

    @Test
    fun `the port aligns with the switch label and validation does not affect copying`() {
        ComposeGestureHost().use { ui ->
            val prefs = PrefState.of(ui.activity, "adb-dialog")
            var controller by mutableStateOf<Controller?>(Controller(0))
            var color by mutableStateOf(ColorMode.LIGHT)
            ui.setContent {
                CompositionLocalProvider(LocalUiMode provides UiMode.Coui) {
                    AppTheme(AppSettings(colorMode = color, couiContourGlow = false), UiMode.Coui) {
                        DialogHost(request = controller) { active ->
                            AdbDebugDialog(prefs, active) { controller = null }
                        }
                    }
                }
            }
            ui.advance(600)
            ui.snapshot("adb-edit")
            val copy = ui.activity.getString(R.string.copy)
            val input = ui.nodes().first { it.config.getOrNull(SemanticsActions.SetText) != null }
            val switchTitle = requireNotNull(ui.textNode(ui.activity.getString(R.string.enable_remote_adb_debugging)))
            val label = requireNotNull(ui.textNode(ui.activity.getString(R.string.adb_port)))
            val ok = ui.activity.getString(android.R.string.ok)
            val button = requireNotNull(ui.textNode(ok))
            val density = ui.activity.resources.displayMetrics.density
            assertEquals(switchTitle.boundsInRoot.left, label.boundsInRoot.left, 1f)
            assertEquals(switchTitle.boundsInRoot.left, input.boundsInRoot.left, 1f)
            assertTrue(label.boundsInRoot.top - switchTitle.boundsInRoot.bottom < 28 * density)
            assertTrue(button.boundsInRoot.top - input.boundsInRoot.bottom > 18 * density)
            val edit = requireNotNull(input.config[SemanticsActions.SetText].action)
            assertTrue(edit(AnnotatedString("99999")))
            ui.advance(160)
            val toggle = ui.nodes().single { it.config.contains(SemanticsProperties.ToggleableState) }
            assertTrue(requireNotNull(toggle.config[SemanticsActions.OnClick].action).invoke())
            ui.advance(320)
            assertNotNull(ui.textNode(ui.activity.getString(R.string.adb_port_out_of_range)))
            ui.snapshot("adb-invalid")
            ui.clickText(ok)
            ui.advance(600)
            controller = Controller(65535)
            ui.advance(600)
            val command = "adb connect 192.0.2.123:65535"
            assertNotNull(ui.textNode(command))
            assertNull(ui.textNode(ui.activity.getString(R.string.adb_port_out_of_range)))
            ui.snapshot("adb-copy-light")
            ui.clickLabel(copy)
            val clipboard = ui.activity.getSystemService(ClipboardManager::class.java)
            assertEquals(command, clipboard.primaryClip?.getItemAt(0)?.text?.toString())
            color = ColorMode.DARK
            ui.advance()
            ui.snapshot("adb-copy-dark")
            clipboard.clearPrimaryClip()
            ui.clickText(command)
            assertEquals(command, clipboard.primaryClip?.getItemAt(0)?.text?.toString())
        }
    }
}
