package com.luckyzyx.luckytool.hook.scopes.android

import android.content.Context
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.getOSVersionCode

object SystemEnableVolumeKeyControlFlashlight : YukiBaseHooker() {
    override fun onHook() {
        if (getOSVersionCode < 27) return
        //两个手电筒开关任一开启都需要补实例
        val isEnable = preferences(ModulePrefs).run {
            getBoolean("enable_power_key_turn_off_flashlight", false) ||
                getBoolean("enable_volume_key_control_flashlight", false)
        }

        //Source OplusScreenOffTorchHelper
        "com.android.server.power.OplusScreenOffTorchHelper".toClassOrNull()?.resolve()?.apply {
            firstMethod {
                name = "getInstance"
                parameters(Context::class)
            }.hook {
                after {
                    if (!isEnable) return@after
                    val context = firstArg().get<Context>() ?: return@after

                    if (result == null) result = firstConstructor {
                        parameters(Context::class)
                    }.create(context)
                }
            }
        }
    }
}