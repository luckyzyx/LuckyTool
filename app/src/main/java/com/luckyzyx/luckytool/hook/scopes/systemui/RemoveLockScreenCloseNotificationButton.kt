package com.luckyzyx.luckytool.hook.scopes.systemui

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.VariousClass
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker

object RemoveLockScreenCloseNotificationButton : YukiBaseHooker() {
    override fun onHook() {
        //Source NotificationPanelViewExt
        VariousClass(
            "com.oplusos.systemui.notification.extend.NotificationPanelViewExt",  //C12 C13
            "com.oplus.systemui.notification.extend.OplusNotificationCloseButtonImp"  //C14
        ).toClass().resolve().apply {
            firstMethod { name = "setNotificationCloseButton" }.hook {
                intercept()
            }
        }
    }
}