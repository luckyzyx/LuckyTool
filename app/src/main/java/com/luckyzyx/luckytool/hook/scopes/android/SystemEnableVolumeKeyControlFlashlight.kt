package com.luckyzyx.luckytool.hook.scopes.android

import android.content.Context
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.getOSVersionCode

/**
 * 音量键控制手电筒 / 电源键关闭手电筒的配套修复：
 * 宿主在系统 UI 进程获取 OplusScreenOffTorchHelper 单例可能拿到 null，这里补建实例。
 */
object SystemEnableVolumeKeyControlFlashlight : YukiBaseHooker() {
    /** 读取任一相关开关，并在 Android 12 及以上安装 getInstance 的后置拦截 */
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
                    if (result == null) {
                        // 单例未创建时由宿主构造器补建；构造器缺失则保持 null，让宿主按原逻辑处理
                        val constructor = firstConstructorOrNull { parameters(Context::class) }
                        if (constructor == null) {
                            YLog.error("SystemEnableVolumeKeyControlFlashlight constructor missing")
                            return@after
                        }
                        result = runCatching { constructor.create(context) }
                            .onFailure { YLog.error("SystemEnableVolumeKeyControlFlashlight create failed", it) }
                            .getOrNull()
                    }
                }
            }
        } ?: YLog.error("SystemEnableVolumeKeyControlFlashlight helper class missing")
    }
}