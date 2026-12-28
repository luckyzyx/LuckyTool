package com.luckyzyx.luckytool.ui.shell

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import com.luckyzyx.luckytool.utils.SettingsPrefs
import com.luckyzyx.luckytool.utils.getBoolean
import com.luckyzyx.luckytool.utils.getFloat
import com.luckyzyx.luckytool.utils.getString
import kotlin.math.roundToInt

/** 界面缩放默认跟随系统显示大小。 */
const val PageScaleDefault = 1f

/** 界面缩放下限。 */
const val PageScaleMin = 0.8f
/** 界面缩放上限。 */
const val PageScaleMax = 1.1f

/** 连续滑条按整数百分比显示。读旧偏好和拖动时，显示为 100% 的值都精确回到系统大小。 */
internal fun normalizePageScale(value: Float): Float {
    if (!value.isFinite()) return PageScaleDefault
    val scale = value.coerceIn(PageScaleMin, PageScaleMax)
    return if ((scale * 100).roundToInt() == 100) PageScaleDefault else scale
}

/** 悬浮底栏样式及其持久化值。 */
enum class FloatingBottomBarStyle(val value: String) {
    /** 经典：居中胶囊，固定宽度、不透明表面。 */
    Classic("classic"),

    /** 液态玻璃：贴边满宽，玻璃材质折射下层内容。 */
    LiquidGlass("liquid_glass");

    /** 样式值解析工具：兼容历史偏好字符串 */
    companion object {
        /** 历史值 `miuix` 指向 [Classic]：改名前的偏好原样延续，不需要迁移写入。 */
        private const val LEGACY_CLASSIC_VALUE = "miuix"

        /** 历史值 `ios_like` 指向 [LiquidGlass]：外观改名后旧的偏好值仍然有效。 */
        private const val LEGACY_LIQUID_VALUE = "ios_like"

        /** 把持久化字符串解析为样式；未知值按 [Classic] 兜底 */
        fun fromValue(value: String): FloatingBottomBarStyle = when (value) {
            Classic.value, LEGACY_CLASSIC_VALUE -> Classic
            LiquidGlass.value, LEGACY_LIQUID_VALUE -> LiquidGlass
            else -> Classic
        }
    }
}

/**
 * 外壳行为偏好，包含导航、手势及布局设置。
 *
 * 偏好键及默认值：
 * enable_navigation_badge = true、enable_predictive_back = true、
 * page_scale = 1.0f、enable_blur = false、enable_floating_bottom_bar = false、
 * floating_bottom_bar_style = classic、enable_category_badge_colors = true。
 *
 * enable_predictive_back 默认开启；
 * targetSdk 已提升到 37（>= 33），系统默认即为应用派发预测性返回，故改为「默认开启、可手动关闭」
 * 的 opt-out 语义。
 */
@Immutable
data class ShellSettings(
    /** 是否在底部导航项上显示角标 */
    val navigationBadge: Boolean = true,
    /** 是否启用预测性返回手势 */
    val predictiveBack: Boolean = true,
    /** 全局界面缩放：0.8~1.1，1.0 为原始大小。 */
    val pageScale: Float = PageScaleDefault,
    /** 顶栏 / 底栏背景模糊（需 isRenderEffectSupported()，API 31+） */
    val enableBlur: Boolean = false,
    /** 只显示图标的悬浮底栏，适用于两种外观。 */
    val enableFloatingBottomBar: Boolean = false,
    /** 两种样式均由 enableBlur 控制模糊效果。 */
    val floatingBottomBarStyle: FloatingBottomBarStyle = FloatingBottomBarStyle.Classic,
    /** 功能页分类行（应用相关 / 状态栏相关 / …）使用多彩徽标；关闭则退化成主题色单色徽标。 */
    val categoryBadgeColors: Boolean = true,
    val showBottomBarLabels: Boolean = true,
)

/** 外壳设置的读写入口：从 SettingsPrefs 读取各键并回落默认值。 */
object ShellSettingsController {
    /** 底部导航角标开关的 prefs 键 */
    const val KEY_NAVIGATION_BADGE = "enable_navigation_badge"
    /** 预测性返回开关的 prefs 键 */
    const val KEY_PREDICTIVE_BACK = "enable_predictive_back"
    /** 全局界面缩放的 prefs 键 */
    const val KEY_PAGE_SCALE = "page_scale"
    /** 顶栏/底栏背景模糊开关的 prefs 键 */
    const val KEY_ENABLE_BLUR = "enable_blur"
    /** 悬浮底栏开关的 prefs 键 */
    const val KEY_FLOATING_BOTTOM_BAR = "enable_floating_bottom_bar"
    /** 悬浮底栏样式的 prefs 键 */
    const val KEY_FLOATING_BOTTOM_BAR_STYLE = "floating_bottom_bar_style"
    /** 分类行多彩徽标开关的 prefs 键 */
    const val KEY_CATEGORY_BADGE_COLORS = "enable_category_badge_colors"
    const val KEY_SHOW_BOTTOM_BAR_LABELS = "show_bottom_bar_labels"
    /** 旧液态玻璃开关的 prefs 键，仅用于兼容已有偏好 */
    const val KEY_FLOATING_BOTTOM_BAR_BLUR = "enable_floating_bottom_bar_blur"

    /** 读取当前全部外壳设置；缩放值夹在 [PageScaleMin]..[PageScaleMax]，缺失键用各自默认值。 */
    fun get(context: Context): ShellSettings = ShellSettings(
        navigationBadge = context.getBoolean(SettingsPrefs, KEY_NAVIGATION_BADGE, true),
        predictiveBack = context.getBoolean(SettingsPrefs, KEY_PREDICTIVE_BACK, true),
        pageScale = normalizePageScale(context.getFloat(SettingsPrefs, KEY_PAGE_SCALE, PageScaleDefault)),
        enableBlur = context.getBoolean(SettingsPrefs, KEY_ENABLE_BLUR, false),
        enableFloatingBottomBar = context.getBoolean(SettingsPrefs, KEY_FLOATING_BOTTOM_BAR, false),
        floatingBottomBarStyle = floatingBottomBarStyle(context),
        categoryBadgeColors = context.getBoolean(SettingsPrefs, KEY_CATEGORY_BADGE_COLORS, true),
        showBottomBarLabels = context.getBoolean(SettingsPrefs, KEY_SHOW_BOTTOM_BAR_LABELS, true),
    )

    /** 解析底栏样式：优先读取新键，缺省时兼容旧液态玻璃开关，否则按 [Classic] 处理。 */
    private fun floatingBottomBarStyle(context: Context): FloatingBottomBarStyle {
        val stored = context.getString(SettingsPrefs, KEY_FLOATING_BOTTOM_BAR_STYLE)
        if (stored.isNotEmpty()) {
            return FloatingBottomBarStyle.fromValue(stored)
        }
        return if (context.getBoolean(SettingsPrefs, KEY_FLOATING_BOTTOM_BAR_BLUR, false)) {
            FloatingBottomBarStyle.LiquidGlass
        } else {
            FloatingBottomBarStyle.Classic
        }
    }
}

/** 底部导航角标开关 */
val LocalEnableNavigationBadge = staticCompositionLocalOf { true }

/** 底栏背景模糊开关。 */
val LocalEnableBlur = staticCompositionLocalOf { false }

/** 悬浮底栏开关。 */
val LocalEnableFloatingBottomBar = staticCompositionLocalOf { false }

/** 当前悬浮底栏样式。 */
val LocalFloatingBottomBarStyle = staticCompositionLocalOf { FloatingBottomBarStyle.Classic }

/** 功能页分类行多彩图标开关（关闭时用主题色单色徽标）。 */
val LocalCategoryBadgeColors = staticCompositionLocalOf { true }

/** 隐藏 COUI 底栏文字时，图标仍保留页签名称供无障碍服务朗读。 */
val LocalShowBottomBarLabels = staticCompositionLocalOf { true }

/**
 * 底部导航角标数据源。
 *
 * 由主页更新检查的结果驱动：发现新版本时在「主页」tab 上显示角标。
 */
@Stable
object ShellBadgeState {
    /** 是否有可用更新；由主页检查更新结果写入，驱动「主页」tab 角标 */
    var updateAvailable by mutableStateOf(false)
}
