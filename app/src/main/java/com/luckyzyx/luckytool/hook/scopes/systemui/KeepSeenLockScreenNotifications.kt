package com.luckyzyx.luckytool.hook.scopes.systemui

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import org.lsposed.lsparanoid.Obfuscate

@Obfuscate
object KeepSeenLockScreenNotifications : YukiBaseHooker() {
    override fun onHook() {
        //Source OplusKeyguardNotificationVisibilityProviderExImpl.shouldHideNotification (C16 C17)
        //锁屏只显示上次锁屏前 10 秒之后发布的通知; 调试开关 getSkipCheckPostedBeforeLock 为 true 时跳过该检查
        "com.oplus.systemui.notification.debug.OplusNotificationDebug".toClassOrNull()?.resolve()
            ?.optional(silent = true)?.firstMethodOrNull {
                name = "getSkipCheckPostedBeforeLock"
                emptyParameters()
            }?.hook {
                before {
                    result = true
                }
            }
    }
}
