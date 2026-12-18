package com.luckyzyx.luckytool.hook.scopes.systemui

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog

/**
 * 移除侧边返回手势的防误触确认与游戏模式限制。
 * 运行在 systemui 进程：拦截 SideGestureDetector 的两个判断方法，在取结果前改写实例标记字段，
 * 使游戏模式内的返回手势也被响应、不进入退出防误触确认；字段缺失时只记日志并保留宿主原判断。
 */
object RemoveBackGestureConfirmationLimit : YukiBaseHooker() {
    /** 拦截侧边手势检测器的两个判断入口，执行前改写对应实例字段以放行返回手势。 */
    override fun onHook() {
        //Source SideGestureDetector
        "com.oplus.systemui.navigationbar.gesture.sidegesture.SideGestureDetector".toClass()
            .resolve().apply {
            firstMethod {
                name = "shouldRespondToGesture"
                emptyParameters()
                returnType = Boolean::class
            }.hook {
                before {
                    // 运行期按实例查字段并置位；字段缺失只记日志，保留宿主原判断
                    firstFieldOrNull {
                        name = "mIsExitMisTouchPreventionFlag"
                        type = Boolean::class
                    }?.of(instance)?.set(true)
                        ?: YLog.error("RemoveBackGestureConfirmationLimit: mIsExitMisTouchPreventionFlag not found, skip")
                }
            }
            firstMethod {
                name = "shouldInjectToGestureMode"
                emptyParameters()
                returnType = Boolean::class
            }.hook {
                before {
                    // 视作当前手势不在游戏模式内，避免游戏模式屏蔽返回手势
                    firstFieldOrNull {
                        name = "mIsFirstGestureInGameMode"
                        type = Boolean::class
                    }?.of(instance)?.set(false)
                        ?: YLog.error("RemoveBackGestureConfirmationLimit: mIsFirstGestureInGameMode not found, skip")
                }
            }
        }
    }
}