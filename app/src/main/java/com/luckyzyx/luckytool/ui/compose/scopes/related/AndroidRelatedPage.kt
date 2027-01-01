package com.luckyzyx.luckytool.ui.compose.scopes.related

import com.luckyzyx.luckytool.R
import com.luckyzyx.luckytool.ui.compose.PageSpec
import com.luckyzyx.luckytool.utils.A12
import com.luckyzyx.luckytool.utils.A16
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.SDK
import com.luckyzyx.luckytool.utils.arraySummaryLine

/**
 * Android 系统页：system 作用域下的系统级开关（GMS 用量限制、root 状态检测、触摸、
 * 高斯模糊等级、LTPO 等）。
 * 每项都显式声明键、默认值与条件可见性（SDK = Android API 级别）。
 */
object AndroidRelatedPage {

    /**
     * 页面声明：注册键 android_related，通知目标为 system、标题与图标取自 android 包名，作用域为 system；
     * 开启重启作用域菜单，DSL 按 Android SDK 与开关状态筛选条目。
     */
    val spec = PageSpec(
        pageKey = "android_related",
        prefsName = ModulePrefs,
        packName = "system",
        displayPackName = "android",
        scopes = arrayOf("system"),
        restartEnabled = true,
    ) {
        val c = requireNotNull(context) { "PageScreen 未注入 Context" }
        switch(
            key = "remove_gms_usage_restrictions",
            title = c.getString(R.string.remove_gms_usage_restrictions),
            summary = arraySummaryLine(c.getString(R.string.need_restart_system)),
        )
        // 只有开启 GMS 用量限制移除后才展示自定义 provisioning 主机名
        if (state.getBoolean("remove_gms_usage_restrictions", false)) {
            editText(
                key = "custom_remote_provisioning_hostname",
                title = c.getString(R.string.custom_remote_provisioning_hostname),
                dialogMessage = arraySummaryLine(
                    c.getString(R.string.custom_remote_provisioning_hostname_summary),
                    c.getString(R.string.need_restart_system),
                ),
                default = "remoteprovisioning.grapheneos.org",
            )
        }
        // root 状态检测替换与不受信任触摸只在 Android 12 及以上提供
        if (SDK >= A12) {
            switch(
                key = "replace_system_root_state_detection",
                title = c.getString(R.string.replace_system_root_state_detection),
                summary = c.getString(R.string.need_restart_system),
            )
            switch(
                key = "allow_untrusted_touch",
                title = c.getString(R.string.allow_untrusted_touch),
                summary = c.getString(R.string.allow_untrusted_touch_summary),
            )
        }
        switch(
            key = "usb_debugging_auto_authorize",
            title = c.getString(R.string.usb_debugging_auto_authorize),
            summary = c.getString(R.string.usb_debugging_auto_authorize_summary),
        )
        switch(
            key = "volume_key_long_press_skip_track",
            title = c.getString(R.string.volume_key_long_press_skip_track),
            summary = c.getString(R.string.volume_key_long_press_skip_track_summary),
        )
        if (state.getBoolean("volume_key_long_press_skip_track", false)) {
            switch(
                key = "volume_key_long_press_skip_track_screen_on",
                title = c.getString(R.string.volume_key_long_press_skip_track_screen_on),
                summary = c.getString(R.string.volume_key_long_press_skip_track_screen_on_summary),
            )
        }
        switch(
            key = "disable_long_press_home_key_start_speech_asssist",
            title = c.getString(R.string.disable_long_press_home_key_start_speech_asssist),
            summary = c.getString(R.string.need_restart_system),
        )
        // 启动应用期间按返回键回到应用只在 Android 16 及以上提供
        if (SDK >= A16) {
            switch(
                key = "back_during_app_launch_goes_to_app",
                title = c.getString(R.string.back_during_app_launch_goes_to_app),
                summary = arraySummaryLine(
                    c.getString(R.string.back_during_app_launch_goes_to_app_summary),
                    c.getString(R.string.need_restart_system),
                ),
            )
        }
        list(
            key = "customized_gaussian_blur_effect_level",
            title = c.getString(R.string.customized_gaussian_blur_effect_level),
            entries = c.resources.getStringArray(R.array.customized_gaussian_blur_effect_level_entries),
            entryValues = arrayOf("-1", "0", "1", "2", "3"),
            default = "-1",
            summary = arraySummaryLine(
                c.getString(R.string.current_mode) + ": %s",
                c.getString(R.string.need_restart_system),
            ),
        )
        group(title = "LTPO") {
            list(
                key = "set_ltpo_refresh_rate_mode",
                title = c.getString(R.string.set_ltpo_refresh_rate_mode),
                entries = c.resources.getStringArray(R.array.set_ltpo_refresh_rate_mode_entries),
                entryValues = arrayOf("0", "1", "2"),
                default = "0",
                summary = arraySummaryLine(
                    c.getString(R.string.current_mode) + ": %s",
                    c.getString(R.string.need_restart_system),
                ),
            )
            // LTPO 刷新率模式选中取值 "1" 时才展示该附加开关
            if (state.getString("set_ltpo_refresh_rate_mode", "0") == "1") {
                switch(
                    key = "enable_full_brightness_refresh_rate_minimum_one",
                    title = c.getString(R.string.enable_full_brightness_refresh_rate_minimum_one),
                    summary = arraySummaryLine(
                        c.getString(R.string.enable_full_brightness_refresh_rate_minimum_one_summary),
                        c.getString(R.string.need_restart_system),
                    ),
                )
            }
        }
    }
}