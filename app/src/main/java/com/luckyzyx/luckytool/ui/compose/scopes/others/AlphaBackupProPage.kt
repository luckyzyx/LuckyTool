package com.luckyzyx.luckytool.ui.compose.scopes.others

import com.luckyzyx.luckytool.R
import com.luckyzyx.luckytool.ui.compose.PageSpec
import com.luckyzyx.luckytool.utils.ModulePrefs

/**
 * Alpha Backup Pro 页：Pro 授权检查的屏蔽开关（写入 com.ruet_cse_1503050.ragib.appbackup.pro）。
 */
object AlphaBackupProPage {

    /** 页面声明：注册键 alpha_backup_pro，宿主与作用域为 com.ruet_cse_1503050.ragib.appbackup.pro，开启重启作用域菜单；内容为屏蔽 Pro 授权检查开关。 */
    val spec = PageSpec(
        pageKey = "alpha_backup_pro",
        prefsName = ModulePrefs,
        packName = "com.ruet_cse_1503050.ragib.appbackup.pro",
        scopes = arrayOf("com.ruet_cse_1503050.ragib.appbackup.pro"),
        restartEnabled = true,
    ) {
        val c = requireNotNull(context) { "PageScreen 未注入 Context" }
        switch(
            key = "remove_check_license",
            title = c.getString(R.string.remove_pro_license),
        )
    }
}