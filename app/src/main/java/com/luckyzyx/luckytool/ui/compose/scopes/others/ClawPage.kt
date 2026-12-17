package com.luckyzyx.luckytool.ui.compose.scopes.others

import com.luckyzyx.luckytool.R
import com.luckyzyx.luckytool.ui.compose.PageSpec
import com.luckyzyx.luckytool.utils.ModulePrefs

/**
 * 小布空间（Claw）页：root 检测的屏蔽开关（写入 com.oplus.claw）。
 */
object ClawPage {

    /** 页面声明：注册键 claw，宿主与作用域为 com.oplus.claw，开启重启作用域菜单；内容为 root 检测屏蔽开关。 */
    val spec = PageSpec(
        pageKey = "claw",
        prefsName = ModulePrefs,
        packName = "com.oplus.claw",
        scopes = arrayOf("com.oplus.claw"),
        restartEnabled = true,
    ) {
        val c = requireNotNull(context) { "PageScreen 未注入 Context" }
        switch(
            key = "remove_root_detection",
            title = c.getString(R.string.remove_root_detection),
            summary = c.getString(R.string.remove_root_detection_summary),
        )
    }
}