package com.luckyzyx.luckytool.hook.scopes.android

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.ModulePrefs

/**
 * 关闭温度控制监听。
 * 运行在 system_server 的电源管理服务中：开关开启时，注册热度状态监听后立即将其移除，
 * 并让热度状态查询恒返回 0（未受限），宿主不再因温度分级触发降频或限制；开关关闭时不安装 hook。
 */
object HookPowerManager : YukiBaseHooker() {

    /** 读取开关，开启时拦截热度监听注册与当前热度状态查询。 */
    override fun onHook() {
        val removeThermal =
            preferences(ModulePrefs).getBoolean("disable_temperature_control_listener", false)
        //关闭时不安装 hook，保持系统原有温控行为
        if (!removeThermal) return

        //Source PowerManager
        "android.os.PowerManager".toClass().resolve().apply {
            firstMethod {
                name = "addThermalStatusListener"
                parameterCount = 1
            }.hook {
                after {
                    //注册完成后立即移除刚注册的监听器，使宿主收不到后续热度变化
                    val listener = firstArg().get() ?: return@after
                    firstMethodOrNull {
                        name = "removeThermalStatusListener"
                        parameterCount = 1
                    }?.let { it.of(instance).invoke(listener) }
                        ?: YLog.error("HookPowerManager: removeThermalStatusListener not found, skip")
                }
            }
            //当前热度状态恒为 0（THERMAL_STATUS_NONE），避免宿主按温度限制性能
            firstMethod { name = "getCurrentThermalStatus" }.intercept { 0 }
        }
    }
}