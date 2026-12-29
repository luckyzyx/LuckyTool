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

// SDK 32 走库自带的兼容绘制路径，避开 Robolectric 不支持的渐进模糊着色器和 Mesh。
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32], application = Application::class, qualifiers = "zh-rCN-w411dp-h880dp-xhdpi")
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
            var refreshes = 0
            ui.setContent {
                CompositionLocalProvider(LocalUiMode provides UiMode.Coui) {
                    CouiAppTheme(AppSettings(colorMode = color, couiContourGlow = false)) {
                        DonateList(data, true, prefs, list, "捐赠列表", {}, false, { refreshes++ })
                    }
                }
            }
            ui.advance()
            ui.snapshot("donate-light")
            assertNotNull(ui.textNode("山间有风"))
            assertNotNull(ui.textNode("A|lice"))
            // 2 倍密度下每行 40dp，首尾各加 2dp，除最后一项外还有 1px 分隔线。
            val rows = list.layoutInfo.visibleItemsInfo.filter { it.contentType == "donation" }
            assertEquals(listOf(85, 81), rows.take(2).map { it.size })
            assertEquals(
                requireNotNull(ui.textNode("¥15.00")).boundsInRoot.right,
                requireNotNull(ui.textNode("¥1.25")).boundsInRoot.right, 1f,
            )
            assertNull(ui.textNode("Daisy"))
            assertNull(ui.textNode("捐赠用户 99"))
            fun bounds(text: String) = requireNotNull(ui.textNode(text)) { text }.boundsInRoot
            fun filterBounds() = ui.nodes().first {
                it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("排序与过滤") == true
            }.boundsInRoot
            val button = filterBounds()
            assertTrue(button.center.x > ui.width * .8f)
            assertTrue(button.center.y in bounds("捐赠列表").top..bounds("捐赠列表").bottom)
            val start = bounds("山间有风").top
            ui.clickLabel("排序与过滤")
            ui.advance(80)
            val heading = bounds("排序方式")
            val midway = bounds("山间有风").top
            // 8dp 间距在当前密度下为 16px，允许取整时相差 1px。
            assertTrue(list.layoutInfo.beforeContentPadding >= heading.bottom + 15f)
            ui.advance()
            assertEquals(heading.left, bounds("排序方式").left, 1f)
            assertEquals(heading.top, bounds("排序方式").top, 1f)
            assertTrue(start < midway && midway < bounds("山间有风").top)
            assertEquals(button, filterBounds())
            assertTrue(bounds("过滤器").bottom < bounds("山间有风").top)
            ui.drag(400f, 1200f, 400f, 440f)
            val scrolledTo = list.firstVisibleItemIndex
            val scrollOffset = list.firstVisibleItemScrollOffset
            val expandedPadding = list.layoutInfo.beforeContentPadding
            assertTrue(scrolledTo > 0)
            assertEquals(heading.top, bounds("排序方式").top, 1f)
            ui.clickLabel("排序与过滤")
            ui.advance(80)
            val closingPadding = list.layoutInfo.beforeContentPadding
            assertEquals(heading.left, bounds("排序方式").left, 1f)
            assertEquals(heading.top, bounds("排序方式").top, 1f)
            ui.advance()
            assertNull(ui.textNode("排序方式"))
            assertTrue(list.layoutInfo.beforeContentPadding < closingPadding && closingPadding < expandedPadding)
            assertEquals(scrolledTo, list.firstVisibleItemIndex)
            assertEquals(scrollOffset, list.firstVisibleItemScrollOffset)
            ui.snapshot("donate-scrolled")
            val toIndex = ui.nodes().firstNotNullOf { it.config.getOrNull(SemanticsActions.ScrollToIndex)?.action }
            assertTrue(toIndex(list.layoutInfo.totalItemsCount - 1))
            ui.advance()
            assertEquals(84, list.layoutInfo.visibleItemsInfo.last().size)
            ui.snapshot("donate-end")
            ui.clickLabel("排序与过滤")
            ui.advance()
            ui.clickText("金额")
            ui.advance()
            assertEquals(0, list.firstVisibleItemIndex)
            assertTrue(ui.textNode("A|lice")!!.boundsInRoot.top < ui.textNode("山间有风")!!.boundsInRoot.top)
            ui.snapshot("donate-filters")
            fun stateOf(text: String) = generateSequence(requireNotNull(ui.textNode(text))) { it.parent }
                .firstNotNullOfOrNull { it.config.getOrNull(SemanticsProperties.StateDescription) }
            assertEquals("升序", stateOf("金额"))
            // 排序片再点一次切换方向：箭头与列表一起掉头
            ui.clickText("金额")
            ui.advance()
            assertEquals("降序", stateOf("金额"))
            assertNull(ui.textNode("A|lice"))
            ui.clickText("订单数")
            ui.advance()
            // 换排序方式后第一次点击回到升序
            assertEquals("升序", stateOf("订单数"))
            ui.clickText("详细数据")
            ui.advance()
            assertTrue(prefs.getBoolean(showDetailedKey, false))
            assertNull(ui.textNode("订单数"))
            // 退回默认排序方式后仍是升序
            assertEquals("升序", stateOf("时间"))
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
            ui.drag(400f, 810f, 400f, 1420f)
            assertEquals(1, refreshes)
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
                    AppTheme(AppSettings(), UiMode.Material) {
                        DonateList(data, ready, prefs, list, "捐赠列表", {}, false, {})
                    }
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
            fun stateOf(text: String) = generateSequence(requireNotNull(ui.textNode(text))) { it.parent }
                .firstNotNullOfOrNull { it.config.getOrNull(SemanticsProperties.StateDescription) }
            assertEquals("升序", stateOf("时间"))
            ui.clickText("时间")
            ui.advance()
            assertEquals("降序", stateOf("时间"))
            // 点其他排序片第一次是升序
            ui.clickText("金额")
            ui.advance()
            assertEquals("升序", stateOf("金额"))
            ui.snapshot("donate-material-narrow")
            ui.clickText("其他货币")
            ui.advance()
            assertNotNull(ui.textNode("无匹配结果"))
        }
    }
}