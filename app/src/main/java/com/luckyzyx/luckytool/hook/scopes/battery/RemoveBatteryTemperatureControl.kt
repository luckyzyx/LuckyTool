package com.luckyzyx.luckytool.hook.scopes.battery

import android.content.ContentResolver
import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.interceptAll
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import org.luckypray.dexkit.DexKitBridge

/**
 * 关闭电池的温度控制逻辑。
 *
 * 分别拦截温度控制消息处理、温度控制器中心、监控启动入口以及工具类中带 Looper 参数的方法，
 * 让宿主不再执行温度限制相关流程。
 *
 * @property dexKitBridge 仅在 [onHook] 执行期间有效的 DexKit 桥，用于定位温度控制相关类与方法
 */
class RemoveBatteryTemperatureControl(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

    /**
     * 依次定位并拦截四个温度控制入口。
     *
     * 每个入口独立挂载；此处只做安装期定位，窗口内找不到的类或方法会记录日志并跳过。
     */
    override fun onHook() {
        //Source ThermalControlHandler / ThermalControllHandler
        dexKitBridge.findClass {
            matcher {
                addFieldForType(classOf<Context>())
//                addFieldForType(Looper::class.java)
                addMethod { name("handleMessage") }
//                usingStrings("ThermalControllHandler")
                usingStrings("ThermalControl", "Handler")
            }
        }.apply {
            checkDataList("RemoveBatteryTemperatureControl find ThermalControlHandler")
            singleOrNull()?.name?.toClass()?.resolve()?.apply {
                firstMethod { name = "handleMessage" }.intercept { null }
            }
        }

        //Source ThermalControllerCenter
        dexKitBridge.findClass {
            matcher {
                usingStrings("ThermalControllerCenter")
            }
        }.apply {
            checkDataList("RemoveBatteryTemperatureControl find ThermalControllerCenter")

            //所有接收 Looper 的入口都绕过原实现，温度回调不再被调度
            singleOrNull()?.name?.toClass()?.resolve()?.apply {
                method { parameters(Looper::class) }.interceptAll { null }
            }
        }

        //Source ThermalControlMonitor
        dexKitBridge.findClass {
            matcher {
                usingStrings("ThermalControlMonitor")
            }
        }.apply {
            checkDataList(
                "RemoveBatteryTemperatureControl find ThermalControlMonitor", onlyOne = false
            )

            findMethod {
                matcher {
                    paramCount(0)
                    returnType(Void.TYPE)
                    usingFields {
                    add { type(classOf<Boolean>()) }
                        add { type(classOf<Handler>()) }
                        add { type(classOf<ContentResolver>()) }
                        add { type(classOf<ContentObserver>()) }
                    }
                    addInvoke {
                        paramCount(0)
                        returnType(Void.TYPE)
                    }
                }
            }.apply {
                checkDataList("RemoveBatteryTemperatureControl find startMonitor")

                //startMonitor 无参无返回，拦截为 null 后不会注册温度监控观察者
                singleOrNull()?.let { data ->
                    data.className.toClass().resolve().apply {
                        firstMethod { name = data.name; emptyParameters() }.intercept { null }
                    }
                }
            }
        }

        //Source ThermalControlUtils
        //带 Looper 参数的方法负责把温度监听投递到指定线程，直接跳过即可停止监测
        "com.oplus.thermalcontrol.ThermalControlUtils".toClass().resolve().apply {
            firstMethod { parameters(Looper::class) }.intercept { null }
        }
    }
}