package com.luckyzyx.luckytool.hook.scopes.systemui

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.VariousClass
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker

/**
 * 移除电源菜单中的紧急呼叫（SOS）按钮。
 * 运行在 systemui 进程：两套宿主分别控制按钮显示：
 * GlobalActionsUtils.isShowSosButton 返回 false 关闭按钮显示判断（部分版本没有该方法，用 OrNull 容错），
 * OplusShutdownView.isShowEmergency 返回 false 隐藏关机视图里的紧急呼叫入口。
 */
object RemovePowerMenuSOSButton : YukiBaseHooker() {
    /** 分别拦截电源菜单工具类与关机视图的 SOS 显示判断，恒返回 false 隐藏按钮。 */
    override fun onHook() {
        //Source GlobalActionsUtils
        VariousClass(
            "com.oplusos.systemui.controls.GlobalActionsUtils", //C13
            "com.oplusos.systemui.common.util.GlobalActionsUtils" //C14 C15
        ).toClass().resolve().apply {
            // 部分版本没有独立的 SOS 判断方法，缺失时不安装该项
            firstMethodOrNull { name = "isShowSosButton" }?.intercept { false }
        }

        //Source OplusShutdownView
        VariousClass(
            "com.oplusos.systemui.controls.OplusShutdownView", //C13
            "com.oplus.systemui.shutdown.OplusShutdownView"
        ).toClass().resolve().apply {
            firstMethod { name = "isShowEmergency" }.intercept { false }
        }
    }
}