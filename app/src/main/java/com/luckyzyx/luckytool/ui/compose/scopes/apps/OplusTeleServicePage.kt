package com.luckyzyx.luckytool.ui.compose.scopes.apps

import com.luckyzyx.luckytool.R
import com.luckyzyx.luckytool.ui.compose.PageSpec
import com.luckyzyx.luckytool.utils.A13
import com.luckyzyx.luckytool.utils.A14
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.SDK
import com.luckyzyx.luckytool.utils.checkPackName

/**
 * 电话服务页：强制显示 5G 开关、VoLTE 与首选网络类型，以及声音封印通话的开关。
 * 整页要求 SDK >= Android 13 且装有 com.android.phone（见 spec.isVisible）；
 * 前三个开关要求 SDK >= A13，声音封印通话要求 SDK >= A14。
 */
object OplusTeleServicePage {

    /**
     * 页面声明：注册键 oplus_tele_service，宿主包名为 com.android.phone，作用域覆盖电话与来电界面；
     * 仅 Android 13 及以上且安装电话应用时展示，DSL 再按 SDK 筛选各开关。
     */
    val spec = PageSpec(
        pageKey = "oplus_tele_service",
        prefsName = ModulePrefs,
        packName = "com.android.phone",
        scopes = arrayOf("com.android.phone", "com.android.incallui"),
        isVisible = { SDK >= A13 && checkPackName("com.android.phone") },
    ) {
        val c = requireNotNull(context) { "PageScreen 未注入 Context" }
        // 5G 开关、VoLTE 与首选网络类型只在 Android 13 及以上提供
        if (SDK >= A13) {
            switch(
                key = "force_display_five_g_switch",
                title = c.getString(R.string.force_display_five_g_switch),
            )
            switch(
                key = "force_display_volte_calls",
                title = c.getString(R.string.force_display_volte_calls),
            )
            switch(
                key = "force_display_preferred_network_type",
                title = c.getString(R.string.force_display_preferred_network_type),
            )
        }
        // 声音封印通话只在 Android 14 及以上提供
        if (SDK >= A14) {
            switch(
                key = "enable_sound_sealed_call",
                title = c.getString(R.string.enable_sound_sealed_call),
            )
        }
    }
}