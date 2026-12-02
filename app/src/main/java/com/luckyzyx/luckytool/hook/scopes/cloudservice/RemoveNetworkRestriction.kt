package com.luckyzyx.luckytool.hook.scopes.cloudservice

import android.content.Context
import android.net.ConnectivityManager
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.hookAll
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import org.luckypray.dexkit.DexKitBridge

/**
 * 移除云服务数据网络限制。
 *
 * 云服务用网络类型作为限制的唯一输入：1 为蜂窝、2 为 WiFi，
 * 把 1 改写为 2 后备份、恢复、同步链路即按 WiFi 执行。
 *
 * 该类在版本间迁移过归属，按代际依次尝试，任一命中即返回；全部未命中只记录日志，
 * 不再抛出异常中断 onPackageReady。
 */
class RemoveNetworkRestriction(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {
    override fun onHook() {
        if (hookNetworkStatusDelegate()) return
        if (hookLegacyNetworkUtil()) return
        YLog.error("RemoveNetworkRestriction -> no network type method matched")
    }

    /**
     * 11.x 起（11.5.9 实测）：网络类型收敛到 NetworkStatusDelegate，
     * 特征为 NetworkStatusDelegate 日志 TAG + (Context):Int + (Int):Boolean，全包唯一。
     */
    private fun hookNetworkStatusDelegate(): Boolean {
        val byTag = runCatching {
            dexKitBridge.findClass {
                matcher {
                    usingStrings("NetworkStatusDelegate")
                    methods {
                        add {
                            paramTypes(classOf<Context>())
                            returnType(classOf<Int>())
                        }
                        add {
                            paramTypes(classOf<Int>())
                            returnType(classOf<Boolean>())
                        }
                    }
                }
            }.firstOrNull { it.name.toClass().hasNetworkTypeGetter() }
        }.getOrNull()

        // TAG 被改写时退回结构锚：类内持有 ConnectivityManager 且提供网络类型
        val byStructure = if (byTag == null) runCatching {
            dexKitBridge.findClass {
                matcher {
                    usingStrings("connectivity")
                    methods {
                        add {
                            paramTypes(classOf<Context>())
                            returnType(classOf<ConnectivityManager>())
                        }
                        add {
                            paramTypes(classOf<Context>())
                            returnType(classOf<Int>())
                        }
                        add {
                            paramTypes(classOf<Int>())
                            returnType(classOf<Boolean>())
                        }
                    }
                }
            }.firstOrNull { it.name.toClass().hasNetworkTypeGetter() }
        }.getOrNull() else null

        val holder = byTag ?: byStructure ?: return false

        holder.name.toClass().resolve().apply {
            method {
                parameterCount { it == 1 }
                parameters { it[0] == classOf<Context>() }
                returnType = Int::class
            }.hookAll {
                after { if (result<Int>() == 1) result = 2 }
            }
        }
        YLog.debug("RemoveNetworkRestriction -> ${holder.name}")
        return true
    }

    /**
     * 6.x / 7.x 旧实现：NetworkUtil 提供无参网络类型方法，以及 isMobileDataNetwork /
     * isNetworkConnected 判定。
     */
    private fun hookLegacyNetworkUtil(): Boolean {
        val holder = runCatching {
            dexKitBridge.findClass {
                matcher {
                    methods {
                        add {
                            paramCount(0)
                            returnType(classOf<Int>())
                            usingStrings("connectivity")
                            usingNumbers(0, 1, 2)
                        }
                        add {
                            paramTypes(classOf<Int>())
                            returnType(classOf<Boolean>())
                        }
                        add {
                            paramTypes(classOf<Context>())
                            returnType(classOf<Boolean>())
                            usingStrings("NetworkUtil", "connectivity", "isMobileDataNetwork")
                        }
                        add {
                            paramTypes(classOf<Context>())
                            returnType(classOf<Boolean>())
                            usingStrings("NetworkUtil", "connectivity", "isNetworkConnected")
                        }
                    }
                }
            }.firstOrNull()
        }.getOrNull() ?: return false

        holder.name.toClass().resolve().apply {
            method {
                emptyParameters()
                returnType = Int::class
            }.hookAll {
                after { if (result<Int>() == 1) result = 2 }
            }
        }
        YLog.debug("RemoveNetworkRestriction -> ${holder.name} (legacy)")
        return true
    }

    private fun Class<*>.hasNetworkTypeGetter() = runCatching {
        declaredMethods.any { method ->
            method.returnType == Int::class.javaPrimitiveType &&
                method.parameterTypes.size == 1 &&
                method.parameterTypes[0] == Context::class.java
        }
    }.getOrDefault(false)
}