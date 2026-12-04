package com.luckyzyx.luckytool.hook.scopes.android

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.utils.A14
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.SDK

object AllowUntrustedTouch : YukiBaseHooker() {
    override fun onHook() {
        val isEnable = preferences(ModulePrefs).getBoolean("allow_untrusted_touch", false)

        //Source UntrustedTouchController
        "com.android.server.input.UntrustedTouchController".toClass().resolve().apply {
            firstMethod { name = "isOplusTrustedApp" }.intercept { if (isEnable) true else proceed() }
            firstMethod { name = "showTipsDialog" }.intercept { if (isEnable) null else proceed() }
        }
        //Source WindowStateExtImpl
        "com.android.server.wm.WindowStateExtImpl".toClass().resolve().apply {
            firstMethod { name = "isOplusTrustedWindow" }.intercept { if (isEnable) true else proceed() }
        }
        if (SDK >= A14) return
        //Source InputManager
        "android.hardware.input.InputManager".toClass().resolve().apply {
            firstMethod { name = "getBlockUntrustedTouchesMode" }.intercept { if (isEnable) 0 else proceed() }
        }
    }
}