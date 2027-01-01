package com.luckyzyx.luckytool.ui.compose.components

import android.app.Application
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inspector.WindowInspector
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.window.DialogWindowProvider
import com.itos.coui.diagnostic.CouiRenderDiagnostics
import com.luckyzyx.luckytool.R
import com.luckyzyx.luckytool.data.MemcConfigPackage
import com.luckyzyx.luckytool.ui.compose.ComposeGestureHost
import com.luckyzyx.luckytool.ui.compose.special.MemcPackageDialog
import com.luckyzyx.luckytool.ui.theme.AppSettings
import com.luckyzyx.luckytool.ui.theme.AppTheme
import com.luckyzyx.luckytool.ui.theme.LocalUiMode
import com.luckyzyx.luckytool.ui.theme.UiMode
import com.luckyzyx.luckytool.utils.DonateUtils
import com.luckyzyx.luckytool.utils.PrefState
import org.junit.Assert.assertEquals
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
class DialogHostTest {
    @Test
    fun `closing retains the COUI window without actions and reopening uses the latest request`() {
        for (mode in UiMode.entries) ComposeGestureHost().use { ui ->
            var request by mutableStateOf<String?>(null)
            val confirmed = mutableListOf<String>()
            ui.setContent {
                CompositionLocalProvider(LocalUiMode provides mode) {
                    AppTheme(AppSettings(couiContourGlow = false), mode) {
                        DialogHost(request = request) { target ->
                            currentDialogStyle().Alert(
                                title = target,
                                onDismissRequest = { request = null },
                                confirmLabel = "提交",
                                onConfirm = { confirmed += target; request = null },
                            )
                        }
                    }
                }
            }
            val initial = WindowInspector.getGlobalWindowViews().toSet()
            request = "第一项"
            ui.advance(600)
            val first = (WindowInspector.getGlobalWindowViews() - initial).single()
            ui.clickText("提交")
            ui.advance(48)
            assertNull(ui.textNode("提交"))
            val closing = WindowInspector.getGlobalWindowViews() - initial
            if (mode == UiMode.Coui) assertSame(first, closing.single()) else assertEquals(0, closing.size)

            request = "第二项"
            ui.advance(600)
            if (mode == UiMode.Coui) assertSame(first, (WindowInspector.getGlobalWindowViews() - initial).single())
            assertNotNull(ui.textNode("第二项"))
            ui.clickText("提交")
            ui.advance(600)
            assertEquals(listOf("第一项", "第二项"), confirmed)
            assertEquals(initial, WindowInspector.getGlobalWindowViews().toSet())
        }
    }

    @Test
    fun `both input variants keep their window through exit and submit only on confirmation`() {
        for (lines in listOf(1, 3)) ComposeGestureHost().use { ui ->
            val prefs = PrefState.of(ui.activity, "dialog-input-$lines")
            val changes = mutableListOf<String>()
            val value = if (lines == 1) "新值" else "第一行\n第二行"
            ui.setContent {
                CompositionLocalProvider(LocalUiMode provides UiMode.Coui) {
                    AppTheme(AppSettings(couiContourGlow = false), UiMode.Coui) {
                        PageScreen(state = prefs) {
                            editText("field", "编辑", default = "原值", maxLines = lines) { changes += it }
                        }
                    }
                }
            }
            val initial = WindowInspector.getGlobalWindowViews().toSet()
            val ok = ui.activity.getString(android.R.string.ok)
            for (button in listOf(ui.activity.getString(android.R.string.cancel), ok)) {
                ui.clickText("编辑")
                ui.advance(600)
                val window = (WindowInspector.getGlobalWindowViews() - initial).single()
                val input = ui.nodes().first { it.config.getOrNull(SemanticsActions.SetText) != null }
                assertEquals("原值", input.config[SemanticsProperties.EditableText].text)
                val edit = requireNotNull(input.config[SemanticsActions.SetText].action)
                assertTrue(edit(AnnotatedString(value)))
                ui.advance(160)
                ui.clickText(button)
                ui.advance(48)
                assertSame(window, (WindowInspector.getGlobalWindowViews() - initial).single())
                assertNull(ui.textNode(ok))
                ui.advance(650)
                assertEquals(initial, WindowInspector.getGlobalWindowViews().toSet())
                assertEquals(if (button == ok) value else "原值", prefs.getString("field", "原值"))
            }
            assertEquals(listOf(value), changes)
        }
    }

    @Test
    fun `multiline input dialog leaves the window soft input policy to the dialog window`() {
        ComposeGestureHost().use { ui ->
            val prefs = PrefState.of(ui.activity, "dialog-multiline-ime")
            ui.setContent {
                CompositionLocalProvider(LocalUiMode provides UiMode.Coui) {
                    AppTheme(AppSettings(couiContourGlow = false), UiMode.Coui) {
                        PageScreen(state = prefs) {
                            editText(
                                key = "field",
                                title = "编辑",
                                default = "HH:mm:ss",
                                // 与自定义时钟格式同形：长说明 + 多行输入，输入框位于正文滚动区底部
                                dialogMessage = (1..20).joinToString("\n") { "第 $it 行说明" },
                                maxLines = 3,
                            )
                        }
                    }
                }
            }
            val initial = WindowInspector.getGlobalWindowViews().toSet()
            ui.clickText("编辑")
            ui.advance(600)
            val dialogRoot = (WindowInspector.getGlobalWindowViews() - initial).single()
            val window = requireNotNull(findDialogWindow(dialogRoot)) { "未找到弹窗所属的 Window" }
            // 正文副作用不得写窗口软键盘策略：强制 ALWAYS_VISIBLE/ADJUST_RESIZE 会让窗口随输入法反复收缩，
            // 正文滚动区跟着把输入框滚进来又夹回顶部，表现为点击输入框后对话框持续抽搐
            assertEquals(0, window.attributes.softInputMode and WindowManager.LayoutParams.SOFT_INPUT_MASK_STATE)
        }
    }

    /** 在弹窗视图树里找到实现 [DialogWindowProvider] 的 Compose 对话框根布局并取出其窗口。 */
    private fun findDialogWindow(view: View): android.view.Window? = when {
        view is DialogWindowProvider -> view.window
        view is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { findDialogWindow(view.getChildAt(it)) }
        else -> null
    }

    @Test
    fun `donation methods can be cancelled or open the list from the shared dialog`() {
        for (mode in UiMode.entries) ComposeGestureHost().use { ui ->
            var open by mutableStateOf(true)
            var destination: String? = null
            ui.setContent {
                CompositionLocalProvider(LocalUiMode provides mode) {
                    AppTheme(AppSettings(couiContourGlow = false), mode) {
                        DonateUtils.DonationDialogs(
                            visible = open,
                            onDismiss = { open = false },
                            onOpenList = { destination = it },
                        )
                    }
                }
            }
            ui.advance(600)
            for (id in listOf(R.string.qq, R.string.wechat, R.string.alipay, R.string.donation_list)) {
                assertNotNull(ui.textNode(ui.activity.getString(id)))
            }
            assertNull(ui.textNode(ui.activity.getString(R.string.paypal)))
            ui.snapshot("donate-methods-$mode")
            ui.clickText(ui.activity.getString(android.R.string.cancel))
            ui.advance(600)
            assertNull(destination)
            assertNull(ui.textNode(ui.activity.getString(R.string.donate)))
            open = true
            ui.advance(600)
            val listTitle = ui.activity.getString(R.string.donation_list)
            ui.clickText(listTitle)
            ui.advance(600)
            assertEquals(listTitle, destination)
            assertNull(ui.textNode(listTitle))
        }
    }

    @Test
    @Config(qualifiers = "zh-rCN-w880dp-h411dp-land-xhdpi")
    fun `landscape uses the animated COUI dialog and keeps the cancel action reachable`() {
        ComposeGestureHost(width = 1760, height = 822).use { ui ->
            var open by mutableStateOf(false)
            ui.setContent {
                CompositionLocalProvider(LocalUiMode provides UiMode.Coui) {
                    AppTheme(AppSettings(couiContourGlow = false), UiMode.Coui) {
                        DonateUtils.DonationDialogs(open, { open = false }, { error("取消不应跳转") })
                    }
                }
            }
            val initial = WindowInspector.getGlobalWindowViews().toSet()
            open = true
            ui.advance(600)
            val window = (WindowInspector.getGlobalWindowViews() - initial).single()
            assertNotNull(ui.textNode(ui.activity.getString(R.string.donate)))
            ui.snapshot("donate-methods-landscape")
            ui.clickText(ui.activity.getString(android.R.string.cancel))
            ui.advance(48)
            assertSame(window, (WindowInspector.getGlobalWindowViews() - initial).single())
            ui.advance(600)
            assertEquals(initial, WindowInspector.getGlobalWindowViews().toSet())
        }
    }

    @Test
    fun `MEMC confirmation samples the editor until exit and releases both sources`() {
        ComposeGestureHost().use { ui ->
            var editor by mutableStateOf(false)
            val original = MemcConfigPackage("com.example.player", "60", "1")
            var saved: MemcConfigPackage? = null
            CouiRenderDiagnostics.enable { }
            fun checkConsumers(confirmVisible: Boolean) {
                val layers = CouiRenderDiagnostics.snapshot().getJSONArray("sources")
                val sources = List(layers.length()) { layers.getJSONObject(it) }
                val page = sources.single { it.isNull("parentLayerId") }
                val card = sources.single { !it.isNull("parentLayerId") }
                assertEquals(page.getLong("layerId"), card.getLong("parentLayerId"))
                assertEquals(if (confirmVisible) 2 else 1, page.getInt("activeConsumers"))
                assertEquals(if (confirmVisible) 1 else 0, card.getInt("activeConsumers"))
            }
            ui.setContent {
                CompositionLocalProvider(LocalUiMode provides UiMode.Coui) {
                    AppTheme(AppSettings(couiContourGlow = false), UiMode.Coui) {
                        DialogHost(visible = editor) {
                            MemcPackageDialog(
                                context = ui.activity,
                                initial = original,
                                onDismiss = { editor = false },
                                onSave = {
                                    saved = it
                                    editor = false
                                },
                                onDelete = { error("取消确认后不应删除配置") },
                            )
                        }
                    }
                }
            }
            val initial = WindowInspector.getGlobalWindowViews().toSet()
            editor = true
            ui.advance(600)
            val parent = (WindowInspector.getGlobalWindowViews() - initial).single()
            ui.clickText(ui.activity.getString(R.string.remove))
            ui.advance(600)
            assertEquals(2, (WindowInspector.getGlobalWindowViews() - initial).size)
            checkConsumers(confirmVisible = true)
            ui.clickText(ui.activity.getString(android.R.string.cancel))
            ui.advance(48)
            assertEquals(2, (WindowInspector.getGlobalWindowViews() - initial).size)
            checkConsumers(confirmVisible = true)
            ui.advance(600)
            assertSame(parent, (WindowInspector.getGlobalWindowViews() - initial).single())
            checkConsumers(confirmVisible = false)
            ui.clickText(ui.activity.getString(android.R.string.ok))
            ui.advance(600)
            assertEquals(initial, WindowInspector.getGlobalWindowViews().toSet())
            assertEquals(original, saved)
            val remaining = CouiRenderDiagnostics.snapshot().getJSONArray("sources")
            assertEquals(1, remaining.length())
            assertEquals(0, remaining.getJSONObject(0).getInt("activeConsumers"))
        }
    }
}