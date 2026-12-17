package com.luckyzyx.luckytool.ui.theme

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import com.luckyzyx.luckytool.utils.SettingsPrefs
import com.luckyzyx.luckytool.utils.getBoolean
import com.luckyzyx.luckytool.utils.getInt
import com.luckyzyx.luckytool.utils.getString
import com.materialkolor.PaletteStyle
import com.materialkolor.dynamiccolor.ColorSpec

/**
 * 主题模式。
 *
 * 注意 [value] 不是枚举声明顺序，而是偏好键 `SettingsPrefs["dark_theme"]` 的存量取值：
 * 0 跟随系统 / 1 深色 / 2 浅色 / 3 深色(AMOLED) 沿用旧版 `res/values/arrays.xml` 的
 * `dark_theme` 条目顺序（旧版 DropDownPreference 的 entryValues 即 0/1/2），
 * 4-7 为动态取色(Monet)的同义变体，规则为
 * 「非 Monet 值 + 4」（4 跟随系统 / 5 深色 / 6 浅色 / 7 深色 AMOLED）。
 * 因此升级不会改变既有观感：旧版存下的「总是开启(1)」仍解析为深色。
 * 3 / 7 仅为存量兼容保留、不再写入：纯黑与明暗分开存，见 [ThemeController.KEY_DARK_AMOLED]。
 *
 * 该取值表同时被 [com.luckyzyx.luckytool.utils.ThemeUtils] 用于设置 Activity 的
 * DayNight 模式。两侧必须保持同一明暗：Compose 界面为深色而平台主题为浅色时，
 * 矢量图的 `?attr/colorControlNormal` 会解析成浅色主题下的黑色，深色界面上图标不可见。
 */
enum class ColorMode(val value: Int) {
    /** 跟随系统明暗，存量值 0。 */
    SYSTEM(0),
    /** 固定浅色，存量值 2。 */
    LIGHT(2),
    /** 固定深色，存量值 1。 */
    DARK(1),
    /** 存量合并写法「深色 + AMOLED」，存量值 3；是否纯黑改由 [AppSettings.amoled] 决定。 */
    DARK_AMOLED(3),
    /** 动态取色且跟随系统明暗，存量值 4。 */
    MONET_SYSTEM(4),
    /** 动态取色且固定浅色，存量值 6。 */
    MONET_LIGHT(6),
    /** 动态取色且固定深色，存量值 5。 */
    MONET_DARK(5),
    /** 动态取色且使用存量合并写法「深色 + AMOLED」，存量值 7。 */
    MONET_DARK_AMOLED(7);

    /** 是否跟随系统明暗 */
    val isSystem: Boolean
        get() = this == SYSTEM || this == MONET_SYSTEM

    /** 是否为深色 */
    val isDark: Boolean
        get() = this == DARK || this == MONET_DARK || this == DARK_AMOLED || this == MONET_DARK_AMOLED

    /** 存量取值里是否编码了 AMOLED 纯黑（3 / 7）；运行期是否纯黑看 [AppSettings.amoled] */
    val isAmoled: Boolean
        get() = this == DARK_AMOLED || this == MONET_DARK_AMOLED

    /** 是否走动态取色（Follow system color）分支 */
    val isMonet: Boolean
        get() = this == MONET_SYSTEM || this == MONET_LIGHT || this == MONET_DARK || this == MONET_DARK_AMOLED

    /** 明暗三档轴：跟随系统 / 浅色 / 深色；深色的各种存量取值（AMOLED、Monet）都折算到深色 */
    val modeAxis: ColorMode
        get() = when {
            isSystem -> SYSTEM
            isDark -> DARK
            else -> LIGHT
        }

    /** 去动态取色：保留明暗与 AMOLED 语义 */
    fun toNonMonetMode(): ColorMode = when (this) {
        MONET_SYSTEM -> SYSTEM
        MONET_LIGHT -> LIGHT
        MONET_DARK -> DARK
        MONET_DARK_AMOLED -> DARK_AMOLED
        else -> this
    }

    /** 加动态取色：保留明暗与 AMOLED 语义 */
    fun toMonetMode(): ColorMode = when (this) {
        SYSTEM -> MONET_SYSTEM
        LIGHT -> MONET_LIGHT
        DARK -> MONET_DARK
        DARK_AMOLED -> MONET_DARK_AMOLED
        else -> this
    }

    /** 偏好存量值与模式枚举之间的映射。 */
    companion object {
        /** 按 `dark_theme` 存量整数还原模式；未知值按跟随系统处理。 */
        fun fromValue(value: Int): ColorMode = entries.firstOrNull { it.value == value } ?: SYSTEM
    }
}

/**
 * SPEC_2025 只对部分调色风格实现了算法，其余风格需回退到 SPEC_2021。
 */
val PaletteStyle.supportsSpec2025: Boolean
    get() = this == PaletteStyle.TonalSpot ||
            this == PaletteStyle.Neutral ||
            this == PaletteStyle.Vibrant ||
            this == PaletteStyle.Expressive

/** 取色规格按调色风格做有效值回退 */
fun ColorSpec.SpecVersion.effectiveFor(style: PaletteStyle): ColorSpec.SpecVersion =
    if (this == ColorSpec.SpecVersion.SPEC_2025 && !style.supportsSpec2025) {
        ColorSpec.SpecVersion.SPEC_2021
    } else {
        this
    }

/** 主题相关的应用设置快照 */
data class AppSettings(
    /** 明暗模式，含存量 Monet / AMOLED 编码。 */
    val colorMode: ColorMode = ColorMode.SYSTEM,
    /** 深色下是否使用 AMOLED 纯黑；明暗实际为浅色时不起作用 */
    val amoled: Boolean = false,
    /** 用户选择的主题色 ARGB；0 表示未选自定义色，回落默认种子色（动态取色开启时该值不参与） */
    val keyColor: Int = 0,
    /** material-kolor 调色风格，默认 TonalSpot。 */
    val paletteStyle: PaletteStyle = PaletteStyle.TonalSpot,
    /** 取色色彩规格；风格不支持 SPEC_2025 时运行期回退 SPEC_2021（见 `effectiveFor`） */
    val colorSpec: ColorSpec.SpecVersion = ColorSpec.SpecVersion.SPEC_2025,
    /** Material 线是否允许系统动态取色（Android 12+ 才生效）。 */
    val dynamicColor: Boolean = true,
    /** COUI 线是否跟随 Material 取色；false 表示使用 COUI 自带预设配色 */
    val couiDynamicColor: Boolean = false,
    /** COUI 线是否绘制描边与内光晕（轮廓光）；关闭后模糊、材质与外投影照旧 */
    val couiContourGlow: Boolean = true,
)

/** 主题偏好读取。 */
object ThemeController {

    /** 界面风格偏好键：ui_mode，取值 "coui" / "material"。 */
    const val KEY_UI_MODE = "ui_mode"

    /** COUI 线专用取色开关：开启后跟随 Material 取色设置，关闭则使用 COUI 预设配色。 */
    const val KEY_COUI_DYNAMIC_COLOR = "coui_dynamic_color"

    /** COUI 线轮廓光开关：控制组件表面描边与内光晕，不影响模糊、材质与外投影。 */
    const val KEY_COUI_CONTOUR_GLOW = "coui_contour_glow"

    /** 深色纯黑开关：与明暗分开存，跟随系统时同样生效；旧版把 AMOLED 编码在 dark_theme 的 3 / 7 里。 */
    const val KEY_DARK_AMOLED = "dark_theme_amoled"

    /**
     * 读取界面风格偏好并归一为当前设备可用的取值，低版本设备上的 COUI 残留值回落 Material。
     */
    fun getUiMode(context: Context): UiMode = UiMode.fromValue(
        context.getString(SettingsPrefs, KEY_UI_MODE, UiMode.DEFAULT_VALUE)
    ).coerceAvailable()

    /**
     * 读取主题设置。
     *
     * Material 线的取色由 key_color / use_dynamic_color 决定；COUI 线由 coui_dynamic_color
     * 决定使用 COUI 预设配色还是跟随同一份取色设置，跟随时才把结果翻译成 COUI 语义色。
     * COUI 线的轮廓光另由 coui_contour_glow 控制，与配色选择互不影响。
     */
    fun getAppSettings(context: Context): AppSettings {
        // dark_theme 存的是整数字符串，非数字脏值按跟随系统(0)处理
        val colorMode = ColorMode.fromValue(
            context.getString(SettingsPrefs, "dark_theme", "0").toIntOrNull() ?: 0
        )
        // 键缺失时回落存量取值：旧版把 AMOLED 编进 dark_theme 的 3 / 7，升级后开关仍是当时的观感
        val amoled = context.getBoolean(SettingsPrefs, KEY_DARK_AMOLED, colorMode.isAmoled)
        // key_color：0 表示未选自定义主题色
        val keyColor = context.getInt(SettingsPrefs, "key_color", 0)
        // 枚举名未知（偏好来自更高版本等）时回落默认风格
        val paletteStyle = PaletteStyle.entries.firstOrNull {
            it.name == context.getString(
                SettingsPrefs,
                "palette_style",
                PaletteStyle.TonalSpot.name
            )
        } ?: PaletteStyle.TonalSpot
        // 规格名未知时同样回落 SPEC_2025
        val colorSpec = ColorSpec.SpecVersion.entries.firstOrNull {
            it.name == context.getString(
                SettingsPrefs,
                "color_spec",
                ColorSpec.SpecVersion.SPEC_2025.name
            )
        } ?: ColorSpec.SpecVersion.SPEC_2025
        // Material 线默认开启动态取色，但 Android 12 以下不会实际走壁纸取色
        val dynamicColor = context.getBoolean(SettingsPrefs, "use_dynamic_color", true)
        // COUI 线默认使用自带预设配色，不跟随 Material 取色
        val couiDynamicColor = context.getBoolean(SettingsPrefs, KEY_COUI_DYNAMIC_COLOR, false)
        // 默认开启，与 COUI 库的默认观感一致
        val couiContourGlow = context.getBoolean(SettingsPrefs, KEY_COUI_CONTOUR_GLOW, true)
        return AppSettings(
            colorMode = colorMode,
            amoled = amoled,
            keyColor = keyColor,
            paletteStyle = paletteStyle,
            colorSpec = colorSpec,
            dynamicColor = dynamicColor,
            couiDynamicColor = couiDynamicColor,
            couiContourGlow = couiContourGlow,
        )
    }
}

/**
 * 主题偏好变更通知：主题页写入偏好后自增 [revision]，让 [AppTheme] 重新读取主题设置，
 * 从而在页内即时预览配色，不必 recreate Activity 即生效。
 */
object ThemePrefs {
    /** 主题偏好版本号；主题页写入偏好后自增，驱动 [AppTheme] 重新读取设置。 */
    var revision by mutableIntStateOf(0)
        private set

    /** 主题页写入偏好后调用：自增 [revision]，让组合中的主题即时读取新值。 */
    fun notifyChanged() {
        revision++
    }
}

/** 当前颜色模式（组合期内由主题入口按偏好下发，默认跟随系统） */
val LocalColorMode = staticCompositionLocalOf { ColorMode.SYSTEM }

/**
 * 组合期内当前模式是否为显式深色（[ColorMode.isDark]）；
 * 跟随系统（[ColorMode.SYSTEM] / [ColorMode.MONET_SYSTEM]）时恒为 false，需另按系统明暗判断。
 */
val isInDarkTheme: Boolean
    @Composable @ReadOnlyComposable
    get() = LocalColorMode.current.isDark