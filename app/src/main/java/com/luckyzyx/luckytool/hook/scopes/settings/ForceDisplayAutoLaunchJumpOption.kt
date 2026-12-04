package com.luckyzyx.luckytool.hook.scopes.settings

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker

object ForceDisplayAutoLaunchJumpOption : YukiBaseHooker() {
    override fun onHook() {
        //Source AutoLaunchMgrPreferenceController
        "com.oplus.settings.feature.appmanager.controller.AutoLaunchMgrPreferenceController".toClass()
            .resolve().apply {
                firstMethod { name = "getAvailabilityStatus" }.intercept { 0 }
            }
    }
}