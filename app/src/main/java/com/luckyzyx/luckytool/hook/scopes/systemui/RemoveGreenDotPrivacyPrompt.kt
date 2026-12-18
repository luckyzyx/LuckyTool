package com.luckyzyx.luckytool.hook.scopes.systemui

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.VariousClass
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker

/**
 * 移除状态栏隐私指示（绿点）提示。
 * 运行在 systemui 进程：分别拦截 Oplus 定制与原生 ViewState 的 shouldShowDot，恒返回 false，
 * 使应用使用相机/麦克风时状态栏不再显示绿点；两处宿主互相独立，分别安装。
 */
object RemoveGreenDotPrivacyPrompt : YukiBaseHooker() {
    /** 拦截两套 ViewState 的绿点显示判断，恒返回 false 隐藏提示。 */
    override fun onHook() {
        //Source ViewState
        VariousClass(
            "com.oplusos.systemui.statusbar.events.ViewState", //C13
            "com.oplus.systemui.privacy.ViewState" //C14 C15
        ).toClass().resolve().apply {
            firstMethod { name = "shouldShowDot" }.intercept { false }
        }

        //Source ViewState
        // 原生 ViewState 与定制实现可能同时存在，需要单独拦截
        "com.android.systemui.statusbar.events.ViewState".toClass().resolve().apply {
            firstMethod { name = "shouldShowDot" }.intercept { false }
        }
    }
}