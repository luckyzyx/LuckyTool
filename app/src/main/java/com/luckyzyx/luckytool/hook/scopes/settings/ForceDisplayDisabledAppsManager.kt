package com.luckyzyx.luckytool.hook.scopes.settings

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker

/**
 * 强制显示「已停用应用」管理入口，运行在设置进程。
 * 拦截 DisabledAppsPreferenceController 的可用性查询并恒返回 0（可用），让该入口始终展示。
 */
object ForceDisplayDisabledAppsManager : YukiBaseHooker() {
    /** 安装 hook：拦截 DisabledAppsPreferenceController.getAvailabilityStatus */
    override fun onHook() {
        //Source DisabledAppsPreferenceController
        "com.android.settings.applications.disableapps.DisabledAppsPreferenceController".toClass()
            .resolve().apply {
                firstMethod { name = "getAvailabilityStatus" }.intercept { 0 } // 0 表示可用
            }
    }
}