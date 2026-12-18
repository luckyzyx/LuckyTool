package com.luckyzyx.luckytool.hook.globals

import android.util.ArrayMap
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.utils.getOSVersionCode

/**
 * 系统特性开关覆写的 hook 入口，用于在运行 PackageManagerService 的进程里
 * 把模块配置的特性映射注入 [PmsFeature]。
 */
object HookGlobalPmsFeature : YukiBaseHooker() {

    /** 组装特性开关映射并加载 [PmsFeature]；当前没有默认项，映射为空时宿主结果不受影响。 */
    override fun onHook() {
        //版本号保留给后续按宿主版本区分的特性开关使用
        val osCode = getOSVersionCode
        //特性名到覆写值的映射，目前为空表
        val list = ArrayMap<String, Boolean>().apply {

        }
        loadHooker(PmsFeature(list))
    }

    /**
     * 拦截 PackageManagerService.hasSystemFeature，用构造传入的映射覆写宿主特性查询结果。
     * @param features 特性名到覆写值的映射；未命中的特性键保持宿主原实现
     */
    class PmsFeature(private val features: Map<String, Boolean>) : YukiBaseHooker() {

        /** 定位 PackageManagerService.hasSystemFeature 并在 before 中按映射覆写返回值。 */
        override fun onHook() {
            //Source PackageManagerService
            "com.android.server.pm.PackageManagerService".toClass().resolve().apply {
                firstMethod {
                    name = "hasSystemFeature"
                    parameters(String::class, Int::class)
                    returnType = Boolean::class
                }.hook {
                    before {
                        val key = firstArg().get<String>()
                        //空键不写 result，保持宿主原返回值
                        if (key.isNullOrBlank()) return@before
                        val value = features[key]
                        if (value != null) result = value
                    }
                }
            }
        }
    }
}