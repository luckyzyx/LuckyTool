package com.luckyzyx.luckytool.ui.compose

import android.app.Application
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import com.luckyzyx.luckytool.ui.compose.special.DonateList
import com.luckyzyx.luckytool.ui.compose.special.DonateRows
import com.luckyzyx.luckytool.ui.compose.special.showDetailedKey
import com.luckyzyx.luckytool.ui.compose.special.showOtherCurrencyKey
import com.luckyzyx.luckytool.ui.theme.AppSettings
import com.luckyzyx.luckytool.ui.theme.AppTheme
import com.luckyzyx.luckytool.ui.theme.ColorMode
import com.luckyzyx.luckytool.ui.theme.CouiAppTheme
import com.luckyzyx.luckytool.ui.theme.LocalUiMode
import com.luckyzyx.luckytool.ui.theme.UiMode
import com.luckyzyx.luckytool.utils.PrefState
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

// SDK 33 走库自带的搜索栏绘制路径，避开 Robolectric 不支持的 Android Mesh。
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, qualifiers = "zh-rCN-w411dp-h880dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DonateListTest {
    private fun donor(name: String, money: Double, unit: String = "RMB") = JSONObject()
        .put("name", name)
        .put("details", JSONArray().put(JSONObject()
            .put("money", money)
            .put("unit", unit)
            .put("time", "2026-01-02")
            .put("channel", "微信")))

    @Test
    fun `donation search and chips control a compact lazy list`() {
        ComposeGestureHost().use { ui ->
            val prefs = PrefState.of(ui.activity, "donate-list-test")
            val list = LazyListState()
            val data = DonateRows(JSONArray().apply {
                put(donor("山间有风", 15.0))
                put(donor("A|lice", 1.25))
                put(donor("一条很长的昵称需要省略并保留右侧金额的位置", 1234.5))
                put(donor("Daisy", 9.5, "$"))
                repeat(100) { put(donor("捐赠用户 $it", 25.0 + it)) }
            })
            var color by mutableStateOf(ColorMode.LIGHT)
            ui.setContent {
                CompositionLocalProvider(LocalUiMode provides UiMode.Coui) {
                    CouiAppTheme(AppSettings(colorMode = color, couiContourGlow = false)) {
                        DonateList(data, true, prefs, list)
                    }
                }
            }
            ui.advance()
            ui.snapshot("donate-light")
            assertNotNull(ui.textNode("山间有风"))
            assertNotNull(ui.textNode("A|lice"))
            // 直接量列表项，避免中英文昵称的字形上边界不同。每行 40dp，加 1px 分隔线。
            val rows = list.layoutInfo.visibleItemsInfo.filter { it.contentType == "donation" }
            assertEquals(listOf(81, 81), rows.take(2).map { it.size })
            assertEquals(
                requireNotNull(ui.textNode("¥15.00")).boundsInRoot.right,
                requireNotNull(ui.textNode("¥1.25")).boundsInRoot.right, 1f,
            )
            assertNull(ui.textNode("Daisy"))
            assertNull(ui.textNode("捐赠用户 99"))
            ui.drag(400f, 1200f, 400f, 440f)
            assertTrue(list.firstVisibleItemIndex > 0)
            ui.clickLabel("排序与过滤")
            ui.advance()
            assertEquals(0, list.firstVisibleItemIndex)
            ui.clickText("金额")
            ui.advance()
            assertTrue(ui.textNode("A|lice")!!.boundsInRoot.top < ui.textNode("山间有风")!!.boundsInRoot.top)
            ui.snapshot("donate-filters")
            ui.clickText("反转")
            ui.advance()
            assertNull(ui.textNode("A|lice"))
            ui.clickText("订单数")
            ui.clickText("详细数据")
            ui.advance()
            assertTrue(prefs.getBoolean(showDetailedKey, false))
            assertNull(ui.textNode("订单数"))
            assertNotNull(ui.textNode("2026-01-02 · 微信"))
            ui.clickText("其他货币")
            color = ColorMode.DARK
            ui.advance()
            assertTrue(prefs.getBoolean(showOtherCurrencyKey, false))
            assertNotNull(ui.textNode("Daisy"))
            assertNotNull(ui.textNode("\$9.50"))
            assertNull(ui.textNode("山间有风"))
            ui.snapshot("donate-detail-dark")
            ui.clickText("其他货币")
            ui.clickLabel("搜索昵称")
            ui.advance()
            fun search(input: String) {
                val setText = ui.nodes().firstNotNullOf { it.config.getOrNull(SemanticsActions.SetText)?.action }
                assertTrue(setText(AnnotatedString(input)))
                ui.advance(400)
            }
            search(" |LICE ")
            assertNotNull(ui.textNode("A|lice"))
            assertNull(ui.textNode("山间有风"))
            ui.snapshot("donate-search")
            search("不存在的昵称")
            assertNotNull(ui.textNode("无匹配结果"))
            ui.clickLabel("清除")
            ui.advance()
            assertNull(ui.textNode("无匹配结果"))
            ui.clickText("取消")
            ui.advance()
            assertTrue(ui.nodes().any { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("搜索昵称") == true })
        }
    }

    @Test
    fun `material list distinguishes loading from no matches`() {
        ComposeGestureHost(width = 640).use { ui ->
            val prefs = PrefState.of(ui.activity, "donate-material-test")
            val list = LazyListState()
            var ready by mutableStateOf(false)
            var data by mutableStateOf<DonateRows?>(null)
            ui.setContent {
                CompositionLocalProvider(LocalUiMode provides UiMode.Material) {
                    AppTheme(AppSettings(), UiMode.Material) { DonateList(data, ready, prefs, list) }
                }
            }
            assertNull(ui.textNode("无匹配结果"))
            ready = true
            ui.advance()
            assertNotNull(ui.textNode("下载过程发生错误"))
            data = DonateRows(JSONArray().put(donor("山间有风", 15.0)))
            ui.advance()
            assertNotNull(ui.textNode("山间有风"))
            ui.clickLabel("排序与过滤")
            ui.advance()
            ui.snapshot("donate-material-narrow")
            ui.clickText("其他货币")
            ui.advance()
            assertNotNull(ui.textNode("无匹配结果"))
        }
    }
}
