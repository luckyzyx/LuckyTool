package com.luckyzyx.luckytool.ui.compose

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.luckyzyx.luckytool.ui.compose.pages.SearchHistory
import com.luckyzyx.luckytool.ui.theme.AppSettings
import com.luckyzyx.luckytool.ui.theme.AppTheme
import com.luckyzyx.luckytool.ui.theme.LocalUiMode
import com.luckyzyx.luckytool.ui.theme.UiMode
import org.junit.Assert.assertEquals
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
class SearchHistoryTest {
    @Test
    fun `history expands on overflow and keeps select remove and clear separate`() {
        for (mode in UiMode.entries) {
            ComposeGestureHost(width = 640).use { ui ->
                var terms by mutableStateOf(List(8) { "状态栏设置项目$it" })
                var query = ""
                ui.setContent {
                    CompositionLocalProvider(LocalUiMode provides mode) {
                        // 软件画布不能绘制按钮的 RuntimeShader。这里只核对布局和点击行为。
                        AppTheme(AppSettings(couiContourGlow = false), mode) {
                            SearchHistory(
                                keywords = terms,
                                onSelect = { query = it },
                                onRemove = { terms = terms - it },
                                onClear = { terms = emptyList() },
                            )
                        }
                    }
                }
                // FlowRow 折叠后仍可能保留测量过的节点和上次的坐标，只检查参与本次布局的词条。
                fun lastVisible() = ui.textNode(terms.last())?.takeIf { it.layoutInfo.isPlaced }
                assertNull(lastVisible())
                ui.snapshot("history-$mode-collapsed")
                ui.clickLabel("展开最近搜索")
                ui.advance()
                ui.clickText(terms.last())
                assertEquals(terms.last(), query)
                ui.clickLabel("移除搜索记录“状态栏设置项目0”")
                ui.advance()
                assertEquals(7, terms.size)
                assertEquals(terms.last(), query)
                ui.snapshot("history-$mode-expanded")
                ui.clickLabel("收起最近搜索")
                ui.advance()
                ui.snapshot("history-$mode-recollapsed")
                assertNull(lastVisible())
                ui.clickLabel("清空搜索历史")
                ui.advance()
                assertTrue(terms.isEmpty())
                assertNull(ui.textNode("最近搜索"))
            }
        }
    }
}
