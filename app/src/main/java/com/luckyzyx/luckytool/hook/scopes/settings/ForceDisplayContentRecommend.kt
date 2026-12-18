package com.luckyzyx.luckytool.hook.scopes.settings

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.VariousClass
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker

/**
 * 强制显示「内容推荐」设置项，运行在设置进程。
 * 按版本候选定位 RecommendController 并拦截可用性查询，恒返回 0（可用），让入口始终展示。
 */
object ForceDisplayContentRecommend : YukiBaseHooker() {
    /** 安装 hook：拦截 RecommendController.getAvailabilityStatus */
    override fun onHook() {
        //Source RecommendController
        VariousClass(
            "com.oplus.settings.feature.othersettings.controller.RecommendController", //C13 C14
            "com.oplus.settings.feature.spfunction.RecommendController" //C14.1
        ).toClass().resolve().apply {
            firstMethod { name = "getAvailabilityStatus" }.intercept { 0 } // 0 表示可用
        }
    }
}