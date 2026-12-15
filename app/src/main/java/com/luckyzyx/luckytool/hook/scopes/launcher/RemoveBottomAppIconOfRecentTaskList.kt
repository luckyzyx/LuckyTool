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

class RemoveBottomAppIconOfRecentTaskList(private val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

    companion object {
        private const val DOCK_VIEW = "com.oplus.quickstep.dock.DockView"
        private const val DOCK_VIEW_CONTROLLER = "com.oplus.quickstep.dock.DockViewController"
        private const val DOCK_VIEW_CONTROLLER_LOG = "DockViewController"
        private const val TAG = "RemoveBottomAppIconOfRecentTaskList"
    }

    override fun onHook() {
        val readableStackedMode = hookDockView()
        hookDockViewController(readableStackedMode)
    }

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
     */
    private fun hookObfuscatedStackedMode() {
        runCatching {
            val dockViewClass = dexKitBridge.findClass {
                matcher {
                    className(DOCK_VIEW)
                }
            }.apply {
                checkDataList("$TAG DockView")
            }.single()

            dockViewClass.findMethod {
                matcher {
                    usingStrings("applyLoadPlan")
                    paramTypes(classOf<ArrayList<*>>())
                    returnType(Void.TYPE)
                }
            }.apply {
                checkDataList("$TAG applyLoadPlan")
                single().className.toClass().resolve().apply {
                    firstMethod {
                        name = single().methodName
                        parameters(ArrayList::class)
                        returnType = Void.TYPE
                    }.intercept { null }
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
                single().className.toClass().resolve().apply {
                    firstMethod {
                        name = single().methodName
                        emptyParameters()
                        returnType = Void.TYPE
                    }.intercept {
                        instance<View>().isVisible = false
                        null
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
                single().className.toClass().resolve().apply {
                    firstMethod {
                        name = single().methodName
                        parameterCount = 7
                        returnType = Void.TYPE
                    }.intercept {
                        instance<View>().isVisible = false
                        null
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
                single().className.toClass().resolve().apply {
                    firstMethod {
                        name = single().methodName
                        parameterCount = 2
                    }.intercept { false }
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
            }.findMethod {
                matcher {
                    usingStrings(DOCK_VIEW_CONTROLLER_LOG)
                    returnType(classOf<Animator>())
                    paramCount(3)
                }
            }.apply {
                checkDataList("$TAG DockViewController")
                single().className.toClass().resolve().apply {
                    firstMethod {
                        name = single().methodName
                        parameterCount = 3
                        returnType = classOf<Animator>()
                    }.intercept { null }
                }
            }
        }.onFailure {
            YLog.warn("$TAG 定位堆叠模式方法失败 $it")
        }
    }
}