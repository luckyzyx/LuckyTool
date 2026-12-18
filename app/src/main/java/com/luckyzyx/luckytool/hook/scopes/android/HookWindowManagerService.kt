package com.luckyzyx.luckytool.hook.scopes.android

import android.content.Context
import android.provider.Settings
import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.hookAll
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.A14
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.SDK

/**
 * 移除 DPI 变更后的重启恢复。
 * 运行在 system_server 的窗口管理服务中：开关开启时，分辨率/DPI 切换过程中宿主传给设置接口的 0 值
 * （表示清空持久化密度、重启后恢复默认）会被替换为系统当前强制密度，避免重启后 DPI 被还原；
 * 同时拦截分辨率切换实现里的密度重置入口。
 */
object HookWindowManagerService : YukiBaseHooker() {

    /** 读取开关并监听变化，按系统版本拦截 DPI 持久化与分辨率重置相关方法。 */
    override fun onHook() {
        //移除DPI重启恢复
        var isDpi = preferences(ModulePrefs).getBoolean("remove_dpi_restart_recovery", false)
        dataChannel.wait<Boolean>("remove_dpi_restart_recovery") { isDpi = it }

        /** 窗口管理服务类名，用于按类型定位 DisplayWindowSettings 中的宿主服务字段 */
        val windowManagerService = "com.android.server.wm.WindowManagerService"

        //Source DisplayWindowSettings
        //分辨率切换时 density==初始密度会传 0 清空持久化值，替换为用户强制密度
        if (SDK >= A14) {
            "com.android.server.wm.DisplayWindowSettings".toClass().resolve().apply {
                method {
                    name = "setForcedDensity"
                    parameterCount { it in 2..3 }
                }.hookAll {
                    before {
                        if (!isDpi) return@before
                        val density = arg(1).get<Int>() ?: 0
//                    val userId = if (method.parameterCount == 3) lastArg().get<Int>() ?: 0 else null
//                    YLog.debug("${method.name} is call -> $density | $userId")

                        //取不到所属服务或 Context 时无法读取强制密度，放行原实现
                        val service = firstFieldOrNull { type = windowManagerService }?.of(instance)?.get()
                            ?: run {
                                YLog.error("HookWindowManagerService: WindowManagerService field not found, fallback")
                                return@before
                            }
                        val context = service.asResolver().firstFieldOrNull { type = Context::class }
                            ?.get<Context>() ?: run {
                            YLog.error("HookWindowManagerService: Context field not found, fallback")
                            return@before
                        }
                        val resolver = context.contentResolver
                        //没有记录强制密度时保持宿主原参数
                        val forcedDensity = Settings.Secure.getString(
                            resolver, "display_density_forced"
                        )?.toIntOrNull() ?: return@before
                        //宿主传入 0 表示清空持久化密度，此时改为写入当前强制密度
                        if (density == 0) arg(1).set(forcedDensity)
                    }
                }
            }
        }

        //Source DisplayContentExtImpl
        if (SDK >= A14) {
            "com.android.server.wm.DisplayContentExtImpl".toClass().resolve().apply {
                firstMethod {
                    name = "setForcedDisplayInfoForWmSize"
                    parameterCount = 5
                }.hook {
                    before {
                        if (!isDpi) return@before
//                    val width = firstArg().get<Int>() ?: 0
//                    val height = arg(1).get<Int>() ?: 0
//                    val density = arg(2).get<Int>() ?: 0
//                    val userId = arg(3).get<Int>() ?: 0
                        val service = lastArg().get() ?: return@before
//                    YLog.debug("${method.name} is call -> $width | $height | $density | $userId")

                        //最后一个参数是宿主的窗口管理服务，经它取 Context 读取强制密度
                        val context = service.asResolver().firstFieldOrNull { type = Context::class }
                            ?.get<Context>() ?: run {
                            YLog.error("HookWindowManagerService: Context field not found, fallback")
                            return@before
                        }
                        val resolver = context.contentResolver
                        val forcedDensity = Settings.Secure.getString(
                            resolver, "display_density_forced"
                        )?.toIntOrNull() ?: return@before
                        //用当前强制密度替换宿主传入的密度参数（索引 2）
                        arg(2).set(forcedDensity)
                    }
                }
            }
        }

        //Source OplusResolutionSwitchImpl
        "com.android.server.wm.OplusResolutionSwitchImpl".toClass().resolve().apply {
            //新版本有 resetDensityIfNeed：开关开启时置空结果跳过密度重置
            firstMethodOrNull { name = "resetDensityIfNeed" }?.hook {
                before {
                    if (isDpi) result = null
                }
            } ?: run {
                //旧版本没有该方法：改为在分辨率设置变更时把“需要重置”标记改为 false
                firstMethod { name = "onResolutionSettingsChange"; parameterCount = 1 }.hook {
                    before {
                        if (isDpi) firstArg().set(false)
                    }
                }
                firstMethodOrNull {
                    name = "onFakeResolutionSettingsChange"
                    parameterCount = 1
                }?.hook {
                    before {
                        if (isDpi) firstArg().set(false)
                    }
                }
            }
        }
    }
}