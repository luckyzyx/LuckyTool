package com.luckyzyx.luckytool.hook.scopes.systemui

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.VariousClass
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.utils.A14
import com.luckyzyx.luckytool.utils.SDK

/**
 * 移除 GT 模式（高性能模式）开启时的通知提示。
 * 运行在 systemui 进程：按 SDK 版本选择 GTUtils 的通知方法并返回 null，
 * 使开启 GT 模式后不再弹出通知；类名按版本兼容 C13 与 C14。
 */
object RemoveGTModeNotification : YukiBaseHooker() {
    /** 按 SDK 版本定位对应的 GT 模式通知方法并拦截返回 null。 */
    override fun onHook() {
        //Source GTUtils
        VariousClass(
            "com.oplusos.systemui.statusbar.util.GTUtils", //C13
            "com.oplus.systemui.statusbar.util.GTUtils" //C14
        ).toClass().resolve().apply {
            // Android 14 起通知方法名由 showOpenGtModeNotify 改为 notifyOpenGtMode
            firstMethod {
                name = if (SDK >= A14) "notifyOpenGtMode"
                else "showOpenGtModeNotify"
            }.intercept { null }
        }
    }
}