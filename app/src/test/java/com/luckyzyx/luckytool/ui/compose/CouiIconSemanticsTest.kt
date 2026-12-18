package com.luckyzyx.luckytool.ui.compose

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Icon
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import com.itos.coui.icon.Icon as CouiIcon
import com.luckyzyx.luckytool.ui.theme.AppSettings
import com.luckyzyx.luckytool.ui.theme.AppTheme
import com.luckyzyx.luckytool.ui.theme.ColorMode
import com.luckyzyx.luckytool.ui.theme.LocalUiMode
import com.luckyzyx.luckytool.ui.theme.UiMode
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 钉住 COUI `Icon` 与 Material3 `Icon` 的无障碍语义等价：两者都委托 foundation 的 `Image`，
 * 都应在内容描述非空时暴露 `Role.Image`，换用哪一个都不影响读屏对图标的识别。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h880dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CouiIconSemanticsTest {

    @Test
    fun `coui icon keeps the image role of the material icon`() {
        ComposeGestureHost().use { host ->
            host.setContent {
                CompositionLocalProvider(LocalUiMode provides UiMode.Coui) {
                    AppTheme(
                        AppSettings(colorMode = ColorMode.LIGHT, dynamicColor = false),
                        uiMode = UiMode.Coui,
                    ) {
                        Column {
                            CouiIcon(painter = ColorPainter(Color.Red), contentDescription = "coui-icon")
                            Icon(painter = ColorPainter(Color.Blue), contentDescription = "material-icon")
                        }
                    }
                }
            }
            val nodes = host.nodes()
            fun roleOf(label: String): Role? {
                val node = nodes.firstOrNull {
                    it.config.getOrNull(SemanticsProperties.ContentDescription) == listOf(label)
                }
                requireNotNull(node) { "Missing semantics node: $label" }
                return node.config.getOrNull(SemanticsProperties.Role)
            }
            assertEquals("COUI icon must expose the image role", Role.Image, roleOf("coui-icon"))
            assertEquals("Material3 icon must expose the image role", Role.Image, roleOf("material-icon"))
        }
    }
}