package com.luckyzyx.luckytool.hook.scopes.gallery

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import com.luckyzyx.luckytool.utils.ModulePrefs
import org.luckypray.dexkit.DexKitBridge

/**
 * 图库功能开关管理器（FunctionSwitchManager）的拦截，运行在 com.coloros.gallery 进程。
 * 宿主通过该类的方法决定各功能开关是否开启；这里在方法返回后按开关名覆写结果，
 * 当前接入「姜文电影滤镜」偏好，其它开关保持宿主导出的值。
 * @param dexKitBridge 宿主 APK 的 DexKit 桥，仅在 [onHook] 内有效
 */
class HookFunctionManager(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

    /** 定位 FunctionSwitchManager 并拦截单 String 入参的开关查询方法，按开关名覆写返回值。 */
    override fun onHook() {
        //姜文电影滤镜开关：onHook 时读取一次
        val jangWen = preferences(ModulePrefs).getBoolean("enable_gallery_jiangwen_filter", false)

        //Source FunctionSwitchManager
        val managerClass = dexKitBridge.findClass {
            matcher {
                fields {
                    addForType(classOf<Map<*,*>>())
                }
                methods {
                    add {
                    paramTypes(classOf<String>())
                        returnType(classOf<Boolean>())
                        usingStrings("FunctionSwitchManager", "getGroupName", "spKey")
                    }
                    add {
                        paramCount(1..5)
                        returnType(Void.TYPE)
                    }
                }
                usingStrings("FunctionSwitchManager")
            }
        }.checkDataList("HookFunctionManager").singleOrNull() ?: return

        managerClass.name.toClass().resolve().apply {
            firstMethod {
                parameters(String::class)
                returnType(Boolean::class)
            }.hook {
                after {
                    when (firstArg().get<String>() ?: "") {
                        //姜文电影滤镜：开关开启时强制宿主认为该功能可用
                        "pref_jiangwen_filter_enable" -> if (jangWen) result = true
                    }
                }
            }
        }
    }
}