package com.luckyzyx.luckytool.hook.scopes.settings

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker

/**
 * 开放状态栏时钟格式设置项。
 * 在宿主设置进程内拦截时钟格式偏好控制器的可用状态查询，直接返回可用。
 */
object EnableStatusBarClockFormat : YukiBaseHooker() {

    /**
     * 定位状态栏时钟格式控制器，拦截 getAvailabilityStatus 并返回 0（AVAILABLE）。
     */
    override fun onHook() {
        //Source RmStatusbarClockPreferenceController
        "com.oplus.settings.feature.notification.controller.RmStatusbarClockPreferenceController".toClass()
            .resolve().apply {
                // 忽略宿主可用性判断，保证该设置项可见
                firstMethod { name = "getAvailabilityStatus" }.intercept { 0 }
            }
    }
}