package com.luckyzyx.luckytool.hook.scopes.systemui

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.VariousClass
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker

/** 禁用 OTG 自动关闭：拦截 OtgHelper.setAutoCloseAlarm（宿主传入 600000ms），阻止宿主挂起自动关闭定时任务 */
object DisableSysUIOTGAutoOff : YukiBaseHooker() {
    /** 按版本定位 OtgHelper 并拦截其设置自动关闭定时器的方法，直接返回 null 跳过原实现 */
    override fun onHook() {
        //Source OtgHelper (setAutoCloseAlarm 600000)
        VariousClass(
            "com.oplusos.systemui.notification.helper.OtgHelper", //C13
            "com.oplus.systemui.qs.helper.OtgHelper" //C14
        ).toClass().resolve().apply {
            firstMethod { name = "setAutoCloseAlarm" }.intercept { null }
        }
    }
}