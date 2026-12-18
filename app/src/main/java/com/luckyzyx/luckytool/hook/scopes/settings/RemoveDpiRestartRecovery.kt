package com.luckyzyx.luckytool.hook.scopes.settings

import android.content.Context
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import org.luckypray.dexkit.DexKitBridge

/**
 * 移除修改 DPI 后的恢复流程，运行在设置进程。
 * 通过 DexKit 按字符串与参数结构定位设置工具里恢复显示密度的方法并拦截，使其返回 null 而不执行宿主恢复逻辑。
 * @property dexKitBridge 仅在 onHook 执行期间有效的 DexKit 桥
 */
class RemoveDpiRestartRecovery(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {
    /** 安装 hook：加载内部 hooker，把 DexKit 桥传给实际的定位实现 */
    override fun onHook() {
        loadHooker(HookSettingsUtils(dexKitBridge))
    }

    /** 实际执行 DexKit 定位与拦截的内部 hooker；桥只在 onHook 内有效 */
    class HookSettingsUtils(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {
        /** 定位 SettingsUtils 中恢复显示密度的方法并拦截 */
        override fun onHook() {
            //Source SettingsUtils
            dexKitBridge.findClass {
                matcher {
                    addMethod {
                        paramTypes(classOf<Context>(), classOf<Boolean>())
                    }
                    addMethod {
                        paramTypes(
                            classOf<String>(),
                            classOf<Int>(),
                            classOf<Int>(),
                            classOf<Boolean>()
                        )
                        usingStrings("restoreCompassPhoneDisplayDensity")
                    }
                    addMethod {
                        paramTypes(classOf<Context>(), classOf<String>(), classOf<Int>())
                        usingStrings("restorePhoneDisplayDensity")
                    }
                    usingStrings("SettingsUtils")
                }
            }.apply {
                checkDataList("RemoveDpiRestartRecovery Clazz")
                findMethod {
                    matcher {
                        paramTypes(classOf<Context>(), classOf<Boolean>())
                        addInvoke {
                            paramTypes(
                                classOf<String>(), classOf<Int>(),
                                classOf<Int>(), classOf<Boolean>()
                            )
                            usingStrings("restoreCompassPhoneDisplayDensity")
                        }
                        addInvoke {
                            paramTypes(classOf<Context>(), classOf<String>(), classOf<Int>())
                            usingStrings("restorePhoneDisplayDensity")
                        }
                    }
                }.apply {
                    checkDataList("RemoveDpiRestartRecovery Method")
                    singleOrNull()?.apply {
                        // apply 的 receiver 是宿主方法数据，先存下方法名再切到类解析作用域
                        val targetMethodName = methodName
                        className.toClass().resolve().apply {
                            firstMethod {
                                name = targetMethodName
                                parameters(Context::class, Boolean::class)
                            }.intercept { null } // 直接跳过恢复流程
                        }
                    }
                }
            }
        }
    }
}