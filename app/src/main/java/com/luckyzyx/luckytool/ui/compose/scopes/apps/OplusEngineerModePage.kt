package com.luckyzyx.luckytool.ui.compose.scopes.apps

import com.luckyzyx.luckytool.R
import com.luckyzyx.luckytool.ui.compose.PageSpec
import com.luckyzyx.luckytool.utils.ModulePrefs

/**
 * 工程模式页：解锁隐藏选项的开关。
 */
object OplusEngineerModePage {

    /** 工程模式页配置：宿主包 com.oplus.engineermode 及单包作用域，声明解锁隐藏选项开关。 */
    val spec = PageSpec(
        pageKey = "oplus_engineer_mode",
        prefsName = ModulePrefs,
        packName = "com.oplus.engineermode",
        scopes = arrayOf("com.oplus.engineermode"),
        restartEnabled = true,
    ) {
        val c = requireNotNull(context) { "PageScreen 未注入 Context" }
        switch(
            key = "unlock_some_hidden_options",
            title = c.getString(R.string.unlock_some_hidden_options),
        )
    }
}