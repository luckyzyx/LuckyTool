package com.luckyzyx.luckytool.hook.scopes.battery

import android.content.Context
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import org.luckypray.dexkit.DexKitBridge

/**
 * 移除电池插件对第三方模块的限制加载。
 *
 * 通过 DexKit 定位持有 Context/String 字段并包含 loadRestrictPlugin、onPluginConnected 的
 * PluginSupporter 类，再遍历其中所有使用 loadRestrictPlugin 标识的方法，拦截后不加载受限插件。
 *
 * @property dexKitBridge 仅在 [onHook] 执行期间有效的 DexKit 桥，用于定位目标类与方法
 */
class RemoveBatteryRestrictPlugin(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

    /**
     * 定位 PluginSupporter 及其 loadRestrictPlugin 相关方法并全部拦截为返回 null。
     *
     * 方法可能有多个（例如不同插件类型各有一个重载），因此按多结果预期收集并逐个挂载。
     */
    override fun onHook() {
        //Source PluginSupporter
        //Search loadRestrictPlugin / battery_restrict_plugin
        dexKitBridge.findClass {
            matcher {
                addFieldForType(classOf<Context>())
                addFieldForType(classOf<String>())
                usingStrings(
                    "loadRestrictPlugin",
                    "onPluginConnected"
                )
            }
        }.apply {
            checkDataList("PluginSupporter")

            findMethod {
                matcher {
                    usingStrings("loadRestrictPlugin")
                }
            }.apply {
                checkDataList("loadRestrictPlugin", onlyOne = false)

                //同一标识可能命中多个重载，逐个用其真实方法名与参数个数重新解析并拦截
                forEach { data ->
                    data.className.toClass().resolve().apply {
                        firstMethod {
                            name = data.methodName
                            parameterCount = data.paramCount
                        }.intercept { null }
                    }
                }
            }
        }
    }
}