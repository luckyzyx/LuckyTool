package com.luckyzyx.luckytool.hook.scopes.android

import android.view.KeyEvent
import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.condition.type.VagueType
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import java.util.function.Predicate

/**
 * 应用打开动画期间的返回手势留在应用内
 *
 * ColorOS 的快捷返回在从桌面 / 最近任务打开应用的动画期间会把返回变成回桌面，分两处：
 * 1. 应用自己处理返回：QuickBackInputPolicy 转走手势，再把返回键事件换成回桌面
 * 2. 应用子页面是独立 Activity：getAnimatablePrevActivities 跳过上一个 Activity，
 *    返回类型因此变成回桌面；这个判断被内联，只能拦外面的调用者
 */
object BackDuringAppLaunch : YukiBaseHooker() {

    /** 快捷返回输入策略类名，负责在应用打开动画期间决定是否把返回事件转回桌面 */
    private const val QUICK_BACK = "com.android.server.wm.QuickBackInputPolicy"
    /** 返回导航控制器类名，按可动画的上一个 Activity 计算返回目标 */
    private const val BACK_NAV = "com.android.server.wm.BackNavigationController"

    /** 拦截快捷返回策略与返回导航控制器，使启动动画期间的返回留在应用内。 */
    override fun onHook() {
        //Source QuickBackInputPolicy (C17)
        QUICK_BACK.toClass().resolve().apply {
            //应用自身处理返回时：不再触发快捷返回的转跳逻辑
            firstMethod {
                name = "shouldTriggerBackKeyEvent"
                parameterCount = 1
                returnType = Boolean::class
            }.intercept { false }
            //动画期间的返回键事件不再被转成回桌面事件
            firstMethod {
                name = "interceptKeyEventToLauncherIfNeed"
                parameters(KeyEvent::class)
                returnType = Boolean::class
            }.intercept {
                val event = firstArg() as? KeyEvent ?: return@intercept proceed()
                if (event.keyCode == KeyEvent.KEYCODE_BACK) false else proceed()
            }
        }

        //Source BackNavigationController.getAnimatablePrevActivities (C17)
        BACK_NAV.toClass().resolve().apply {
            firstMethod {
                name = "getAnimatablePrevActivities"
                parameterCount = 3
                returnType = Boolean::class
            }.intercept {
                //原实现已经判定完，补上的列表要带回去给调用者
                proceed().also {
                    //补列表属于增强逻辑，失败只记日志并保留宿主原返回值
                    runCatching { fillPreviousActivity(firstArg(), arg(1), arg(2)) }
                        .onFailure { YLog.error("BackDuringAppLaunch: ${it.message}") }
                }
            }
        }
    }

    /**
     * ColorOS 因为任务还在打开动画中放弃之后，按 AOSP 普通任务的规则补上一个 Activity
     *
     * 任务内嵌 TaskFragment 时保持 ColorOS 的行为；取的是当前 Activity 之下第一个未 finishing 的 Activity，从上往下
     * 依赖字段或方法缺失时记录日志并直接放弃补充，保持宿主的返回目标不变。
     */
    private fun fillPreviousActivity(task: Any?, current: Any?, out: Any?) {
        if (task == null || current == null) return
        @Suppress("UNCHECKED_CAST")
        val prevActivities = out as? ArrayList<Any?> ?: return
        //只有宿主算出的列表为空时才需要补充
        if (prevActivities.isNotEmpty()) return

        val wrapper = task.asResolver().firstMethodOrNull {
            name = "getWrapper"
            superclass()
        }?.invoke<Any>() ?: run {
            YLog.error("BackDuringAppLaunch: getWrapper not found, skip")
            return
        }
        val taskExt = wrapper.asResolver().firstMethodOrNull {
            name = "getExtImpl"
            superclass()
        }?.invoke<Any>() ?: run {
            YLog.error("BackDuringAppLaunch: getExtImpl not found, skip")
            return
        }
        //仅当任务处于远程/最近任务转场中时才补充上一个 Activity
        val animatable = taskExt.asResolver().firstMethodOrNull {
            name = "isAnimatableInRemoteOrRecentTransition"
            superclass()
        }?.invoke<Boolean>() ?: run {
            YLog.error("BackDuringAppLaunch: isAnimatableInRemoteOrRecentTransition not found, skip")
            return
        }
        if (!animatable) return

        val getTaskFragment = current.asResolver().firstMethodOrNull {
            name = "getTaskFragment"
            superclass()
        } ?: run {
            YLog.error("BackDuringAppLaunch: getTaskFragment not found, skip")
            return
        }
        val taskFragment = getTaskFragment.invoke<Any>()
        //当前 Activity 不在 TaskFragment 中（asTask 返回 null）时保持 ColorOS 行为
        if (taskFragment != null) {
            val asTask = taskFragment.asResolver().firstMethodOrNull {
                name = "asTask"
                superclass()
            } ?: run {
                YLog.error("BackDuringAppLaunch: asTask not found, skip")
                return
            }
            if (asTask.invoke<Any>() == null) return
        }

        val finishing = current.asResolver().firstFieldOrNull {
            name = "finishing"
            superclass()
        } ?: run {
            YLog.error("BackDuringAppLaunch: finishing field not found, skip")
            return
        }
        val notFinishing = Predicate<Any?> { it != null && finishing.copy().of(it).get<Boolean>() != true }
        val getActivity = task.asResolver().firstMethodOrNull {
            name = "getActivity"
            parameters(Predicate::class, VagueType, Boolean::class, Boolean::class)
            superclass()
        } ?: run {
            YLog.error("BackDuringAppLaunch: getActivity not found, skip")
            return
        }
        val previous = getActivity.invoke<Any>(notFinishing, current, false, true) ?: return

        taskExt.asResolver().firstMethodOrNull {
            name = "setAnimatableInRemoteOrRecentTransition"
            parameters(Boolean::class)
            superclass()
        }?.let { it.invoke(false) } ?: YLog.error(
            "BackDuringAppLaunch: setAnimatableInRemoteOrRecentTransition not found, skip"
        )
        val addPrevious = BACK_NAV.toClassOrNull()?.resolve()?.firstMethodOrNull {
            name = "addPreviousAdjacentActivityIfExist"
            parameterCount = 2
            superclass()
        } ?: run {
            YLog.error("BackDuringAppLaunch: addPreviousAdjacentActivityIfExist not found, skip")
            return
        }
        addPrevious.invoke(previous, prevActivities)
        prevActivities.add(previous)
    }
}