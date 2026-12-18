package com.luckyzyx.luckytool.hook.scopes.android

import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog

/**
 * 关闭无障碍服务的安全警告弹窗。
 * 运行在 system_server 的系统服务管理器中：宿主在读取全局配置、处理应用变更与解析配置 JSON
 * 之后都会把 FraudBehaviorDetectManager 的 mConfig.enabled 写回为 true，这里在对应时机把它改回
 * false，使无障碍服务不再弹出风险提示；各字段缺失时只记日志并跳过。
 */
object DisableAccessibilityWarningDialog : YukiBaseHooker() {

    /** 拦截异常行为检测管理器刷新配置的三个入口，执行后强制关闭警告开关。 */
    override fun onHook() {
        //Source FraudBehaviorDetectManager
        "com.android.server.am.FraudBehaviorDetectManager".toClass().resolve().apply {
            //更新全局关闭配置并写回 XML 后：部分版本没有该方法，缺失时跳过
            firstMethodOrNull {
                name = "updateGlobalCloseConfigToXmlFile"
                parameters(Boolean::class, Int::class)
            }?.hook {
                after {
                    val mConfig = firstFieldOrNull { name = "mConfig" }?.of(instance)?.get<Any>()
                        ?: run {
                            YLog.error("DisableAccessibilityWarningDialog: mConfig not found, skip")
                            return@after
                        }
                    mConfig.asResolver().firstFieldOrNull { name = "enabled" }?.let { it.set(false) }
                        ?: YLog.error("DisableAccessibilityWarningDialog: enabled not found, skip")
                }
            }
            //应用列表变化时重建配置：在方法执行前先关闭警告开关，避免后续重新打开
            firstMethodOrNull {
                name = "handleChangedApps"
                parameterCount = 3
            }?.hook {
                before {
                    val mConfig = firstFieldOrNull { name = "mConfig" }?.of(instance)?.get<Any>()
                        ?: run {
                            YLog.error("DisableAccessibilityWarningDialog: mConfig not found, skip")
                            return@before
                        }
                    mConfig.asResolver().firstFieldOrNull { name = "enabled" }?.let { it.set(false) }
                        ?: YLog.error("DisableAccessibilityWarningDialog: enabled not found, skip")
                }
            }
            //从 JSON 读取配置后同样将警告开关改回 false
            firstMethod {
                name = "jsonToConfig"
                parameters("java.io.InputStream")
            }.hook {
                after {
                    val mConfig = firstFieldOrNull { name = "mConfig" }?.of(instance)?.get<Any>()
                        ?: run {
                            YLog.error("DisableAccessibilityWarningDialog: mConfig not found, skip")
                            return@after
                        }
                    mConfig.asResolver().firstFieldOrNull { name = "enabled" }?.let { it.set(false) }
                        ?: YLog.error("DisableAccessibilityWarningDialog: enabled not found, skip")
                }
            }
        }
    }
}