package com.luckyzyx.luckytool.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import com.itos.coui.effect.LocalCouiContourGlowEnabled
import com.itos.coui.menu.ProvideCouiMenuBackdrop
import com.itos.coui.theme.CouiTheme
import com.itos.coui.theme.LocalCouiDarkTheme

/**
 * COUI 原生配色用局部 [CouiTheme] 覆盖进程默认样式，Material 弹层共用预设的强调色。
 * 跟随取色时只指定明暗，交给启动时注册的 M3 适配器读取当前 Material 主题。
 * 两条路径都直接承接 [AppTheme] 提供的可移动内容，切换取色时保留页面状态。
 */
@Composable
fun CouiAppTheme(
    appSettings: AppSettings,
    content: @Composable () -> Unit,
) {
    val colorMode = appSettings.colorMode
    val darkTheme = colorMode.resolveDarkTheme()
    val isAmoled = appSettings.amoled && darkTheme
    themeWindowAppearance(darkTheme)

    // 关闭取色时跳过壁纸和种子色计算，普通深色与纯黑仍可分别选择。
    val nativeColors = if (appSettings.couiDynamicColor) null else couiPresetColorScheme(darkTheme, isAmoled)
    val materialScheme = if (nativeColors != null) {
        couiMaterialColorScheme(nativeColors, darkTheme)
    } else {
        val palette = rememberAppColorScheme(
            seedColor = rememberSeedColor(appSettings = appSettings, isDark = darkTheme),
            isDark = darkTheme,
            isAmoled = isAmoled,
            style = appSettings.paletteStyle,
            specVersion = appSettings.colorSpec,
        )
        // 与 COUI-Kit Demo 和 KernelSU 一致，页面使用容器色，适配器把 surfaceBright 留给卡片。
        palette.copy(
            background = palette.surfaceContainer,
            surface = palette.surfaceContainer,
        ).animateAsState()
    }

    CompositionLocalProvider(
        LocalColorMode provides colorMode,
        LocalAppColorScheme provides materialScheme,
        LocalCouiContourGlowEnabled provides appSettings.couiContourGlow,
    ) {
        MaterialExpressiveTheme(
            colorScheme = materialScheme,
            motionScheme = MotionScheme.expressive(),
        ) {
            // 独立的顶栏操作和弹层也需要正确的深色前景色。
            CompositionLocalProvider(LocalContentColor provides materialScheme.onSurface) {
                // 菜单、弹窗和面板需要含栏位的窗口源，Scaffold 的正文源只留给同窗口的栏位。
                ProvideCouiMenuBackdrop { windowSource ->
                    Box(Modifier.fillMaxSize().then(windowSource).background(materialScheme.background)) {
                        if (nativeColors != null) {
                            CouiTheme(
                                darkTheme = darkTheme,
                                colorScheme = nativeColors,
                                materialTint = nativeColors.card,
                                content = content,
                            )
                        } else {
                            CompositionLocalProvider(LocalCouiDarkTheme provides darkTheme, content = content)
                        }
                    }
                }
            }
        }
    }
}
