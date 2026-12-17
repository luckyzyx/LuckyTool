package com.luckyzyx.luckytool.hook.scopes.settings

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog

/**
 * 跳过特殊权限风险确认弹窗。
 * 在宿主设置进程内拦截 SpecialPermRiskConfirmHelper.show，不展示风险提示弹窗，
 * 但仍执行调用方传入的继续动作并返回已处理。
 */
object DisableAccessibilityDialog : YukiBaseHooker() {

    /**
     * 定位风险确认辅助类的 show 方法，拦截后直接执行末参 Runnable 并返回 true。
     */
    override fun onHook() {
        //Source SpecialPermRiskConfirmHelper
        "com.oplus.settings.applications.specialaccess.SpecialPermRiskConfirmHelper".toClass()
            .resolve().apply {
                firstMethod {
                    name = "show"
                    returnType = Boolean::class
                }.intercept {
                    // 不弹确认框仍要执行宿主传入的后续动作；动作异常只记录日志，不改变返回值
                    runCatching {
                        (lastArg() as? Runnable)?.run()
                    }.onFailure {
                        YLog.error("DisableAccessibilityDialog -> 执行风险确认回调失败", it)
                    }
                    true
                }
            }
    }
}