package com.luckyzyx.luckytool.hook.scopes.systemui

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker

object KeepSeenLockScreenNotifications : YukiBaseHooker() {
    override fun onHook() {
        //Source OplusKeyguardNotificationVisibilityProviderExImpl.shouldHideNotification (C16 C17)
        //Source OplusNotificationDebug
        //锁屏只显示上次锁屏前 10 秒之后发布的通知; 调试开关 getSkipCheckPostedBeforeLock 为 true 时跳过该检查
        "com.oplus.systemui.notification.debug.OplusNotificationDebug".toClass().resolve().apply {
            firstMethod {
                name = "getSkipCheckPostedBeforeLock"
                emptyParameters()
            }.intercept {
                true
            }
        }
    }
}
