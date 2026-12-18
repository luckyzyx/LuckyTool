package com.luckyzyx.luckytool.hook.scopes.settings

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker

/**
 * 强制显示「自启动」入口，运行在设置进程。
 * 拦截自启动管理控制器的可用性查询并恒返回 0（可用），让该入口在设置中始终展示。
 */
object ForceDisplayAutoLaunchJumpOption : YukiBaseHooker() {
    /** 安装 hook：拦截 AutoLaunchMgrPreferenceController.getAvailabilityStatus */
    override fun onHook() {
        //Source AutoLaunchMgrPreferenceController
        "com.oplus.settings.feature.appmanager.controller.AutoLaunchMgrPreferenceController".toClass()
            .resolve().apply {
                firstMethod { name = "getAvailabilityStatus" }.intercept { 0 } // 0 表示可用
            }
    }
}