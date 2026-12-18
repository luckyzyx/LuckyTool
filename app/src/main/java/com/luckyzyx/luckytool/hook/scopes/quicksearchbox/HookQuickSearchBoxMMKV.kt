package com.luckyzyx.luckytool.hook.scopes.quicksearchbox

import android.util.ArrayMap
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import com.luckyzyx.luckytool.utils.ModulePrefs
import org.luckypray.dexkit.DexKitBridge

/**
 * 全局搜索的 MMKV 读取覆写入口。
 * 按用户开关构造需要覆盖的键值表，再交给内部 hooker 对 MMKVManager 的读取方法生效。
 * @property dexKitBridge DexKit 检索桥，仅在 onHook 执行期间可用（由宿主在桥的 use 块内驱动本 hooker）。
 */
class HookQuickSearchBoxMMKV(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

    /**
     * 读取“移除未安装应用建议”开关；开启时把 new_suggest_app_card 覆写为 false，再加载 MMKV 管理 hooker。
     */
    override fun onHook() {
        // 键值表只存放需要强制改写的配置项，未列出的键继续走宿主原读取逻辑
        val map = ArrayMap<String, Any>().apply {
            if (
                preferences(ModulePrefs)
                    .getBoolean("remove_searchbox_uninstalled_app_suggestions", false)
            ) {
                put("new_suggest_app_card", false)
            }
        }
        loadHooker(HookMMKVManager(dexKitBridge, map))
    }

    /**
     * MMKV 读取覆写器：在宿主 quicksearchbox 进程内拦截 MMKVManager 的字符串 / 布尔读取，命中覆写表时跳过原实现直接返回覆盖值。
     * @property dexKitBridge 与父 hooker 共享的 DexKit 检索桥，仅在 onHook 执行期间有效。
     * @property map 需要覆盖的键值表，键为配置名，值为 Boolean / String / Int。
     */
    class HookMMKVManager(val dexKitBridge: DexKitBridge, val map: ArrayMap<String, Any>)  : YukiBaseHooker() {

        /**
         * 定位 MMKVManager，分别拦截 getString(String, String) 与 getBoolean(String, Boolean)，命中覆写表时改写返回值。
         */
        override fun onHook() {
            //Source MMKVManager
            dexKitBridge.findClass {
                matcher {
                    className("com.heytap.quicksearchbox.common.manager.MMKVManager")
                }
            }.apply {
                checkDataList("HookMMKV find clazz")
                findMethod {
                    matcher {
                    paramTypes(classOf<String>(), classOf<String>())
                        returnType(classOf<String>())
                        usingStrings("getString")
                    }
                }.apply {
                    checkDataList("HookMMKV find getString")
                    // 方法搜索结果为空时跳过该读取项，保留宿主原行为
                    val method = singleOrNull() ?: return@apply
                    method.className.toClass().resolve().apply {
                        firstMethod {
                            name = method.methodName
                            parameters(String::class, String::class)
                            returnType = String::class
                        }.hook {
                            before {
                                val key = firstArg().get<String>()
                                if (key.isNullOrBlank()) return@before
                                // 未命中覆写表时放行原实现；命中则按值类型转换后直接返回
                                when (val value = map[key]) {
                                    null -> return@before
                                    is Boolean -> result = value.toString()
                                    is String -> result = value
                                    is Int -> result = value
                                }
                            }
                        }
                    }
                }
                findMethod {
                    matcher {
                    paramTypes(classOf<String>(), classOf<Boolean>())
                        returnType(classOf<Boolean>())
                        usingStrings("getBoolean")
                    }
                }.apply {
                    checkDataList("HookMMKV find getBoolean")
                    // 方法搜索结果为空时跳过该读取项，保留宿主原行为
                    val method = singleOrNull() ?: return@apply
                    method.className.toClass().resolve().apply {
                        firstMethod {
                            name = method.methodName
                            parameters(String::class, Boolean::class)
                            returnType = Boolean::class
                        }.hook {
                            before {
                                val key = firstArg().get<String>()
                                if (key.isNullOrBlank()) return@before
                                // 兼容字符串形式保存的布尔值；未命中覆写表时放行原实现
                                when (val value = map[key]) {
                                    null -> return@before
                                    "1" -> result = true
                                    "0" -> result = false
                                    "true" -> result = true
                                    "false" -> result = false
                                    is Boolean -> result = value
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}