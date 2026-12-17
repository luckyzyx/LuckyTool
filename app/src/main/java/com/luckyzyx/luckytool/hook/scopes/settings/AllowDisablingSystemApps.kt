package com.luckyzyx.luckytool.hook.scopes.settings

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker

/**
 * 允许卸载系统应用。
 * 在宿主设置进程内拦截“卸载按钮是否可用”的设置方法，强制把恢复的按钮状态写为 true。
 */
object AllowDisablingSystemApps : YukiBaseHooker() {

    /**
     * 定位应用按钮控制器，拦截 setUninstallButtonEnabled 并在执行前把首参（启用状态）改为 true。
     */
    override fun onHook() {
        //Source AppButtonsPreferenceControllerAdaptor
        "com.oplus.settings.adaptor.AppButtonsPreferenceControllerAdaptor".toClass().resolve().apply {
            firstMethod { name = "setUninstallButtonEnabled" }.hook {
                before {
                    // 无视宿主传入的原始开关值，始终允许卸载按钮可用
                    firstArg().set(true)
                }
            }
        }
    }
}