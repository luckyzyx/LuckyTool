package com.luckyzyx.luckytool.hook.scopes.settings

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker

/**
 * 开放系统设置中的“应用单独设置语言”入口。
 * 在宿主设置进程内分别拦截语言功能可用性判断与应用语言偏好的可用状态查询，直接返回可用。
 */
object EnableCustomAppLanguage : YukiBaseHooker() {

    /**
     * 定位语言工具类与应用语言偏好控制器，拦截两个可用性方法并直接返回成功值。
     */
    override fun onHook() {
        //Source AppLocaleUtil
        "com.android.settings.applications.AppLocaleUtil".toClass().resolve().apply {
            // 语言界面可显示，跳过宿主原判断
            firstMethod { name = "canDisplayLocaleUi" }.intercept { true }
        }
        //Source AppLocalePreferenceController
        "com.android.settings.applications.appinfo.AppLocalePreferenceController".toClass()
            .resolve().apply {
            // 返回 0（AVAILABLE）让应用语言入口始终可见
            firstMethod { name = "getAvailabilityStatus" }.intercept { 0 }
        }
    }
}