@file:Suppress("unused")

package com.luckyzyx.luckytool.utils

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import androidx.appcompat.app.AppCompatDelegate
import com.luckyzyx.luckytool.ui.theme.ColorMode

/**
 * 应用主题工具：管理动态取色偏好、夜间模式判定与 AppCompat 默认夜间模式的初始化。
 * 偏好统一读写 SettingsPrefs。
 */
object ThemeUtils {

    /** 动态取色是否生效：偏好开启且系统为 Android 12（API 31）及以上 */
    fun isDynamicColorsEnabled(context: Context): Boolean {
        val enable = context.getBoolean(SettingsPrefs, "use_dynamic_color", true)
        // Android 12 以下没有系统动态取色能力，偏好开启也不会生效
        return enable && Build.VERSION.SDK_INT >= 31
    }

    /** 写入动态取色偏好；是否真正生效还取决于 [isDynamicColorsEnabled] 的系统版本判断 */
    fun setDynamicColorsEnabled(context: Context, enabled: Boolean) {
        context.putBoolean(SettingsPrefs, "use_dynamic_color", enabled)
    }

    /**
     * 是否为夜间模式
     */
    val Context.isNightMode get() = isNightMode(resources.configuration)

    /**
     * 是否为夜间模式
     * @param configuration Configuration
     * @return Boolean
     */
    fun isNightMode(configuration: Configuration): Boolean {
        return (configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    }

    /**
     * 存量 `dark_theme` 取值 → AppCompatDelegate 夜间模式
     *
     * 取值表与 Compose 侧 [ColorMode] 共用一份（0 跟随系统 / 1 深色 / 2 浅色 /
     * 3 深色 AMOLED，4-7 为 Monet 变体），避免此处再写一套映射导致平台主题与
     * Compose 界面的明暗错位（曾造成深色模式下图标不可见）。
     * @param stored String 偏好中存储的取值
     * @return Int AppCompatDelegate.MODE_NIGHT_*
     */
    fun nightModeFor(stored: String): Int {
        val mode = ColorMode.fromValue(stored.toIntOrNull() ?: 0)
        return when {
            mode.isSystem -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
            mode.isDark -> AppCompatDelegate.MODE_NIGHT_YES
            else -> AppCompatDelegate.MODE_NIGHT_NO
        }
    }

    /**
     * 按偏好 dark_theme 设置 AppCompatDelegate 的默认夜间模式，应在 Activity 创建前调用。
     * @param context Context
     */
    fun initTheme(context: Context) {
        val stored = context.getString(SettingsPrefs, "dark_theme", "0")
        AppCompatDelegate.setDefaultNightMode(nightModeFor(stored))
    }
}