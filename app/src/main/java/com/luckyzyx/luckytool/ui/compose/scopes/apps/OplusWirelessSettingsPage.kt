package com.luckyzyx.luckytool.ui.compose.scopes.apps

import com.luckyzyx.luckytool.R
import com.luckyzyx.luckytool.ui.compose.PageSpec
import com.luckyzyx.luckytool.utils.ModulePrefs

/**
 * 无线设置页：WiFi 详情页显示网关、AirPods 左右耳电量与原生 AirPods 支持的开关。
 */
object OplusWirelessSettingsPage {

    /** 页面声明：注册键 oplus_wireless_settings，宿主与作用域为 com.oplus.wirelesssettings；内容为 WiFi 详情页显示网关开关。 */
    val spec = PageSpec(
        pageKey = "oplus_wireless_settings",
        prefsName = ModulePrefs,
        packName = "com.oplus.wirelesssettings",
        scopes = arrayOf("com.oplus.wirelesssettings", "com.android.bluetooth"),
    ) {
        val c = requireNotNull(context) { "PageScreen 未注入 Context" }
        switch(
            key = "enable_wifi_details_display_gateway",
            title = c.getString(R.string.enable_wifi_details_display_gateway),
        )
        switch(
            key = "show_airpods_left_right_battery",
            title = c.getString(R.string.show_airpods_left_right_battery),
            summary = c.getString(R.string.show_airpods_left_right_battery_summary),
        )
        switch(
            key = "enable_native_airpods_support",
            title = c.getString(R.string.enable_native_airpods_support),
            summary = c.getString(R.string.enable_native_airpods_support_summary),
        )
    }
}