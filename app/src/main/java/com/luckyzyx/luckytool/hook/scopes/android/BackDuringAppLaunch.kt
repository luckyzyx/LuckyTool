package com.luckyzyx.luckytool.hook.scopes.android

import android.view.KeyEvent
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.util.function.Predicate

/**
 * 应用打开动画期间的返回手势交给应用处理，而不是直接返回桌面。
 * Back during the app-open animation goes back inside the app instead of returning home.
 *
 * ColorOS "quick back" turns back into "go home" while the open animation from home/recents plays, in two places:
 * 1. Apps that handle back themselves: QuickBackInputPolicy diverts the gesture and turns the BACK key into home.
 * 2. Apps whose subpage is its own activity: getAnimatablePrevActivities skips the previous activity
 *    (IBackNavigationControllerExt.inRemoteOrRecentTransition), so the back type becomes return-to-home.
 *    That check gets inlined, so the larger caller is hooked instead.
 */
object BackDuringAppLaunch : YukiBaseHooker() {

    private const val QUICK_BACK = "com.android.server.wm.QuickBackInputPolicy"
    private const val BACK_NAV = "com.android.server.wm.BackNavigationController"

    override fun onHook() {
        //Source QuickBackInputPolicy (C17)
        QUICK_BACK.toClassOrNull()?.resolve()?.optional(silent = true)?.apply {
            firstMethodOrNull {
                name = "shouldTriggerBackKeyEvent"
                parameterCount = 1
                returnType = Boolean::class
            }?.hook { replaceToFalse() }
            firstMethodOrNull {
                name = "interceptKeyEventToLauncherIfNeed"
                parameters(KeyEvent::class)
                returnType = Boolean::class
            }?.hook {
                before {
                    val event = args[0] as? KeyEvent ?: return@before
                    if (event.keyCode == KeyEvent.KEYCODE_BACK) result = false
                }
            }
        }

        //Source BackNavigationController.getAnimatablePrevActivities (C17)
        val backNavClass = BACK_NAV.toClassOrNull() ?: return
        backNavClass.resolve().optional(silent = true).firstMethodOrNull {
            name = "getAnimatablePrevActivities"
            parameterCount = 3
            returnType = Boolean::class
        }?.hook {
            after {
                runCatching {
                    fillPreviousActivity(backNavClass, args[0], args[1], args[2])
                }.onFailure { YLog.error("BackDuringAppLaunch: ${it.message}") }
            }
        }
    }

    /**
     * After ColorOS bailed out because the task is still in its open transition, fill in the previous activity the
     * way AOSP does for a plain task. Activity embedding (TaskFragments inside the task) keeps ColorOS's behaviour.
     */
    private fun fillPreviousActivity(backNavClass: Class<*>, task: Any?, current: Any?, out: Any?) {
        if (task == null || current == null) return
        @Suppress("UNCHECKED_CAST")
        val prevActivities = out as? ArrayList<Any?> ?: return
        if (prevActivities.isNotEmpty()) return

        val taskExt = task.call("getWrapper")?.call("getExtImpl") ?: return
        if (taskExt.call("isAnimatableInRemoteOrRecentTransition") != true) return

        val taskFragment = current.call("getTaskFragment")
        if (taskFragment != null && taskFragment.call("asTask") == null) return

        val finishing = current.javaClass.findField("finishing") ?: return
        val notFinishing = Predicate<Any?> { it != null && !finishing.getBoolean(it) }
        val getActivity = task.javaClass.findMethod("getActivity") { types ->
            types.size == 4 && types[0] == Predicate::class.java &&
                    types[2] == Boolean::class.javaPrimitiveType && types[3] == Boolean::class.javaPrimitiveType
        } ?: return
        // Same call as AOSP: first non-finishing activity below the current one, top to bottom.
        val previous = getActivity.invoke(task, notFinishing, current, false, true) ?: return

        taskExt.call("setAnimatableInRemoteOrRecentTransition", false)
        backNavClass.findMethod("addPreviousAdjacentActivityIfExist") { it.size == 2 }
            ?.invoke(null, previous, prevActivities)
        prevActivities.add(previous)
    }

    private fun Any.call(name: String, vararg args: Any?): Any? =
        javaClass.findMethod(name) { it.size == args.size }?.invoke(this, *args)

    private fun Class<*>.findMethod(name: String, matches: (Array<Class<*>>) -> Boolean): Method? {
        var clazz: Class<*>? = this
        while (clazz != null) {
            clazz.declaredMethods.firstOrNull { it.name == name && matches(it.parameterTypes) }
                ?.let { return it.apply { isAccessible = true } }
            clazz = clazz.superclass
        }
        return null
    }

    private fun Class<*>.findField(name: String): Field? {
        var clazz: Class<*>? = this
        while (clazz != null) {
            runCatching { clazz.getDeclaredField(name) }.getOrNull()
                ?.let { return it.apply { isAccessible = true } }
            clazz = clazz.superclass
        }
        return null
    }
}
