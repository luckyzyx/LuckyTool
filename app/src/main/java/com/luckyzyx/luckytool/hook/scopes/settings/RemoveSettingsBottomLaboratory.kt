package com.luckyzyx.luckytool.hook.scopes.settings

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker

/**
 * 移除设置底部的「实验室」入口，运行在设置进程。
 * 拦截 TopLevelLaboratoryPreferenceController 的可用性查询并返回 3（不可用），让入口不再展示。
 */
object RemoveSettingsBottomLaboratory : YukiBaseHooker() {
    /** 安装 hook：拦截 TopLevelLaboratoryPreferenceController.getAvailabilityStatus */
    override fun onHook() {
        //Source TopLevelLaboratoryPreferenceController
        "com.oplus.settings.feature.homepage.TopLevelLaboratoryPreferenceController".toClass()
            .resolve().apply {
                firstMethod { name = "getAvailabilityStatus" }.intercept { 3 } // 3 表示不可用
            }
    }
}