package com.luckyzyx.luckytool.hook.scopes.systemui

import android.window.BackEvent
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog

/**
 * ColorOS 拦截边缘触摸后，部分应用收不到连续的移动事件，预测性返回进度停在零。
 * 仅对原本由应用计算进度的边缘动画回调，改由 SystemUI 下发本次手势的进度。
 */
object FixPredictiveBack : YukiBaseHooker() {

    /** SystemUI 中负责选择返回进度来源的 Shell 控制器 */
    private const val CONTROLLER = "com.android.wm.shell.back.BackAnimationController"
    /** 单次返回的导航信息，进度来源的修改只对该实例生效 */
    private const val NAVIGATION_INFO = "android.window.BackNavigationInfo"
    /** 记录手势起始边缘，用于排除非侧滑返回 */
    private const val TOUCH_TRACKER = "android.window.BackTouchTracker"

    /** 按宿主的导航信息和触摸追踪器类型匹配控制器入口。 */
    override fun onHook() {
        hookBackProgress(NAVIGATION_INFO.toClass(), TOUCH_TRACKER.toClass())
    }

    /** 在控制器选择进度来源前修改本次导航信息，保留系统的返回目标和动画分发流程。 */
    private fun hookBackProgress(infoClass: Class<Any>, trackerClass: Class<Any>) {
        val navigation = infoClass.resolve()
        val callbackType = navigation.firstField {
            name = "TYPE_CALLBACK"
            type = Int::class
        }.get<Int>() ?: error("无法读取 $NAVIGATION_INFO.TYPE_CALLBACK")
        val getType = navigation.firstMethod {
            name = "getType"
            emptyParameters()
            returnType = Int::class
        }
        val isAnimationCallback = navigation.firstMethod {
            name = "isAnimationCallback"
            emptyParameters()
            returnType = Boolean::class
        }
        val disableAppProgress = navigation.firstMethod {
            name = "disableAppProgressGenerationAllowed"
            emptyParameters()
            returnType = Void.TYPE
        }
        val swipeEdge = trackerClass.resolve().firstField {
            name = "mSwipeEdge"
            type = Int::class
        }

        //Source BackAnimationController (C17)
        CONTROLLER.toClass().resolve().apply {
            val appProgressAllowed = firstMethod {
                name = "isAppProgressGenerationAllowed"
                emptyParameters()
                returnType = Boolean::class
            }
            // 每次装载只记录首次命中，避免每次侧滑都写日志。
            var logged = false
            firstMethod {
                name = "onBackNavigationInfoReceived"
                parameters(infoClass, trackerClass)
                returnType = Void.TYPE
            }.intercept {
                val info = firstArg() ?: return@intercept proceed()
                val tracker = arg(1) ?: return@intercept proceed()
                // 回桌面、跨任务和跨 Activity 的动画由系统处理，保留原分发路径。
                if (getType.copy().of(info).invoke<Int>() != callbackType ||
                    isAnimationCallback.copy().of(info).invoke<Boolean>() != true
                ) return@intercept proceed()

                val edge = swipeEdge.copy().of(tracker).get<Int>()
                if ((edge == BackEvent.EDGE_LEFT || edge == BackEvent.EDGE_RIGHT) &&
                    appProgressAllowed.copy().of(instance).invoke<Boolean>() == true
                ) {
                    disableAppProgress.copy().of(info).invoke()
                    if (!logged) {
                        logged = true
                        YLog.info("FixPredictiveBack: 首次由 SystemUI 下发预测性返回进度")
                    }
                }
                proceed()
            }
        }
    }
}