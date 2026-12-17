package com.luckyzyx.luckytool.ui.compose.scopes.apps

import com.luckyzyx.luckytool.R
import com.luckyzyx.luckytool.ui.compose.PageSpec
import com.luckyzyx.luckytool.utils.ModulePrefs

/**
 * 主题商店页：解锁 VIP 的开关。
 */
object OplusThemeStorePage {

    /** 页面声明：注册键 theme_store，宿主与作用域为 com.heytap.themestore，开启重启作用域菜单；内容为 VIP 解锁开关。 */
    val spec = PageSpec(
        pageKey = "theme_store",
        prefsName = ModulePrefs,
        packName = "com.heytap.themestore",
        scopes = arrayOf("com.heytap.themestore"),
        restartEnabled = true,
    ) {
        val c = requireNotNull(context) { "PageScreen 未注入 Context" }
        switch(
            key = "unlock_themestore_vip",
            title = c.getString(R.string.unlock_themestore_vip),
            summary = c.getString(R.string.unlock_themestore_vip_summary),
        )
    }
}