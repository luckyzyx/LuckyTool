package com.luckyzyx.luckytool.hook.scopes.battery

import android.app.NotificationManager
import android.content.Context
import android.os.Handler
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.interceptAll
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import com.luckyzyx.luckytool.utils.ModulePrefs
import org.luckypray.dexkit.DexKitBridge

/**
 * 按偏好屏蔽电池相关通知（系统界面/电池管理进程）。
 *
 * 先通过 DexKit 定位 NotifyUtil 类，再按两个独立开关分别拦截：
 * 1. 高性能模式通知：拦截无参 Void 方法，直接返回空以跳过通知构建；
 * 2. 高耗电应用提醒：拦截接收 String、Boolean 的 Void 方法，全部直接返回空。
 * 任一查询结果缺失只记录日志并跳过对应 hook，不影响另一项。
 *
 * @property dexKitBridge onHook 执行期间有效的 DexKit 桥，全部查询在 onHook 内完成，回调不再访问。
 */
class HookBatteryNotify(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

    /**
     * 装载通知屏蔽 hook：读取模块偏好，按开关安装对应的链式拦截。
     * DexKit 查询只在此处进行，桥关闭后不再调用。
     */
    override fun onHook() {
        // 高性能模式通知开关（Channel high_performance_channel_id）
        val highPerformance =
            preferences(ModulePrefs).getBoolean("remove_high_performance_mode_notifications", false)
        // 高耗电应用提醒开关（Channel PowerConsumptionOptimizationChannel / PowerConsumptionOptimizationChannelLow）
        val highBatteryConsumption =
            preferences(ModulePrefs).getBoolean("remove_app_high_battery_consumption_warning", false)
        //Channel smart_charge_channel_id 20
//        val smartRapidCharge = preferences(ModulePrefs).getBoolean("remove_smart_rapid_charging_notification", false)

        //Source NotifyUtil
        dexKitBridge.findClass {
            matcher {
                fields {
                    addForType(classOf<Context>())
                    addForType(classOf<Handler>())
                    addForType(classOf<NotificationManager>())
                }
                addMethod {
                    paramTypes(classOf<String>(), classOf<Boolean>())
                    returnType(Void.TYPE)
                }
                usingStrings("NotifyUtil")
            }
        }.apply {
            checkDataList("HookBatteryNotify NotifyUtil")

            if (highPerformance) {
                findMethod {
                    matcher {
                        paramCount(0)
                        returnType(Void.TYPE)
                        usingStrings("high_performance_channel_id", "ACTION_HIGH_PERFORMANCE")
                        usingNumbers(5)
                    }
                }.apply {
                    checkDataList("HookBatteryNotify HighPerformance")
                    val highPerformanceMethod = singleOrNull()
                    if (highPerformanceMethod == null) {
                        YLog.error("HookBatteryNotify HighPerformance method not found")
                    } else {
                        highPerformanceMethod.className.toClassOrNull()?.resolve()?.apply {
                            firstMethodOrNull {
                                name = highPerformanceMethod.methodName
                                emptyParameters()
                            }?.intercept { null }
                        }
                    }
                }
            }

            if (highBatteryConsumption) {
                val notifyUtil = singleOrNull()
                if (notifyUtil == null) {
                    YLog.error("HookBatteryNotify NotifyUtil class not found")
                } else {
                    notifyUtil.name.toClassOrNull()?.resolve()?.apply {
                        method {
                            parameters(String::class, Boolean::class)
                            returnType = Void.TYPE
                        }.interceptAll { null }
                    }
                }
            }
        }
    }
}