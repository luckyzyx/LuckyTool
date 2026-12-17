package com.luckyzyx.luckytool.hook.scopes.systemui

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.VariousClass
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker

/**
 * 移除弹幕通知的宿主白名单限制。
 * 运行在 systemui 进程：拦截 DanmakuHelper 的 isSupportDanmaku 并恒返回 true，
 * 使弹幕通知不再受宿主白名单限制；C14 的候选类名暂未启用。
 */
object RemoveDanmakuNotificationWhitelist : YukiBaseHooker() {
    /** 拦截宿主弹幕通知支持判断，恒返回 true 放行全部通知。 */
    override fun onHook() {
        //Source DanmakuHelper
        VariousClass(
            "com.oplusos.systemui.notification.helper.DanmakuHelper", //C13
//            "com.oplus.systemui.statusbar.notification.helper.HeadsUpHelper" //C14
        ).toClass().resolve().apply {
            firstMethod {
                name = "isSupportDanmaku"
            }.intercept { true }
        }
    }
}