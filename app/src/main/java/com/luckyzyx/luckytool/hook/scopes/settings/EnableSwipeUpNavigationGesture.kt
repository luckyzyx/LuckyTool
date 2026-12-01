package com.luckyzyx.luckytool.hook.scopes.settings

import android.content.Context
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker

object EnableSwipeUpNavigationGesture : YukiBaseHooker() {
    override fun onHook() {
        //Source NavBarSettingsValueUtil
        "com.oplus.settings.feature.navbar.NavBarSettingsValueUtil".toClass().resolve().apply {
            firstMethod {
                name = "getGestureUpModeAvailable"
                parameters(Context::class)
                returnType = Int::class
            }.hook {
                intercept(0)
            }
        }
    }
}