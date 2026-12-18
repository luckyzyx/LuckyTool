package com.luckyzyx.luckytool.hook.scopes.settings

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.VariousClass
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker

/**
 * 强制显示「进程管理」相关入口，运行在设置进程。
 * 同时拦截旧版两个候选类与新版 RunningApplicationsNewPreferenceController 的可用性查询，
 * 均返回 0（可用），保证入口在设置中可见。
 */
object ForceDisplayProcessManagement : YukiBaseHooker() {
    /** 安装 hook：按版本分别拦截两个进程管理控制器的 getAvailabilityStatus */
    override fun onHook() {
        //com.oplus.settings.feature.process.RunningApplicationActivity
        //Source RunningApplicationsPreferenceController
        // 旧版本按类名候选适配（C13/C14 与 C14.1 的包路径不同）
        VariousClass(
            "com.oplus.settings.feature.othersettings.controller.RunningApplicationsPreferenceController", //C13 C14
            "com.oplus.settings.feature.spfunction.RunningApplicationsPreferenceController" //C14.1
        ).toClass().resolve().apply {
            firstMethod { name = "getAvailabilityStatus" }.intercept { 0 } // 0 表示可用
        }
        //Source RunningApplicationsNewPreferenceController
        "com.oplus.settings.feature.appmanager.controller.RunningApplicationsNewPreferenceController".toClass()
            .resolve().apply {
                firstMethod { name = "getAvailabilityStatus" }.intercept { 0 } // 0 表示可用
            }
    }
}