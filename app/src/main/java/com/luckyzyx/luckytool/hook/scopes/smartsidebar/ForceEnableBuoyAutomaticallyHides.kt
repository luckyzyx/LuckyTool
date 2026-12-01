package com.luckyzyx.luckytool.hook.scopes.smartsidebar

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker

object ForceEnableBuoyAutomaticallyHides : YukiBaseHooker() {
    override fun onHook() {
        //Source EdgePanelUtils
        "com.coloros.edgepanel.utils.EdgePanelUtils".toClass().resolve().apply {
            firstMethodOrNull { name = "isMetaDataSupportByPackage";parameterCount = 2 }?.hook {
                after {
                    val packName = firstArg().get<String>() ?: ""
                    val key = lastArg().get<String>() ?: ""
                    if (packName == "com.android.systemui" && key == "sidebar_gesture_support") result = true
                }
            }
        }
    }
}