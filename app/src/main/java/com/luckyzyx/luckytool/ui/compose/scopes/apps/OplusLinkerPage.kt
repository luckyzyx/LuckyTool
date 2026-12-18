package com.luckyzyx.luckytool.ui.compose.scopes.apps

import com.luckyzyx.luckytool.R
import com.luckyzyx.luckytool.ui.compose.PageSpec
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.getOSVersionCode

/**
 * 互联页：强制开启与 iPhone 互通支持的开关。
 * 仅在 osCode >= 37 时渲染；改动需要重启系统。
 */
object OplusLinkerPage {

    /** 互联页配置：宿主包 com.oplus.linker，作用域同时含联系人、蓝牙与 systemui，iPhone 互通项仅在 osCode >= 37 渲染。 */
    val spec = PageSpec(
        pageKey = "oplus_linker",
        prefsName = ModulePrefs,
        packName = "com.oplus.linker",
        scopes = arrayOf("com.oplus.linker", "com.android.contacts", "com.android.bluetooth"),
    ) {
        val c = requireNotNull(context) { "PageScreen 未注入 Context" }
        // iPhone 互通支持依赖 ColorOS 37 起的宿主接口，低版本不渲染
        if (getOSVersionCode >= 37) {
            switch(
                key = "force_enable_iphone_shared_support",
                title = c.getString(R.string.force_enable_iphone_shared_support),
                summary = c.getString(R.string.need_restart_system),
            )
        }
    }
}