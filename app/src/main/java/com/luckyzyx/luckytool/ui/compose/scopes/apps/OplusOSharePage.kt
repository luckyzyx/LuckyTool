package com.luckyzyx.luckytool.ui.compose.scopes.apps

import com.luckyzyx.luckytool.R
import com.luckyzyx.luckytool.ui.compose.PageSpec
import com.luckyzyx.luckytool.utils.ModulePrefs

/**
 * OShare 页：去掉互传关闭倒计时的开关。
 */
object OplusOSharePage {

    /** OShare 页配置：宿主包 com.coloros.oshare 及单包作用域，声明去掉互传关闭倒计时开关。 */
    val spec = PageSpec(
        pageKey = "oplus_oshare",
        prefsName = ModulePrefs,
        packName = "com.coloros.oshare",
        scopes = arrayOf("com.coloros.oshare"),
        restartEnabled = true,
    ) {
        val c = requireNotNull(context) { "PageScreen 未注入 Context" }
        switch(
            key = "remove_oshare_close_countdown",
            title = c.getString(R.string.remove_oshare_close_countdown),
        )
    }
}