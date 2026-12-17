package com.luckyzyx.luckytool.hook.scopes.ota

import android.content.Context
import android.os.PowerManager
import android.os.SystemProperties
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import org.luckypray.dexkit.DexKitBridge
import java.io.File

/**
 * 去除 OTA 本地更新校验限制的 hooker 入口。
 *
 * 依次加载三个子 hooker，在 OTA 本地安装流程的不同环节放行：
 * - ABUpdateUtils：改写权限校验参数列表并设置 sys.ota.grant_ota_local_update；
 * - LocalPcakgeInfoUtil：按文件路径是否降级包改写包信息校验列表；
 * - HookPayloadProperties（ABUpdateManager）：在 applyPayload 前设置放行属性。
 */
class RemoveOTALocalUpdateVerity(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

    /** 依次加载三个子 hooker，每个子 hooker 各自用 DexKit 桥完成定位。 */
    override fun onHook() {
        loadHooker(HookABUpdateUtils(dexKitBridge))
        loadHooker(HookLocalPcakgeInfoUtil(dexKitBridge))
        loadHooker(HookPayloadProperties(dexKitBridge))
    }

    /**
     * 改写 ABUpdateUtils 权限校验列表的 hooker。
     *
     * 拦截接收 (File, String) 的方法，在其返回的参数列表上按文件是否为降级包做不同改写，
     * 最后写入 sys.ota.grant_ota_local_update=true 放行本地升级。
     */
    class HookABUpdateUtils(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

        /**
         * 定位 ABUpdateUtils 类并按 (File, String) 参数匹配目标方法，挂 after 回调；
         * 定位或解析失败时直接放弃，不干扰宿主原有校验。
         */
        override fun onHook() {
            //Source ABUpdateUtils
            val abUpdateUtils = dexKitBridge.findClass {
                matcher {
                    methods {
                        add { paramCount(0); returnType(classOf<Boolean>()) }
                        add { paramTypes(classOf<File>(), classOf<String>()) }
                        add { paramTypes(classOf<List<*>>()) }
                    }
                    usingStrings("ABUpdateUtils")
                }
            }.apply {
                checkDataList("RemoveOTALocalUpdateVerity find ABUpdateUtils")
            }.singleOrNull() ?: return

            abUpdateUtils.name.toClass().resolve().apply {
                firstMethodOrNull { parameters(File::class, String::class) }?.hook {
                    after {
                        // 只改写返回列表与系统属性，异常只记日志，保持宿主流程不崩
                        runCatching {
                            val file = firstArg().get<File>() ?: return@after
                            val list = result<java.util.ArrayList<String>>() ?: return@after

                            if (file.exists() && file.name.contains("downgrade")) {
                                list.removeIf { it.contains("forbid_ota_local_update") }
                                list.removeIf { it.contains("ota_root_or_debug") }
                            } else {
                                list.indexOfFirst { it.contains("forbid_ota_local_update") }
                                    .takeIf { it != -1 }
                                    ?.let { list[it] = "forbid_ota_local_update=false" }
                                list.indexOfFirst { it.contains("ota_root_or_debug") }
                                    .takeIf { it != -1 }
                                    ?.let { list[it] = "ota_root_or_debug=false" }
                                list.removeIf { it.contains("from_version") }
                            }
                            SystemProperties.set("sys.ota.grant_ota_local_update", "true")
                        }.onFailure {
                            YLog.error("RemoveOTALocalUpdateVerity: ABUpdateUtils after failed", it)
                        }
                    }
                } ?: YLog.error("RemoveOTALocalUpdateVerity: ABUpdateUtils method not found")
            }
        }
    }

    /**
     * 改写 LocalPcakgeInfoUtil 包信息校验列表的 hooker。
     *
     * 拦截接收 (Context, String) 且返回 List/ArrayList 的方法，在其返回的列表中
     * 按文件路径是否含 downgrade 做降级包/普通包两种改写，并设置本地升级放行属性。
     */
    class HookLocalPcakgeInfoUtil(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

        /**
         * 定位 LocalPcakgeInfoUtil 类，按 (Context, String) 参数与 List 返回值匹配方法，
         * 挂 after 回调；解析失败时记录日志并跳过。
         */
        override fun onHook() {
            //Source LocalPcakgeInfoUtil
            val localPcakgeInfoUtil = dexKitBridge.findClass {
                matcher {
                    methods {
                        add { returnType(classOf<Boolean>()) }
                        add {
                            paramTypes(classOf<String>())
                            returnType(classOf<String>())
                        }
                        add {
                            paramCount(4)
                            returnType(classOf<Int>())
                        }
                    }
                    usingStrings("LocalPcakgeInfoUtil")
                }
            }.apply {
                checkDataList("RemoveOTALocalUpdateVerity find LocalPcakgeInfoUtil")
            }.singleOrNull() ?: return

            localPcakgeInfoUtil.name.toClass().resolve().apply {
                firstMethodOrNull {
//                    parameters(Context::class, String::class)
                    parameters { it.contains(classOf<Context>()) && it.contains(classOf<String>()) }
                    parameterCount(2)
                    returnType { it == classOf<List<*>>() || it == classOf<ArrayList<*>>() }
                }?.hook {
                    after {
                        // 只改写返回列表与系统属性，异常只记日志，保持宿主流程不崩
                        runCatching {
                            // 参数里可能没有 String，索引为 -1 时直接跳过，避免取参抛错
                            val stringIndex = args.indexOfFirst { it is String }
                            if (stringIndex < 0) return@after
                            val filePath = arg(stringIndex).get<String>() ?: ""
                            val list = result<java.util.ArrayList<String>>() ?: return@after

                            if (filePath.contains("downgrade")) {
                                list.removeIf { it.contains("forbid_ota_local_update") }
                                list.removeIf { it.contains("ota_root_or_debug") }
                            } else {
                                list.indexOfFirst { it.contains("forbid_ota_local_update") }
                                    .takeIf { it != -1 }
                                    ?.let { list[it] = "forbid_ota_local_update=false" }
                                list.indexOfFirst { it.contains("ota_root_or_debug") }
                                    .takeIf { it != -1 }
                                    ?.let { list[it] = "ota_root_or_debug=false" }
                                list.removeIf { it.contains("from_version") }
                            }
                            SystemProperties.set("sys.ota.grant_ota_local_update", "true")
                        }.onFailure {
                            YLog.error("RemoveOTALocalUpdateVerity: LocalPcakgeInfoUtil after failed", it)
                        }
                    }
                } ?: YLog.error("RemoveOTALocalUpdateVerity: LocalPcakgeInfoUtil method not found")
            }
        }
    }

    /**
     * 在 ABUpdateManager 提交更新 payload 前放行本地升级的 hooker。
     *
     * 通过字段/方法特征定位 ABUpdateManager，拦截带 SWITCH_SLOT_ON_REBOOT 字符串的
     * applyPayload 重载，在 before 回调里对 headers 副本做过滤并设置放行属性。
     */
    class HookPayloadProperties(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

        /**
         * 定位 ABUpdateManager 类与其 4~5 参的 void 方法，再按参数个数与字符串匹配
         * 到具体重载后挂 before 回调；失败只记日志，不影响宿主更新流程。
         */
        override fun onHook() {
            //Source ABUpdateManager
            val abUpdateManager = dexKitBridge.findClass {
                matcher {
                    fields {
//                        addForType(Context::class.java)
                        addForType("android.os.UpdateEngine")
//                        addForType("android.os.UpdateEngineCallback")
                        addForType(classOf<PowerManager.WakeLock>())

                    }
                    methods {
                        add { paramCount(0); returnType(classOf<Int>()) }
//                        add { paramCount(0);returnType(Float::class.java) }
                        add { paramCount(0); returnType(Void.TYPE) }
                        add {
//                            paramTypes(
//                                String::class.java, Long::class.java,
//                                Long::class.java, ArrayClass(String::class)
//                            )
                            paramCount(4..5)
                            returnType(Void.TYPE)
                            usingStrings("SWITCH_SLOT_ON_REBOOT")
                        }
                    }
                    usingStrings("ABUpdateManager", "payload_properties")
                }
            }.apply {
                checkDataList("RemoveOTALocalUpdateVerity Properties")
            }

            val applyPayload = abUpdateManager.findMethod {
                matcher {
                    paramCount(4..5)
                    returnType(Void.TYPE)
                    usingStrings("SWITCH_SLOT_ON_REBOOT")
                }
            }.apply {
                checkDataList("RemoveOTALocalUpdateVerity Properties applyPayload")
            }.singleOrNull() ?: return

            applyPayload.className.toClass().resolve().apply {
                firstMethodOrNull {
                    name = applyPayload.name
                    parameterCount = applyPayload.paramCount
                    returnType = Void.TYPE
                }?.hook {
                    before {
                        runCatching {
                            // headers 是数组参数，这里的过滤只作用在 toMutableList() 副本上、
                            // 不会回写原数组；本地升级的放行依赖下方系统属性
                            val headers = lastArg().get<Array<String>>() ?: emptyArray()
                            headers.toMutableList().apply {
                                removeIf { it.contains("forbid_ota_local_update") }
                                removeIf { it.contains("ota_root_or_debug") }
//                                removeIf { it.contains("oplus_update_engine_verify_disable") }
                            }
                            SystemProperties.set("sys.ota.grant_ota_local_update", "true")
                        }.onFailure {
                            YLog.error("RemoveOTALocalUpdateVerity: applyPayload before failed", it)
                        }
                    }
                } ?: YLog.error("RemoveOTALocalUpdateVerity: applyPayload method not found")
            }
        }
    }
}