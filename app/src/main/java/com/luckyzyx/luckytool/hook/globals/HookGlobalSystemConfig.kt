package com.luckyzyx.luckytool.hook.globals

import android.util.ArrayMap
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.getOSVersionCode

/**
 * 系统可用特性列表的 hook 入口：按模块设置收集需要从 SystemConfig 中移除的特性名，
 * 再交给 [SystemConfigFeature] 在运行 SystemConfig 的进程里拦截。
 */
object HookGlobalSystemConfig : YukiBaseHooker() {

    /** 读取设置组装要剔除的系统特性名列表，并加载 [SystemConfigFeature]。 */
    override fun onHook() {
        //版本号保留给后续按宿主版本区分的特性剔除使用
        val osCode = getOSVersionCode
        //要视为不可用的系统特性名列表，由各项设置累加
        val list = ArrayList<String>().apply {
            //Source OplusRateLimitClassfier AppTypeClassfier initFeature
            //Source CredentialManagerService
            //Source OplusClearDataProtectManager interceptClearUserDataIfNeeded
            //Source PackageManagerServiceExtImpl shouldRemoveUpdatedMainlineApk
            if (preferences(ModulePrefs).getBoolean("remove_gms_usage_restrictions", false)) {
                add("cn.google.services")
                add("com.google.android.feature.services_updater")
            }
        }
        loadHooker(SystemConfigFeature(list))
    }

    /**
     * 拦截 SystemConfig.getAvailableFeatures 的返回结果，把构造传入的特性名从可用特性表中剔除。
     * @param features 需要剔除的特性名列表；为空时 removeAll 不会改变宿主结果
     */
    class SystemConfigFeature(private val features: ArrayList<String>) : YukiBaseHooker() {

        /** 定位 SystemConfig.getAvailableFeatures 并在 after 中删除指定特性项。 */
        override fun onHook() {
            //Source SystemConfig
            "com.android.server.SystemConfig".toClass().resolve().apply {
                firstMethod {
                    name = "getAvailableFeatures"
                    returnType = ArrayMap::class
                }.hook {
                    after {
                        //结果缺失或类型不符时直接跳过，避免在宿主回调里抛出类型转换异常
                        val map = runCatching { result<ArrayMap<String, Any>>() }.getOrNull()
                            ?: return@after
                        map.removeAll(features)
                    }
                }
            }
        }
    }
}