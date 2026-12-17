package com.luckyzyx.luckytool.hook.scopes.systemui

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.VariousClass
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker

/**
 * 移除静音通知的提示通知。
 * 运行在 systemui 进程：拦截 NoDisturbController 的 checkBlockBannerStatus 并恒返回 false，
 * 使被静音的通知不再弹出横幅提示。
 */
object RemoveNotificationForMuteNotifications : YukiBaseHooker() {
    /** 拦截静音通知的横幅判断，恒返回 false 阻止提示显示。 */
    override fun onHook() {
        //Source NoDisturbController
        VariousClass(
            "com.oplusos.systemui.statusbar.controller.NoDisturbController",
            "com.oplus.systemui.statusbar.controller.NoDisturbController" //C14
        ).toClass().resolve().apply {
            firstMethod { name = "checkBlockBannerStatus" }.intercept { false }
        }
    }
}