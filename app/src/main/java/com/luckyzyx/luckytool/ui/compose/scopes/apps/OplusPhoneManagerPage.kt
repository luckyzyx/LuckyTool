package com.luckyzyx.luckytool.ui.compose.scopes.apps

import com.luckyzyx.luckytool.R
import com.luckyzyx.luckytool.ui.compose.PageSpec
import com.luckyzyx.luckytool.utils.ModulePrefs

/**
 * 手机管家页：去掉病毒风险通知与加入白名单倒计时的开关。
 */
object OplusPhoneManagerPage {

    /** 页面声明：注册键 oplus_phone_manager，宿主与作用域为 com.coloros.phonemanager，内容为病毒风险通知与白名单倒计时开关。 */
    val spec = PageSpec(
        pageKey = "oplus_phone_manager",
        prefsName = ModulePrefs,
        packName = "com.coloros.phonemanager",
        scopes = arrayOf("com.coloros.phonemanager"),
    ) {
        val c = requireNotNull(context) { "PageScreen 未注入 Context" }
        switch(
            key = "remove_virus_risk_notification_in_phone_manager",
            title = c.getString(R.string.remove_virus_risk_notification_in_phone_manager),
        )
        switch(
            key = "remove_countdown_add_virus_app_whitelist",
            title = c.getString(R.string.remove_countdown_add_virus_app_whitelist),
        )
    }
}