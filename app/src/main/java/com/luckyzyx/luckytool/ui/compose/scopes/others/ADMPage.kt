package com.luckyzyx.luckytool.ui.compose.scopes.others

import com.luckyzyx.luckytool.R
import com.luckyzyx.luckytool.ui.compose.PageSpec
import com.luckyzyx.luckytool.utils.ModulePrefs

/**
 * ADM 页：Pro 解锁与线程数档位（写入 com.dv.adm）。
 */
object ADMPage {

    /** 页面声明：注册键 adm，宿主与作用域为 com.dv.adm，开启重启作用域菜单；内容为 Pro 解锁与线程数档位（0/32/64/128）。 */
    val spec = PageSpec(
        pageKey = "adm",
        prefsName = ModulePrefs,
        packName = "com.dv.adm",
        scopes = arrayOf("com.dv.adm"),
        restartEnabled = true,
    ) {
        val c = requireNotNull(context) { "PageScreen 未注入 Context" }
        switch(
            key = "adm_unlock_pro",
            title = c.getString(R.string.adm_unlock_pro),
        )
        list(
            key = "adm_unlock_more_threads",
            title = c.getString(R.string.adm_unlock_more_threads),
            entries = c.resources.getStringArray(R.array.adm_unlock_more_threads_entries),
            entryValues = arrayOf("0", "32", "64", "128"),
            default = "0",
            summary = c.getString(R.string.current_mode) + ": %s",
        )
    }
}