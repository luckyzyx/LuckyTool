package com.luckyzyx.luckytool.hook.scopes.android

import android.view.KeyEvent
import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.condition.type.VagueType
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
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

    private const val QUICK_BACK = "com.android.server.wm.QuickBackInputPolicy"
    private const val BACK_NAV = "com.android.server.wm.BackNavigationController"

    override fun onHook() {
        //Source QuickBackInputPolicy (C17)
        QUICK_BACK.toClass().resolve().apply {
            firstMethod {
                name = "shouldTriggerBackKeyEvent"
                parameterCount = 1
                returnType = Boolean::class
            }.intercept { false }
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
     */
    private fun fillPreviousActivity(task: Any?, current: Any?, out: Any?) {
        if (task == null || current == null) return
        @Suppress("UNCHECKED_CAST")
        val prevActivities = out as? ArrayList<Any?> ?: return
        if (prevActivities.isNotEmpty()) return

        val wrapper = task.asResolver().firstMethod {
            name = "getWrapper"
            superclass()
        }.invoke<Any>() ?: return
        val taskExt = wrapper.asResolver().firstMethod {
            name = "getExtImpl"
            superclass()
        }.invoke<Any>() ?: return
        if (taskExt.asResolver().firstMethod {
                name = "isAnimatableInRemoteOrRecentTransition"
                superclass()
            }.invoke<Boolean>() != true
        ) return

        val taskFragment = current.asResolver().firstMethod {
            name = "getTaskFragment"
            superclass()
        }.invoke<Any>()
        if (taskFragment != null && taskFragment.asResolver().firstMethod {
                name = "asTask"
                superclass()
            }.invoke<Any>() == null
        ) return

        val finishing = current.asResolver().firstField {
            name = "finishing"
            superclass()
        }
        val notFinishing = Predicate<Any?> { it != null && finishing.copy().of(it).get<Boolean>() != true }
        val previous = task.asResolver().firstMethod {
            name = "getActivity"
            parameters(Predicate::class, VagueType, Boolean::class, Boolean::class)
            superclass()
        }.invoke<Any>(notFinishing, current, false, true) ?: return

        taskExt.asResolver().firstMethod {
            name = "setAnimatableInRemoteOrRecentTransition"
            parameters(Boolean::class)
            superclass()
        }.invoke(false)
        BACK_NAV.toClass().resolve().firstMethod {
            name = "addPreviousAdjacentActivityIfExist"
            parameterCount = 2
            superclass()
        }.invoke(previous, prevActivities)
        prevActivities.add(previous)
    }
}