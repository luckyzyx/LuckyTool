package com.luckyzyx.luckytool.hook.scopes.safecenter

import android.content.Context
import android.content.pm.ApplicationInfo
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.hookAll
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import org.luckypray.dexkit.DexKitBridge

/**
 * 解除旧版安全中心的开启启动数量上限。
 * @property dexKitBridge DexKit 检索桥，仅在 onHook 执行期间可用（由宿主在桥的 use 块内驱动本 hooker）。
 */
class UnlockStartupLimitOld(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

    /**
     * 用结构特征定位 StartupManager，在其接收 Context 的方法执行后把实例中的 int 上限字段改为 999。
     */
    override fun onHook() {
        //Source StartupManager.java
        //Search -> auto_start_max_allow_count -> update max allow count
        dexKitBridge.findClass {
            matcher {
                fields {
                    addForType(classOf<Int>())
                    addForType(classOf<Any>())
                    addForType(classOf<Map<*,*>>())
                    addForType(classOf<Boolean>())
                    addForType(classOf<Context>())
                }
                methods {
                add { paramTypes(classOf<List<*>>()) }
                    add { paramTypes(classOf<String>()) }
                    add { returnType(Void.TYPE) }
                    add { returnType(classOf<List<*>>()) }
                    add { returnType(classOf<Boolean>()) }
                    add { returnType(classOf<ApplicationInfo>()) }
                }
                usingStrings("StartupManager")
            }
        }.apply {
            checkDataList("UnlockStartupLimitOld")
            // 类搜索结果为空时放弃 hook
            val className = singleOrNull()?.name ?: return@apply
            className.toClass().resolve().apply {
                method {
                    parameters(Context::class)
                    returnType = Void.TYPE
                }.hookAll {
                    after {
                        // 把自启动数量上限抬到 999；字段缺失时保留原值并记录日志
                        firstFieldOrNull { type = Int::class }?.set(999)
                            ?: YLog.debug("UnlockStartupLimitOld -> 未找到 int 上限字段，保留原值")
                    }
                }
            }
        }
    }
}