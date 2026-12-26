package com.luckyzyx.luckytool.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import com.itos.coui.theme.CouiColorScheme
import com.itos.coui.theme.CouiPresets

/**
 * COUI 自带预设色板：浅色灰底白卡、深色黑底浅色浮层，两档明度差由预设负责，
 * 分组卡片因此有明确边界。
 *
 * 深色与 AMOLED 的差别在页面底色：深色用预设浮层灰做底，AMOLED 保持纯黑底，
 * 这样主题页四个明暗按钮在 COUI 线上也能看出区别。
 *
 * COUI 线的取色开关关闭时用这一套（默认），界面回到 COUI 自己的观感。
 */
internal fun couiPresetColorScheme(dark: Boolean, amoled: Boolean = false): CouiColorScheme = when {
    !dark -> CouiPresets.Light
    amoled -> CouiPresets.Dark
    else -> CouiPresets.Dark.copy(background = CouiPresets.Dark.surface)
}

/**
 * 使用 COUI 原生配色时，弹层、底部弹窗等 Material 组件仍读取 M3 色板。
 * 这里用 COUI 色板反推出同源 M3 色板：强调色即 COUI accent，容器阶与 COUI 的卡片、菜单表面一一对应，
 * 同一屏因此不会出现两种强调色。
 */
internal fun couiMaterialColorScheme(colors: CouiColorScheme, dark: Boolean): ColorScheme {
    // 原生深色卡片是半透明白色。Material 弹层可能位于其他窗口，先合成与页面一致的不透明卡片色。
    val card = colors.card.compositeOver(colors.background)
    // 强调容器由卡片表面向强调色混合：深色混 24%、浅色混 12%，保证容器与卡片仍可区分
    val accentContainer = lerp(colors.surface, colors.accent, if (dark) 0.24f else 0.12f)
    // 深色容器偏亮，前景直接用 onSurface 保证可读；浅色容器偏浅，前景用强调色保持强调
    val onAccentContainer = if (dark) colors.onSurface else colors.accent
    val base = if (dark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = colors.accent,
        onPrimary = colors.onAccent,
        primaryContainer = accentContainer,
        onPrimaryContainer = onAccentContainer,
        inversePrimary = colors.accentOnSurface,
        secondary = colors.accent,
        onSecondary = colors.onAccent,
        secondaryContainer = accentContainer,
        onSecondaryContainer = onAccentContainer,
        background = colors.background,
        onBackground = colors.onSurface,
        surface = colors.surface,
        surfaceTint = Color.Transparent,
        onSurface = colors.onSurface,
        surfaceVariant = colors.container,
        onSurfaceVariant = colors.onSurfaceVariant,
        surfaceContainerLowest = colors.background,
        surfaceContainerLow = card,
        surfaceContainer = card,
        surfaceContainerHigh = colors.menuSurface,
        surfaceContainerHighest = colors.menuSurface,
        surfaceBright = card,
        surfaceDim = colors.background,
        outline = colors.onSurfaceVariant,
        outlineVariant = colors.outlineVariant,
    )
}