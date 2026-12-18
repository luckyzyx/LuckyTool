package com.luckyzyx.luckytool.hook.scopes.systemui

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker

/**
 * 保留锁屏上“已看过”的通知，运行在 SystemUI 进程。
 * 宿主默认只显示上次锁屏前 10 秒之后发布的通知，并在 OplusNotificationDebug 里提供
 * getSkipCheckPostedBeforeLock 调试开关；这里拦截它恒返回 true，跳过发布时间检查，
 * 使 shouldHideNotification 不再据此隐藏通知。
 */
object KeepSeenLockScreenNotifications : YukiBaseHooker() {

    /** 定位 OplusNotificationDebug 并拦截跳过检查开关，保持锁屏通知可见。 */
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