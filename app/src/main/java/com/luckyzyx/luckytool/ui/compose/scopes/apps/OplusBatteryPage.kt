package com.luckyzyx.luckytool.ui.compose.scopes.apps

import com.luckyzyx.luckytool.R
import com.luckyzyx.luckytool.ui.compose.PageSpec
import com.luckyzyx.luckytool.utils.A13
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.SDK
import com.luckyzyx.luckytool.utils.sendPrefsValue

/**
 * 电池页：电池健康度、充电与耗电优化相关的开关与取值。
 */
object OplusBatteryPage {

    /** 电池页配置：宿主包 com.oplus.battery 及单包作用域，按 Android 版本与开关状态声明电池健康、充电与耗电优化项。 */
    val spec = PageSpec(
        pageKey = "oplus_battery",
        prefsName = ModulePrefs,
        packName = "com.oplus.battery",
        scopes = arrayOf("com.oplus.battery"),
        restartEnabled = true,
    ) {
        val c = requireNotNull(context) { "PageScreen 未注入 Context" }
        // 电池健康相关项依赖 Android 13 起的框架字段，低版本整组不渲染
        if (SDK >= A13) {
            switch(
                key = "open_battery_health",
                title = c.getString(R.string.open_battery_health),
                summary = c.getString(R.string.open_battery_health_summary),
            )
            // 自定义百分比与模块计算开关只在开启电池健康后提供
            if (state.getBoolean("open_battery_health", false)) {
                editText(
                    key = "customize_battery_health_data_percentage",
                    title = c.getString(R.string.customize_battery_health_data_percentage),
                    dialogMessage = c.getString(R.string.customize_battery_health_data_percentage),
                    default = "",
                )
                switch(
                    key = "display_module_calculates_battery_health_data",
                    title = c.getString(R.string.display_module_calculates_battery_health_data),
                    summary = c.getString(R.string.display_module_calculates_battery_health_data_summary),
                )
            }
            switch(
                key = "enable_stop_charging_at_80",
                title = c.getString(R.string.enable_stop_charging_at_80),
            )
            switch(
                key = "show_phone_usage_screen_time",
                title = c.getString(R.string.show_phone_usage_screen_time),
            )
            switch(
                key = "open_screen_power_save",
                title = c.getString(R.string.open_screen_power_save),
                summary = c.getString(R.string.open_screen_power_save_summary),
            )
        }
        switch(
            key = "remove_auto_enter_super_power_save",
            title = c.getString(R.string.remove_auto_enter_super_power_save),
            summary = c.getString(R.string.remove_auto_enter_super_power_save_summary),
            // 该键由 SystemUI 进程读取，写盘后经 dataChannel 推送给已驻留的宿主监听
            onChange = {
                c.sendPrefsValue(
                    "com.android.systemui", "remove_auto_enter_super_power_save", it
                )
            },
        )
        switch(
            key = "remove_battery_temperature_control",
            title = c.getString(R.string.remove_battery_temperature_control),
            summary = c.getString(R.string.remove_battery_temperature_control_summary),
        )
        group(title = c.getString(R.string.BatteryOptimization)) {
            switch(
                key = "remove_battery_restrict_plugin",
                title = c.getString(R.string.remove_battery_restrict_plugin),
            )
            switch(
                key = "keep_google_services_network",
                title = c.getString(R.string.keep_google_services_network),
                summary = c.getString(R.string.keep_google_services_network_summary),
            )
            switch(
                key = "restore_default_battery_optimization_whitelist",
                title = c.getString(R.string.restore_default_battery_optimization_whitelist),
            )
        }
    }
}