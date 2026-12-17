package com.luckyzyx.luckytool.hook.scopes.systemui

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.VariousClass
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker

/**
 * 移除勿扰模式切换时的通知提示。
 * 运行在 systemui 进程：拦截 DndAlertHelper 的 operateNotification 并返回 null，
 * 使开启/关闭勿扰模式不再弹通知；按版本类名兼容 C13 与 C14。
 */
object RemoveDoNotDisturbModeNotification : YukiBaseHooker() {
    /** 定位勿扰提示控制器并拦截其通知操作方法，直接返回 null 跳过提示。 */
    override fun onHook() {
        //Source DndAlertHelper
        VariousClass(
            "com.oplusos.systemui.notification.helper.DndAlertHelper",
            "com.coloros.systemui.notification.helper.DndAlertHelper",
            "com.oplus.systemui.statusbar.notification.helper.DndAlertHelper" //C14
        ).toClass().resolve().apply {
            firstMethod { name = "operateNotification" }.intercept { null }
        }
    }
}