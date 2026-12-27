@file:Suppress("unused")

package com.luckyzyx.luckytool.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.core.view.WindowCompat
import com.luckyzyx.luckytool.ui.shell.LocalEnableBlur
import com.luckyzyx.luckytool.ui.shell.LocalEnableFloatingBottomBar
import com.luckyzyx.luckytool.ui.shell.LocalFloatingBottomBarStyle
import com.luckyzyx.luckytool.ui.shell.LocalShowBottomBarLabels
import com.luckyzyx.luckytool.ui.shell.LocalCategoryBadgeColors
import com.luckyzyx.luckytool.ui.shell.LocalEnableNavigationBadge
import com.luckyzyx.luckytool.ui.shell.PageScaleDefault
import com.luckyzyx.luckytool.ui.shell.ShellSettingsController

/** 关闭动态取色、且未选自定义主题色时的种子色：M3 基线紫，与 light/darkColorScheme() 的默认种子色一致。 */
private val DefaultSeedColor = Color(0xFF6750A4)

/**
 * 给定模式解析本次组合应使用的种子色：
 * `Color.Unspecified` 表示跟随系统动态取色（需 Android 12+）；否则用自定义主题色或默认种子色。
 */
@Composable
fun rememberSeedColor(
    appSettings: AppSettings,
    isDark: Boolean,
): Color {
    val context = LocalContext.current
    val dynamicAvailable = appSettings.dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    return remember(context, appSettings.keyColor, dynamicAvailable, isDark) {
        when {
            // 动态取色开启且系统支持时优先走壁纸取色，自定义主题色不参与
            dynamicAvailable -> Color.Unspecified
            // 已选自定义主题色
            appSettings.keyColor != 0 -> Color(appSettings.keyColor)
            // 都未指定时回落 M3 基线种子色
            else -> DefaultSeedColor
        }
    }
}

/** 解析当前模式下的明暗（跟随系统时需要系统配置参与判断） */
@Composable
fun ColorMode.resolveDarkTheme(): Boolean = when {
    isDark -> true
    isSystem -> isSystemInDarkTheme()
    else -> false
}

/**
 * LuckyTool 统一 Compose 主题：Material 3 Expressive（material3 1.5.0）。
 * Expressive 公开入口（MaterialExpressiveTheme / MotionScheme）在 1.4.0 中为 internal，需 1.5.0 才可直接使用。
 *
 * 取色管线（material-kolor 5.0.1）：
 * - dynamicColor 开启且 Android 12+ 时以系统 primary 为种子动态取色；
 * - 否则使用自定义主题色（key_color）或默认种子色（0xFF6750A4）；
 * - palette_style / color_spec 偏好控制取色风格与色彩规格，SPEC_2025 在不支持的风格上回退 SPEC_2021；
 * - 深色纯黑开关（dark_theme_amoled）在深色下把所有背景槽位改成纯黑；
 * - 主题切换时全色板弹性动画过渡，并同步系统栏前景色。
 */
@Composable
fun MaterialAppTheme(
    appSettings: AppSettings,
    content: @Composable () -> Unit,
) {
    val colorMode = appSettings.colorMode
    val darkTheme = colorMode.resolveDarkTheme()
    val seedColor = rememberSeedColor(appSettings = appSettings, isDark = darkTheme)

    val colorScheme = rememberAppColorScheme(
        seedColor = seedColor,
        isDark = darkTheme,
        isAmoled = appSettings.amoled && darkTheme,
        style = appSettings.paletteStyle,
        specVersion = appSettings.colorSpec,
    )
    val animatedColorScheme = colorScheme.animateAsState()

    themeWindowAppearance(darkTheme)

    // 模式与色板下发到组合树，供子组件读取。
    CompositionLocalProvider(
        LocalColorMode provides colorMode,
        LocalAppColorScheme provides animatedColorScheme,
    ) {
        // material3 1.5.0：Expressive 公开入口（1.4.0 中该 API 为 internal 不可用）
        MaterialExpressiveTheme(
            colorScheme = animatedColorScheme,
            motionScheme = MotionScheme.expressive(),
        ) {
            // material3 只有在 Surface / Scaffold / TopAppBar / Button 这些组件里
            // 才下发 LocalContentColor，未被它们包裹的内容（自绘弹层、对话框、顶栏 actions 等）
            // 会退回 material3 默认的黑，深色模式下不可见。这里在主题根部兜底一份 onBackground。
            CompositionLocalProvider(
                LocalContentColor provides animatedColorScheme.onBackground,
                content = content,
            )
        }
    }
}

/**
 * 主题分发：按 [uiMode] 选择 COUI 或 Material 外观线。
 *
 * [UiMode.Coui] 只在 Android 14+ 可用；调用方传入的值应已通过 [UiMode.coerceAvailable] 归一，
 * 这里仍按同一规则兜底一次，避免低版本设备组合出 COUI 主题。
 */
@Composable
fun AppTheme(
    appSettings: AppSettings,
    uiMode: UiMode = LocalUiMode.current,
    content: @Composable () -> Unit,
) {
    // 切换 ui_mode 时两条外观线位于不同的组合位置：直接切换会销毁重建整棵内容子树
    //（导航宿主、返回栈和页面状态全部丢失，观感等同重启应用）。
    // 两条外观线和 COUI 内部两种取色路径共用这份可移动内容，保留返回栈和页面状态。
    // content 通过 rememberUpdatedState 间接化，避免把首次组合的 lambda 实例永久固化。
    val currentContent = rememberUpdatedState(content)
    val movableContent = remember { movableContentOf { currentContent.value() } }
    when (uiMode.coerceAvailable()) {
        UiMode.Coui -> CouiAppTheme(appSettings = appSettings, content = movableContent)
        UiMode.Material -> MaterialAppTheme(appSettings = appSettings, content = movableContent)
    }
}

/**
 * 深色切换时同步状态栏 / 导航栏前景色；仅在宿主为 Activity 时生效，编辑预览模式下跳过。
 */
@Composable
internal fun themeWindowAppearance(darkTheme: Boolean) {
    val view = LocalView.current
    if (view.isInEditMode) return
    LaunchedEffect(darkTheme) {
        val window = (view.context as? Activity)?.window ?: return@LaunchedEffect
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = !darkTheme
            isAppearanceLightNavigationBars = !darkTheme
        }
    }
}

/**
 * 跟随应用偏好的 AppTheme 入口：主题（dark_theme / use_dynamic_color / key_color /
 * palette_style / color_spec）与外壳行为（ShellSettings）。
 * Compose 界面的统一入口：P1 试点 ComposeView、P2 主壳 setContent 均包一层 AppTheme。
 *
 * 主题页（ThemeScreen）写入偏好后会调用 [ThemePrefs.notifyChanged]，revision 自增即重读设置，
 * 全应用配色与外壳行为均无需 recreate Activity 即时生效；明暗模式另外要经
 * `ThemeUtils.initTheme(context)` 同步平台 DayNight 主题（AppCompat 在明暗实际变化时
 * 会重建 Activity），否则矢量图的 `?attr/colorControlNormal` 仍按旧明暗解析而不可见。
 *
 * 界面缩放（page_scale）：100% 沿用系统 [LocalDensity]，其他比例只缩放 density，保留系统 fontScale。
 */
@Composable
fun AppTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    // revision 变化表示主题页刚写入偏好：重新读取设置即可即时生效
    val revision = ThemePrefs.revision
    val appSettings = remember(context, revision) { ThemeController.getAppSettings(context) }
    val shellSettings = remember(context, revision) { ShellSettingsController.get(context) }
    val uiMode = remember(context, revision) { ThemeController.getUiMode(context) }

    val systemDensity = LocalDensity.current
    val density = remember(systemDensity, shellSettings.pageScale) {
        if (shellSettings.pageScale == PageScaleDefault) systemDensity
        else Density(systemDensity.density * shellSettings.pageScale, systemDensity.fontScale)
    }

    CompositionLocalProvider(
        LocalDensity provides density,
        LocalUiMode provides uiMode,
        LocalEnableNavigationBadge provides shellSettings.navigationBadge,
        LocalEnableBlur provides shellSettings.enableBlur,
        LocalEnableFloatingBottomBar provides shellSettings.enableFloatingBottomBar,
        LocalFloatingBottomBarStyle provides shellSettings.floatingBottomBarStyle,
        LocalShowBottomBarLabels provides shellSettings.showBottomBarLabels,
        // 多彩分类徽标只属于 COUI 线：Material 线始终是主题色的单色徽标，偏好只在 COUI 线生效
        LocalCategoryBadgeColors provides
            (uiMode == UiMode.Coui && shellSettings.categoryBadgeColors),
    ) {
        AppTheme(appSettings = appSettings, uiMode = uiMode, content = content)
    }
}

/** 当前色板（主题预览卡片等需要显式拿到色板的场景使用） */
val LocalAppColorScheme = androidx.compose.runtime.staticCompositionLocalOf<ColorScheme> {
    error("LocalAppColorScheme not provided")
}
