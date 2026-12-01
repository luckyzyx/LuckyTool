package com.luckyzyx.luckytool.hook.scopes.launcher

import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.hook.utils.launcher.LauncherAppStateUtils

object RemoveDockerMaxNumberLimit : YukiBaseHooker() {
    override fun onHook() {
        //Source ExpandConfig
        "com.android.launcher3.hotseat.expand.ExpandConfig".toClass().resolve().apply {
            firstMethod {
                name = "getHotseatNormalItemsMaxCountBy"
                parameters(Boolean::class, Boolean::class)
                returnType = Int::class
            }.hook {
                after {
                    LauncherAppStateUtils(hostClassLoader!!).apply {
                        val state = getInstanceNoCreate() ?: return@after
                        val idp = getInvariantDeviceProfile(state) ?: return@after
                        val col = idp.asResolver().firstMethod {
                            name = "getNumColumns"; superclass()
                        }.invoke<Int>() ?: return@after
                        val res = result<Int>() ?: return@after
                        if (col > res) result = col
                    }
                }
            }
        }
    }
}