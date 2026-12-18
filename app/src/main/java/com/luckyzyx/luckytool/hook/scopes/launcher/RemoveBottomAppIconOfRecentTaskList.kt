package com.luckyzyx.luckytool.hook.scopes.launcher

import android.animation.Animator
import android.view.View
import androidx.core.view.isVisible
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.hookAll
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import org.luckypray.dexkit.DexKitBridge

/**
 * 隐藏最近任务界面底部的 Dock 应用图标。
 * 在桌面进程加载，按可用方法名区分「方法名可读」和「R8 混淆」两种宿主形态：
 * 前者直接拦截 DockView 的加载与显示方法，后者在 onHook 阶段用 DexKit 结构定位混淆方法并拦截。
 * @property dexKitBridge 用于定位混淆方法的 DexKit 桥，只在 [onHook] 阶段使用。
 */
class RemoveBottomAppIconOfRecentTaskList(private val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

    /** 定位与日志使用的宿主类名、日志标签等常量。 */
    companion object {
        /** DockView 的固定类名，作为混淆模式的类定位锚点。 */
        private const val DOCK_VIEW = "com.oplus.quickstep.dock.DockView"

        /** DockViewController 的固定类名（Android 14 起存在）。 */
        private const val DOCK_VIEW_CONTROLLER = "com.oplus.quickstep.dock.DockViewController"

        /** DockViewController 日志标签，用于在混淆后定位其三参数 Animator 方法。 */
        private const val DOCK_VIEW_CONTROLLER_LOG = "DockViewController"

        /** 日志输出使用的 hooker 标签。 */
        private const val TAG = "RemoveBottomAppIconOfRecentTaskList"
    }

    /** 依次处理 DockView 与 DockViewController，并在方法名可读的堆叠模式下补充拦截。 */
    override fun onHook() {
        val readableStackedMode = hookDockView()
        hookDockViewController(readableStackedMode)
    }

    /**
     * 拦截 DockView 的显示与隐藏流程，并判断宿主属于哪种方法名形态。
     * @return 方法名可读的堆叠模式返回 true，供 DockViewController 阶段追加拦截。
     */
    private fun hookDockView(): Boolean {
        var readableStackedMode = false
        //Source DockView
        DOCK_VIEW.toClass().resolve().apply {
            val visibilityAlpha = firstMethodOrNull { name = "setVisibilityAlpha" }
            val hideDockView = firstMethodOrNull { name = "hideDockView" }
            val applyLoadPlan = firstMethodOrNull {
                name = "applyLoadPlan"
                parameters(ArrayList::class)
                returnType = Void.TYPE
            }
            visibilityAlpha?.intercept {
                val result = proceed()
                instance<View>().isVisible = false
                result
            } ?: run {
                // 构造器没有对应的链式拦截入口，只能使用经典 hookAll
                constructor { }.hookAll {
                    after {
                        instance<View>().isVisible = false
                    }
                }
            }
            hideDockView?.intercept {
                proceed(arrayOf<Any?>(true))
            }
            readableStackedMode = visibilityAlpha == null && hideDockView != null
            val obfuscatedStackedMode =
                visibilityAlpha == null && hideDockView == null && applyLoadPlan == null
            when {
                readableStackedMode -> hookReadableStackedMode()
                obfuscatedStackedMode -> hookObfuscatedStackedMode()
            }
        }
        return readableStackedMode
    }

    /**
     * 拦截 DockViewController 的方向切换与任务显示模式切换，强制按隐藏底部图标的状态处理。
     * @param readableStackedMode 方法名可读的堆叠模式；为 true 时额外跳过 gotoState 的动画返回值。
     */
    private fun hookDockViewController(readableStackedMode: Boolean) {
        //Source DockViewController C14+
        DOCK_VIEW_CONTROLLER.toClassOrNull()?.resolve()?.apply {
            listOf(
                "onRecentsViewOrientationChange" to false,
                "updateOnTaskDisplayModeChange" to true,
                "updateOnLauncherMultiWindowChange" to true
            ).forEach { (methodName, value) ->
                firstMethodOrNull { name = methodName }?.intercept {
                    proceed(arrayOf<Any?>(value))
                }
            }
            if (readableStackedMode) {
                firstMethodOrNull {
                    name = "gotoState"
                    parameterCount = 3
                    returnType = classOf<Animator>()
                }?.intercept { null }
            }
        }
    }

    /**
     * 方法名可读的堆叠模式版本：跳过 DockView 图标加载与显示流程，
     * 避免底部图标重新显示。
     */
    private fun hookReadableStackedMode() {
        DOCK_VIEW.toClass().resolve().apply {
            firstMethodOrNull {
                name = "applyLoadPlan"
                parameters(ArrayList::class)
                returnType = Void.TYPE
            }?.intercept { null }

            firstMethodOrNull {
                name = "loadVisibleIconData"
                emptyParameters()
                returnType = Void.TYPE
            }?.intercept {
                instance<View>().isVisible = false
                null
            }

            firstMethodOrNull {
                name = "prepareEnterOrExitAnimation"
                parameterCount = 7
                returnType = Void.TYPE
            }?.intercept {
                instance<View>().isVisible = false
                null
            }

            firstMethodOrNull {
                name = "updateCurrentPage"
                parameterCount = 2
                returnType = Boolean::class
            }?.intercept { false }
        }
    }

    /**
     * 方法名被 R8 混淆的版本：按日志字符串与结构定位 DockView 和 DockViewController 方法。
     * 任一查询缺失或出现多个候选时只记录日志并跳过对应 hook，不影响其余拦截。
     */
    private fun hookObfuscatedStackedMode() {
        runCatching {
            val dockViewClass = dexKitBridge.findClass {
                matcher {
                    className(DOCK_VIEW)
                }
            }.apply {
                checkDataList("$TAG DockView")
            }.singleOrNull() ?: run {
                YLog.warn("$TAG 未找到 DockView 类，跳过混淆模式拦截")
                return@runCatching
            }

            dockViewClass.findMethod {
                matcher {
                    usingStrings("applyLoadPlan")
                    paramTypes(classOf<ArrayList<*>>())
                    returnType(Void.TYPE)
                }
            }.apply {
                checkDataList("$TAG applyLoadPlan")
                singleOrNull()?.apply {
                    className.toClass().resolve().apply {
                        firstMethod {
                            name = methodName
                            parameters(ArrayList::class)
                            returnType = Void.TYPE
                        }.intercept { null }
                    }
                }
            }

            dockViewClass.findMethod {
                matcher {
                    usingStrings("loadVisibleIconData")
                    paramCount(0)
                    returnType(Void.TYPE)
                }
            }.apply {
                checkDataList("$TAG loadVisibleIconData")
                singleOrNull()?.apply {
                    className.toClass().resolve().apply {
                        firstMethod {
                            name = methodName
                            emptyParameters()
                            returnType = Void.TYPE
                        }.intercept {
                            instance<View>().isVisible = false
                            null
                        }
                    }
                }
            }

            dockViewClass.findMethod {
                matcher {
                    usingStrings("prepareEnterOrExitAnimation")
                    paramCount(7)
                    returnType(Void.TYPE)
                }
            }.apply {
                checkDataList("$TAG prepareEnterOrExitAnimation")
                singleOrNull()?.apply {
                    className.toClass().resolve().apply {
                        firstMethod {
                            name = methodName
                            parameterCount = 7
                            returnType = Void.TYPE
                        }.intercept {
                            instance<View>().isVisible = false
                            null
                        }
                    }
                }
            }

            dockViewClass.findMethod {
                matcher {
                    usingStrings("updateCurrentPage")
                    paramCount(2)
                }
            }.apply {
                checkDataList("$TAG updateCurrentPage")
                singleOrNull()?.apply {
                    className.toClass().resolve().apply {
                        firstMethod {
                            name = methodName
                            parameterCount = 2
                        }.intercept { false }
                    }
                }
            }

            dexKitBridge.findClass {
                matcher {
                    addFieldForType(DOCK_VIEW)
                    addMethod {
                        returnType(classOf<Animator>())
                        paramCount(3)
                    }
                }
            }.apply {
                checkDataList("$TAG DockViewController class")
            }.findMethod {
                matcher {
                    usingStrings(DOCK_VIEW_CONTROLLER_LOG)
                    returnType(classOf<Animator>())
                    paramCount(3)
                }
            }.apply {
                checkDataList("$TAG DockViewController")
                singleOrNull()?.apply {
                    className.toClass().resolve().apply {
                        firstMethod {
                            name = methodName
                            parameterCount = 3
                            returnType = classOf<Animator>()
                        }.intercept { null }
                    }
                }
            }
        }.onFailure {
            YLog.warn("$TAG 定位堆叠模式方法失败 $it")
        }
    }
}