package com.luckyzyx.luckytool.hook.scopes.beaconlink

import android.content.Context
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import org.luckypray.dexkit.DexKitBridge

/**
 * 解除畅联（BeaconLink）的每日使用时长限制。
 *
 * 定位同时持有共享配置开关与计时时间戳的 IDs 类：若存在接收 String 并返回 Boolean 的开关读取方法，
 * 拦截后恒返回 true；否则把接收 String、Long 的构造入口的 Long 参数置 0，使剩余时长重新计算。
 *
 * @property dexKitBridge 仅在 [onHook] 执行期间有效的 DexKit 桥，用于定位 IDs 类
 */
class RemoveBeaconLinkTimeLimit(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

    /** 定位 IDs 类并按可用入口挂载：优先让开关判断恒为 true，否则重置时间戳参数 */
    override fun onHook() {
        //Source IDs.java
        dexKitBridge.findClass {
            matcher {
                fields {
                    add {
                        type(classOf<String>())
                        addReadMethod {
                            returnType(classOf<HashMap<*, *>>())
                        }
                    }
                    add {
                        type(classOf<Long>())
                        addWriteMethod {
                            paramTypes(classOf<Context>(), classOf<String>(), classOf<String>())
                        }
                        addReadMethod {
                            paramTypes(classOf<Context>(), classOf<String>(), classOf<String>())
                        }
                    }
                }
                fieldCount(2)
            }
        }.apply {
            checkDataList("IDs")

            singleOrNull()?.name?.toClass()?.resolve()?.apply {
                //优先拦截时长开关读取，命中时直接放行使用
                firstMethodOrNull {
                    parameters(String::class)
                    returnType = Boolean::class
                }?.intercept { true } ?: run {
                    //没有开关读取方法时退回构造入口，把时间戳参数清零以重置计时
                    firstConstructor {
                        parameters(String::class, Long::class)
                    }.hook {
                        before {
                            lastArg().set(0L)
                        }
                    }
                }
            }
        }
    }
}