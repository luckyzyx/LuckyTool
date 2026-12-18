package com.luckyzyx.luckytool.ui.compose.scopes.apps

import com.luckyzyx.luckytool.R
import com.luckyzyx.luckytool.ui.compose.PageSpec
import com.luckyzyx.luckytool.utils.ModulePrefs

/**
 * NFC 页：扫描到 NFC 标签时自动点击的开关，改动需要重启系统。
 */
object OplusNfcPage {

    /** NFC 页配置：宿主包 com.android.nfc 及单包作用域，声明扫描 NFC 标签自动点击开关。 */
    val spec = PageSpec(
        pageKey = "oplus_nfc",
        prefsName = ModulePrefs,
        packName = "com.android.nfc",
        scopes = arrayOf("com.android.nfc"),
        restartEnabled = true,
    ) {
        val c = requireNotNull(context) { "PageScreen 未注入 Context" }
        switch(
            key = "scan_nfc_tag_auto_click",
            title = c.getString(R.string.scan_nfc_tag_auto_click),
            summary = c.getString(R.string.need_restart_system),
        )
    }
}