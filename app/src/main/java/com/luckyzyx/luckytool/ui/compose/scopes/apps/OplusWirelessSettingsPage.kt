package com.luckyzyx.luckytool.ui.compose.scopes.apps

import com.luckyzyx.luckytool.R
import com.luckyzyx.luckytool.ui.compose.PageSpec
import com.luckyzyx.luckytool.utils.ModulePrefs

/**
 * 无线设置页：WiFi 详情页显示网关的开关。
 */
object OplusWirelessSettingsPage {

    /** 页面声明：注册键 oplus_wireless_settings，宿主与作用域为 com.oplus.wirelesssettings；内容为 WiFi 详情页显示网关开关。 */
    val spec = PageSpec(
        pageKey = "oplus_wireless_settings",
        prefsName = ModulePrefs,
        packName = "com.oplus.wirelesssettings",
        scopes = arrayOf("com.oplus.wirelesssettings"),
    ) {
        val c = requireNotNull(context) { "PageScreen 未注入 Context" }
        switch(
            key = "enable_wifi_details_display_gateway",
            title = c.getString(R.string.enable_wifi_details_display_gateway),
        )
    }
}