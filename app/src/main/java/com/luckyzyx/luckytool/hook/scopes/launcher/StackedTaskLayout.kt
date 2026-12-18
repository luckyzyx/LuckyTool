package com.luckyzyx.luckytool.hook.scopes.launcher

import android.view.View
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.A13
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.SDK
import com.luckyzyx.luckytool.utils.dp

/**
 * 调整最近任务界面的堆叠卡片布局。
 * 在桌面进程加载：通过缩小页面间距让任务卡片呈现堆叠效果，并可把当前页任务卡片提升到最上层；
 * 间距调整在 DeviceProfile 构造后与旧版本 setPageSpacing 前生效，置顶则在页面切换和任务视觉重置后应用。
 */
object StackedTaskLayout : YukiBaseHooker() {

    /** 读取开关与堆叠等级，注册间距与当前任务置顶相关的 hook。 */
    override fun onHook() {

        val isEnable = preferences(ModulePrefs).getBoolean("enable_stacked_task_layout", false)
        val level = preferences(ModulePrefs).getInt("set_task_stacking_level", 7)
        val isFix = preferences(ModulePrefs).getBoolean("fix_current_task_to_the_top", false)
        if (!isEnable) return

        //Source DeviceProfile -> overview_page_spacing
        "com.android.launcher3.DeviceProfile".toClass().resolve().apply {
            firstConstructor { parameterCount { it in 8..11 } }.hook {
                after {
                    if (SDK >= A13) {
                        val spacingField = firstFieldOrNull { name = "overviewPageSpacing" }
                        if (spacingField != null) {
                            // 负间距让相邻页面在视觉上互相叠压，等级越高叠得越紧
                            spacingField.of(instance).set(-(level * 10).dp)
                        } else {
                            YLog.debug("StackedTaskLayout -> DeviceProfile 缺少 overviewPageSpacing 字段，跳过间距调整")
                        }
                    }
                }
            }
        }
        // 记录上一次被置顶的任务视图，切换时把旧视图的 z 恢复为 0，避免多层残留
        var oldView: View? = null
        //Source RecentsView
        "com.android.quickstep.views.RecentsView".toClass().resolve().apply {
            if (SDK < A13) {
                // Android 13 之前页面间距由 setPageSpacing 传入，直接改写第一个参数
                firstMethod {
                    name = "setPageSpacing"
                    superclass()
                }.hook {
                    before {
                        firstArg().set(-(level * 10).dp)
                    }
                }
            }
//            method {
//                name = "applyLoadPlan"
//            }.hook {
//                before {
//                    firstArg().apply {
//                        set(java.util.ArrayList(list<Any>().reversed()))
//                    }
//                }
//            }
            firstMethod { name = "notifyPageSwitchListener" }.hook {
                before {
                    if (!isFix) return@before
                    val count = firstMethodOrNull { name = "getTaskViewCount" }
                        ?.of(instance)?.invoke<Int>()
                    if (count == null) {
                        YLog.debug("StackedTaskLayout -> 缺少 getTaskViewCount 方法，跳过当前任务置顶")
                        return@before
                    }
                    if (count == 0) return@before
                    val view = firstMethodOrNull { name = "getCurrentPageTaskView" }
                        ?.of(instance)?.invoke<View>()
                        ?: run {
                            YLog.debug("StackedTaskLayout -> 缺少 getCurrentPageTaskView 方法，跳过当前任务置顶")
                            return@before
                        }
                    view.z = 999f
                    if (oldView != view) {
                        oldView?.z = 0f
                        oldView = view
                    }
                }
            }
            firstMethod { name = "resetTaskVisuals" }.hook {
                after {
                    if (!isFix) return@after
                    val count = firstMethodOrNull { name = "getTaskViewCount" }
                        ?.of(instance)?.invoke<Int>()
                    if (count == null) {
                        YLog.debug("StackedTaskLayout -> 缺少 getTaskViewCount 方法，跳过当前任务置顶")
                        return@after
                    }
                    if (count == 0) return@after
                    val view = firstMethodOrNull { name = "getCurrentPageTaskView" }
                        ?.of(instance)?.invoke<View>()
                        ?: run {
                            YLog.debug("StackedTaskLayout -> 缺少 getCurrentPageTaskView 方法，跳过当前任务置顶")
                            return@after
                        }
                    view.z = 999f
                    if (oldView != view) {
                        oldView?.z = 0f
                        oldView = view
                    }
                }
            }
        }
    }
}