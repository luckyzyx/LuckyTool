package com.luckyzyx.luckytool.hook.scopes.systemui

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.VariousClass
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker

/**
 * 移除锁屏通知的关闭按钮。
 * 运行在 systemui 进程：拦截 NotificationPanelViewExt（C12/C13）与
 * OplusNotificationCloseButtonImp（C14）的 setNotificationCloseButton，返回 null 跳过按钮设置。
 */
object RemoveLockScreenCloseNotificationButton : YukiBaseHooker() {
    /** 定位关闭按钮设置方法并置空结果，使锁屏通知不显示关闭按钮。 */
    override fun onHook() {
        //Source NotificationPanelViewExt
        VariousClass(
            "com.oplusos.systemui.notification.extend.NotificationPanelViewExt",  //C12 C13
            "com.oplus.systemui.notification.extend.OplusNotificationCloseButtonImp"  //C14
        ).toClass().resolve().apply {
            firstMethod { name = "setNotificationCloseButton" }.intercept { null }
        }
    }
}