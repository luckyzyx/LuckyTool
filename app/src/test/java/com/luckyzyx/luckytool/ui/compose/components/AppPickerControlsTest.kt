package com.luckyzyx.luckytool.ui.compose.components

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import com.itos.coui.backdrop.ProvideCouiBackdrop
import com.itos.coui.backdrop.couiBackdrop
import com.itos.coui.backdrop.rememberCouiBackdrop
import com.luckyzyx.luckytool.data.AppInfo
import com.luckyzyx.luckytool.ui.compose.ComposeGestureHost
import com.luckyzyx.luckytool.ui.theme.AppSettings
import com.luckyzyx.luckytool.ui.theme.AppTheme
import com.luckyzyx.luckytool.ui.theme.UiMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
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
class AppPickerControlsTest {
    @Test
    fun `select all icon only toggles filtered apps and is disabled while loading or empty`() {
        val state = AppPickerUiState(true, setOf("hidden", "a"))
        val listState = AppListState()
        var visible by mutableStateOf(listOf("a", "b").map { app ->
            AppInfo(
                name = "应用 $app", packageName = app, icon = null, size = 0L, versionName = "",
                versionCode = 0L, installTime = 0L, lastInstallTime = 0L, target = 35,
                isSystem = false, isOverlay = false, isEnable = true,
            )
        })
        var loading by mutableStateOf(true)
        ComposeGestureHost().use { ui ->
            ui.setContent {
                AppTheme(AppSettings(), UiMode.Coui) {
                    val surface = rememberCouiBackdrop()
                    Box(Modifier.fillMaxWidth()) {
                        Box(Modifier.matchParentSize().couiBackdrop(surface).background(Color.White))
                        ProvideCouiBackdrop(surface) {
                            AppPickerBody(
                                state = state,
                                inSheet = true,
                                listState = listState,
                                multiMode = true,
                                filtered = visible,
                                loading = loading,
                                onSelect = { state.toggle(it.packageName) },
                            )
                        }
                    }
                }
            }
            fun disabled() = ui.nodes().any { it.config.contains(SemanticsProperties.Disabled) }
            assertTrue(disabled())
            loading = false
            ui.advance()
            assertNull(ui.textNode("全选"))
            val first = requireNotNull(ui.textNode("应用 a"))
            val start = first.boundsInRoot.left.toInt()
            val y = requireNotNull(first.parent).boundsInRoot.bottom.toInt()
            assertEquals(16 + 16 + 44 + 16, start / 2)
            val bitmap = Bitmap.createBitmap(ui.width, ui.height, Bitmap.Config.ARGB_8888)
            try {
                ui.view.draw(Canvas(bitmap))
                assertEquals(bitmap.getPixel(start, y - 2), bitmap.getPixel(start - 1, y))
                assertNotEquals(bitmap.getPixel(start - 1, y), bitmap.getPixel(start, y))
            } finally {
                bitmap.recycle()
            }
            ui.snapshot("picker-filtered")
            ui.clickLabel("全选")
            ui.advance()
            assertEquals(setOf("hidden", "a", "b"), state.selected)
            assertNotNull(ui.textNode("共 2 个应用 · 已选 3"))
            ui.clickLabel("取消全选")
            ui.advance()
            assertEquals(setOf("hidden"), state.selected)
            ui.clickLabel("排序与过滤")
            ui.advance()
            fun selected(text: String) = generateSequence(requireNotNull(ui.textNode(text))) { it.parent }
                .firstNotNullOf { it.config.getOrNull(SemanticsProperties.Selected) }
            fun stateOf(text: String) = generateSequence(requireNotNull(ui.textNode(text))) { it.parent }
                .firstNotNullOfOrNull { it.config.getOrNull(SemanticsProperties.StateDescription) }
            assertTrue(selected("应用名称"))
            assertTrue(selected("系统应用"))
            assertEquals("升序", stateOf("应用名称"))
            assertNull(stateOf("安装时间"))
            // 选中的排序片再点一次：从升序切到降序
            ui.clickText("应用名称")
            ui.advance()
            assertTrue(listState.reverse)
            assertEquals("降序", stateOf("应用名称"))
            assertTrue(selected("应用名称"))
            // 点其他排序片：第一次点击是升序，不沿用上一片的降序
            ui.clickText("安装时间")
            ui.clickText("系统应用")
            ui.advance()
            assertEquals(AppSortMode.InstallTime, listState.sortMode)
            assertEquals(false, listState.reverse)
            assertTrue(selected("安装时间"))
            assertEquals("升序", stateOf("安装时间"))
            assertEquals(false, selected("应用名称"))
            assertEquals(false, state.includeSystem)
            assertEquals(false, selected("系统应用"))
            ui.snapshot("picker-filters")
            visible = emptyList()
            ui.advance()
            assertTrue(disabled())
        }
    }
}