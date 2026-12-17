package com.luckyzyx.luckytool.hook.scopes.systemui

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.VariousClass
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker

/**
 * 全局通知简洁横幅模式：拦截 FullScreenBannerHelper.isSimpleBannerEnable 并恒返回 true，
 * 强制所有全屏横幅通知走简洁横幅样式。
 */
object EnableGlobalNotificationSimpleBannerMode : YukiBaseHooker() {
    /** 按版本定位 FullScreenBannerHelper 并拦截简洁横幅开关判断 */
    override fun onHook() {
        //Source FullScreenBannerHelper -> simple_banner_switch_state
        VariousClass(
            "com.oplusos.systemui.notification.helper.FullScreenBannerHelper", //C12.1
            "com.oplus.systemui.statusbar.notification.helper.FullScreenBannerHelper", //C13 C14 C15
            "com.oplus.systemui.notification.interruption.fullscreenbanner.FullScreenBannerHelper" //C15.0.1
        ).toClass().resolve().apply {
            firstMethod {
                name = "isSimpleBannerEnable"
                returnType = Boolean::class
            }.intercept { true }
        }
    }
}