package com.luckyzyx.luckytool.ui.compose.components

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import com.luckyzyx.luckytool.data.MemcConfigPackage
import com.luckyzyx.luckytool.ui.compose.ComposeGestureHost
import com.luckyzyx.luckytool.ui.compose.special.MemcPackageDialog
import com.luckyzyx.luckytool.ui.theme.AppSettings
import com.luckyzyx.luckytool.ui.theme.AppTheme
import com.luckyzyx.luckytool.ui.theme.LocalUiMode
import com.luckyzyx.luckytool.ui.theme.UiMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** MEMC 配置弹窗的版式回归：正文贴到按钮行外沿，顶部留出无标题正文的空白。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "zh-rCN-w411dp-h880dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MemcDialogLayoutTest {
    @Test
    fun `coi input dialog aligns fields with its note and button row and keeps top spacing`() {
        ComposeGestureHost().use { ui ->
            val original = MemcConfigPackage("com.example.player", "60", "1")
            ui.setContent {
                CompositionLocalProvider(LocalUiMode provides UiMode.Coui) {
                    AppTheme(AppSettings(couiContourGlow = false), UiMode.Coui) {
                        DialogHost(visible = true) {
                            MemcPackageDialog(
                                context = ui.activity,
                                initial = original,
                                onDismiss = {},
                                onSave = {},
                                onDelete = {},
                            )
                        }
                    }
                }
            }
            ui.advance(600)
            val density = ui.activity.resources.displayMetrics.density
            val inputs = ui.nodes().filter { it.config.getOrNull(SemanticsActions.SetText) != null }
            assertEquals(3, inputs.size)
            val okLabel = requireNotNull(ui.textNode(ui.activity.getString(android.R.string.ok)))
            // 命中有 Role.Button 的按钮外框节点：点击语义挂在整颗按钮上，bounds 即胶囊外沿；
            // 编辑态按钮行为「移除 | 确定」，正文左右边界应分别与两颗按钮的外沿对齐
            val buttons = ui.nodes().filter { node ->
                node.config.getOrNull(SemanticsProperties.Role) == Role.Button &&
                    kotlin.math.abs(node.boundsInRoot.center.y - okLabel.boundsInRoot.center.y) < 8f
            }
            assertEquals(2, buttons.size)
            val confirmButton = buttons.first { it.boundsInRoot.contains(okLabel.boundsInRoot.center) }
            val dismissButton = buttons.first { it !== confirmButton }
            val tips = ui.nodes().first { node ->
                node.config.getOrNull(SemanticsProperties.Text)
                    ?.any { it.text.startsWith("了解更多参数") } == true
            }
            inputs.forEach { input ->
                assertEquals(dismissButton.boundsInRoot.left, input.boundsInRoot.left, 1f)
                assertEquals(confirmButton.boundsInRoot.right, input.boundsInRoot.right, 1f)
            }
            assertEquals(dismissButton.boundsInRoot.left, tips.boundsInRoot.left, 1f)
            // 弹窗窗口按卡片收口：在包含确认按钮的根节点里取面积最小的那个，其顶边即卡片顶边
            val dialogRoot = ui.nodes().filter { node ->
                node.parent == null && node.boundsInRoot.contains(okLabel.boundsInRoot.center)
            }.minByOrNull { it.boundsInRoot.width * it.boundsInRoot.height }
            val cardTop = requireNotNull(dialogRoot) { "未找到弹窗窗口根节点" }.boundsInRoot.top
            val firstLabel = ui.nodes().first { node ->
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "PackageName" } == true
            }
            // 正文顶部 22dp + 字段小标题上边距 10dp，距卡片顶边至少 30dp
            assertTrue(
                "labelTop=${firstLabel.boundsInRoot.top} cardTop=$cardTop",
                firstLabel.boundsInRoot.top - cardTop >= 30f * density,
            )
            // 正文末尾 16dp + 按钮行上边距 4dp，按钮上方至少留出 16dp
            assertTrue(confirmButton.boundsInRoot.top - tips.boundsInRoot.bottom > 16f * density)
        }
    }
}