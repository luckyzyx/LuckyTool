package com.luckyzyx.luckytool.hook.scopes.settings

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker

/**
 * 强制显示设置首页底部的 Google 设置入口，运行在设置进程。
 * 拦截 GooglePreferenceController 的可用性查询并恒返回 0（可用），让该入口始终展示。
 */
object ForceDisplayBottomGoogleSettings : YukiBaseHooker() {
    /** 安装 hook：拦截 GooglePreferenceController.getAvailabilityStatus */
    override fun onHook() {
        //Source GooglePreferenceController
        "com.oplus.settings.feature.homepage.controller.GooglePreferenceController".toClass()
            .resolve().apply {
                firstMethod { name = "getAvailabilityStatus" }.intercept { 0 } // 0 表示可用
            }
    }
}