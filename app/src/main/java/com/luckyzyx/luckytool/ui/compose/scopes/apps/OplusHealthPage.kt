package com.luckyzyx.luckytool.ui.compose.scopes.apps

import com.luckyzyx.luckytool.R
import com.luckyzyx.luckytool.ui.compose.PageSpec
import com.luckyzyx.luckytool.utils.ModulePrefs

/**
 * 健康页：去掉 Root 检测提示对话框的开关。
 */
object OplusHealthPage {

    /** 健康页配置：宿主包 com.heytap.health 及单包作用域，声明去掉 Root 检测对话框开关。 */
    val spec = PageSpec(
        pageKey = "oplus_health",
        prefsName = ModulePrefs,
        packName = "com.heytap.health",
        scopes = arrayOf("com.heytap.health"),
        restartEnabled = true,
    ) {
        val c = requireNotNull(context) { "PageScreen 未注入 Context" }
        switch(
            key = "remove_health_root_check_dialog",
            title = c.getString(R.string.remove_health_root_check_dialog),
        )
    }
}