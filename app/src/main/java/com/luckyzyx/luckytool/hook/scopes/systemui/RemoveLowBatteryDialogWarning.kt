package com.luckyzyx.luckytool.hook.scopes.systemui

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.VariousClass
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker

object RemoveLowBatteryDialogWarning : YukiBaseHooker() {
    override fun onHook() {
        //Source OplusPowerNotificationWarnings
        VariousClass(
            "com.oplusos.systemui.notification.power.OplusPowerNotificationWarnings", //C13
            "com.oplus.systemui.statusbar.notification.power.OplusPowerNotificationWarnings" //C14
        ).toClass().resolve().apply {
            firstMethodOrNull { name = "createSavePowerDialog" }?.hook {
                intercept()
            }
            firstMethodOrNull { name = "createSuperSavePowerDialog" }?.hook {
                intercept()
            }
            firstMethodOrNull { name = "showLowBatteryWarning" }?.hook {
                intercept(false)
            }
        }
    }
}