package com.luckyzyx.luckytool.hook.globals

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog

/**
 * 覆写宿主特性开关查询的 hooker：拦截 OplusFeatureConfigManager.hasFeature，
 * 返回模块在 [features] 中指定的布尔值；未配置的键保持宿主原结果。
 * 在 system_server 进程还会拦截服务侧 OplusFeatureConfigManagerService 的 hasFeature/hasFeatureMap。
 * @param features 特性名到覆写值的映射，仅包含模块设置开启的项
 */
class HookFeatureConfigManager(private val features: Map<String, Boolean>) : YukiBaseHooker() {

    /**
     * 按进程定位宿主特性查询方法并安装拦截：应用进程只处理客户端类，
     * system_server 额外处理服务侧类；可选方法缺失时记日志并跳过，不中断其它拦截。
     */
    override fun onHook() {
        if (features.isEmpty()) return

        //Source OplusFeatureConfigManager
        "com.oplus.content.OplusFeatureConfigManager".toClassOrNull()?.resolve()?.apply {
            firstMethodOrNull {
                name = "hasFeature"
                parameters(String::class)
                returnType = Boolean::class
            }?.hook {
                before {
                    val key = firstArg().get<String>()
                    //空键或未配置的键不写 result，保留宿主原返回值
                    if (key.isNullOrBlank()) return@before
                    val value = features[key]
                    if (value != null) result = value
                }
            } ?: YLog.debug("OplusFeatureConfigManager.hasFeature not found, skip")
        } ?: YLog.debug("OplusFeatureConfigManager not found, skip")

        //系统服务类只存在于 system_server，普通应用进程到此结束
        if (packageName != "android") return

        //Source OplusFeatureConfigManager -> OplusFeatureConfigManagerService
        "com.android.server.content.OplusFeatureConfigManagerService".toClassOrNull()?.resolve()
            ?.apply {
                firstMethodOrNull {
                    name = "hasFeature"
                    parameters(String::class)
                    returnType = Boolean::class
                }?.hook {
                    before {
                        val key = firstArg().get<String>() ?: ""
                        if (key.isBlank()) return@before
                        val value = features[key]
                        if (value != null) result = value
                    }
                } ?: YLog.debug("OplusFeatureConfigManagerService.hasFeature not found, skip")
                //两参重载是服务端内部聚合查询入口，与 hasFeature 各自独立安装
                firstMethodOrNull {
                    name = "hasFeatureMap"
                    parameters(String::class, Int::class)
                    returnType = Boolean::class
                }?.hook {
                    before {
                        val key = firstArg().get<String>() ?: ""
                        if (key.isBlank()) return@before
                        val value = features[key]
                        if (value != null) result = value
                    }
                } ?: YLog.debug("OplusFeatureConfigManagerService.hasFeatureMap not found, skip")
            } ?: YLog.debug("OplusFeatureConfigManagerService not found, skip")
    }
}