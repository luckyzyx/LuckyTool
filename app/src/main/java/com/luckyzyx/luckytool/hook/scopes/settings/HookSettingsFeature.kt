package com.luckyzyx.luckytool.hook.scopes.settings

import android.content.pm.ApplicationInfo
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.hookAll
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.utils.A13
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.SDK
import org.luckypray.dexkit.DexKitBridge

/**
 * 设置功能的版本相关 hook 入口，运行在设置进程。
 * Android 13 之前宿主没有永不息屏选项，需要加载内部 hooker 通过 DexKit 定位超时判断并改写结果。
 * @property dexKitBridge 仅在 onHook 执行期间有效的 DexKit 桥
 */
class HookSettingsFeature(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {
    /** 安装 hook：仅在 Android 13 以下加载永不息屏 hooker */
    override fun onHook() {
        if (SDK < A13) loadHooker(HookExpUst(dexKitBridge))
    }

    /** 旧版本「永不息屏」实现：配合模块开关，在宿主判断 24 小时超时选项时返回可用 */
    class HookExpUst(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {
        /** 读取永不息屏开关，通过 DexKit 定位过期时间判断方法并拦截 */
        override fun onHook() {
            // 用户是否开启永不息屏；onHook 时读取一次
            val neverTimeout = preferences(ModulePrefs).getBoolean("enable_show_never_timeout", false)

            //Source ExpUstUtils
            dexKitBridge.findClass {
                matcher {
                    methods {
                    add { returnType(classOf<String>()) }
                        add { returnType(classOf<Boolean>()) }
                        add { returnType(classOf<ApplicationInfo>()) }
                        add { paramTypes(classOf<String>()) }
                        add { paramTypes(classOf<Int>()) }
                        add { paramTypes(classOf<Int>(), classOf<String>()) }
                        add { paramTypes(classOf<String>()) }
                        add { paramTypes(classOf<String>(), classOf<String>()) }
                    }
                    usingStrings("screen_off_timeout")
                }
            }.apply {
                checkDataList("HookExpUst")
            }.singleOrNull()?.name?.toClass()?.resolve()?.apply {
                method {
                    parameters(Int::class)
                    returnType = Boolean::class
                }.hookAll {
                    before {
                        when (firstArg().get<Int>() ?: 0) {
                            //Source DisplayTimeOutController -> 永不息屏(24H)
                            // 11 是宿主表示永不息屏的选项值；关闭开关时保持原判断
                            11 -> if (SDK < A13 && neverTimeout) result = true
                        }
                    }
                }
            }
        }
    }
}