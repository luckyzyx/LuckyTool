package com.luckyzyx.luckytool.hook.scopes.settings

import android.content.Context
import android.os.customize.OplusCustomizeRestrictionManager
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.VariousClass
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog

/**
 * 取消 OTG 设置页在 USB OTG 被限制时自动关闭 / 隐藏的行为。
 * 在宿主设置进程内拦截 OTG 连接偏好控制器的支持性判断，按 OTG 限制状态取反返回。
 */
object DisableSettingOtgAutoOff : YukiBaseHooker() {

    /**
     * 定位 OTG 连接偏好控制器，拦截 isPreferenceSupport 并按系统 OTG 限制状态给出支持性结果。
     */
    override fun onHook() {
        //Source OtgConnectionOpenedPreferenceController
        VariousClass(
            "com.oplus.settings.feature.othersettings.controller.OtgConnectionOpenedPreferenceController",  //C14
            "com.oplus.settings.feature.spfunction.OtgConnectionOpenedPreferenceController"  //C14.1 C15
        ).toClass().resolve().apply {
            firstMethod { name = "isPreferenceSupport" }.hook {
                before {
                    val context = firstArg().get<Context>() ?: return@before
                    // 读取系统 OTG 限制失败时保留宿主原判断，避免异常逃逸到设置页
                    runCatching {
                        val isUSBOtgDisabled =
                            OplusCustomizeRestrictionManager.getInstance(context).isUSBOtgDisabled
                        result = !isUSBOtgDisabled
                    }.onFailure {
                        YLog.error("DisableSettingOtgAutoOff -> 读取 OTG 限制状态失败，保留原值", it)
                    }
                }
            }
        }
    }
}