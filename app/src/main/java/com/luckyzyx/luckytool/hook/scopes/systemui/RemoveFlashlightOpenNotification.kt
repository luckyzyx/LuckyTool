package com.luckyzyx.luckytool.hook.scopes.systemui

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.VariousClass
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker

/**
 * 移除打开手电筒时的状态栏通知。
 * 运行在 systemui 进程：拦截 FlashlightNotification 中以 sendNotification 开头的单参方法并返回 null，
 * 使打开手电筒不再弹出通知；类名按版本兼容 C13/C14/C15.0.1。
 */
object RemoveFlashlightOpenNotification : YukiBaseHooker() {
    /** 定位手电筒通知类并拦截其发送通知方法，返回 null 跳过通知显示。 */
    override fun onHook() {
        //Source FlashlightNotification
        VariousClass(
            "com.oplusos.systemui.flashlight.FlashlightNotification", //C13
            "com.oplus.systemui.statusbar.notification.flashlight.FlashlightNotification", //C14
            "com.oplus.systemui.notification.flashlight.FlashlightNotification" //C15.0.1
        ).toClass().resolve().apply {
            // 通知发送方法名随版本变化，按前缀匹配单参入口并置空结果跳过通知
            firstMethod {
                name { it.startsWith("sendNotification") }
                parameterCount = 1
            }.intercept { null }
        }
    }
}