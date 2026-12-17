package com.luckyzyx.luckytool.hook.globals

import android.content.ContentResolver
import android.database.Cursor
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.condition.type.VagueType
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import org.luckypray.dexkit.DexKitBridge

/**
 * 拦截宿主应用特性读取入口（isFeatureSupport / getBoolean / getString / getInt），
 * 用 onHook 时传入的 features 表覆写对应特性键的返回值；未配置的键保持宿主原行为。
 * 宿主类与方法名随版本混淆，统一在 onHook 内用 DexKit 定位后再挂接：
 * 每次查询结果先用 checkDataList 记录日志，再取唯一命中项，定位失败时跳过该 hook。
 * @property dexKitBridge 仅在 onHook 内有效的 DexKit 桥
 * @property features 特性名到覆写值（布尔/字符串/整数）的映射
 */
class HookAppFeatureProvider(
    val dexKitBridge: DexKitBridge, private val features: Map<String, Any>
) : YukiBaseHooker() {

    /** isFeatureSupport 两个重载是否已定位并安装 hook，供排查定位失败时查看 */
    private var isFeatureSupport = false

    /** getBoolean 是否已定位并安装 hook，供排查定位失败时查看 */
    private var isGetBoolean = false

    /** getString 是否已定位并安装 hook，供排查定位失败时查看 */
    private var isGetString = false

    /** getInt 是否已定位并安装 hook，供排查定位失败时查看 */
    private var isGetInt = false

    /**
     * 先按字符串锚点定位宿主特性读取类，再在类内按参数签名逐个查找读取方法并安装拦截。
     * features 为空时没有需要覆写的值，直接返回。
     */
    override fun onHook() {
        if (features.isEmpty()) return

        //Source AppFeatureProviderUtils
        dexKitBridge.findClass {
            matcher {
//                addFieldForType(Uri::class.java)
//                addMethod { paramTypes(ContentResolverClass, null, String::class.java) }
                addMethod { paramTypes(classOf<ContentResolver>(), null) }
                addMethod {
                    usingStrings("featurename")
                    returnType(classOf<Cursor>())
                }
                usingStrings(
//                    "AppFeatureProviderUtils",
                    "content://com.oplus.customize.coreapp.configmanager.configprovider.AppFeatureProvider"
                )
            }
        }.apply {
            checkDataList("AppFeatureProviderUtils [$packageName]")
            findMethod {
                matcher {
//                    name("isFeatureSupport")
                    paramTypes(classOf<ContentResolver>(), classOf<String>())
                    returnType(classOf<Boolean>())
                }
            }.checkDataList("AppFeatureProviderUtils [$packageName] isFeatureSupport(2)").apply {
                if (!isFeatureSupport) isFeatureSupport = singleOrNull() != null
                singleOrNull()?.let { data ->
                    //方法名取自 DexKit 定位结果，避免在 firstMethod 条件里直接解包列表
                    val methodName = data.methodName
                    data.className.toClass().resolve().apply {
                        firstMethod {
                            name = methodName
                            parameters(ContentResolver::class, String::class)
                            returnType = Boolean::class
                        }.hook {
                            before {
                                val key = lastArg().get<String>()
                                //空键不写 result；键命中且配置值为布尔时直接覆盖宿主返回值
                                if (key.isNullOrBlank()) return@before
                                val value = features[key]
                                if (value != null && value is Boolean) result = value
                            }
                        }
                    }
                }
            }
            findMethod {
                matcher {
//                    name("isFeatureSupport")
                    paramTypes(classOf<ContentResolver>(), null, classOf<String>())
                    returnType(classOf<Boolean>())
                }
            }.checkDataList("AppFeatureProviderUtils [$packageName] isFeatureSupport(3)").apply {
                if (!isFeatureSupport) isFeatureSupport = singleOrNull() != null
                singleOrNull()?.let { data ->
                    val methodName = data.methodName
                    data.className.toClass().resolve().apply {
                        firstMethod {
                            name = methodName
                            parameters(ContentResolver::class, VagueType, String::class)
                            returnType = Boolean::class
                        }.hook {
                            before {
                                val key = lastArg().get<String>()
                                //空键不写 result；键命中且配置值为布尔时直接覆盖宿主返回值
                                if (key.isNullOrBlank()) return@before
                                val value = features[key]
                                if (value != null && value is Boolean) result = value
                            }
                        }
                    }
                }
            }
            if (!isFeatureSupport) {
                YLog.debug("AppFeatureProviderUtils [$packageName] -> isFeatureSupport is null")
            }

            findMethod {
                matcher {
//                    name("getBoolean")
                    paramTypes(classOf<ContentResolver>(), classOf<String>(), classOf<Boolean>())
                    returnType(classOf<Boolean>())
                }
            }.checkDataList("AppFeatureProviderUtils [$packageName] getBoolean").apply {
                isGetBoolean = singleOrNull() != null
                singleOrNull()?.let { data ->
                    val methodName = data.methodName
                    data.className.toClass().resolve().apply {
                        firstMethod {
                            name = methodName
                            parameters(
                                ContentResolver::class,
                                String::class,
                                Boolean::class
                            )
                            returnType = Boolean::class
                        }.hook {
                            before {
                                val key = arg(1).get<String>()
                                //空键不写 result；仅覆写配置为布尔值的键，其余保留宿主默认值
                                if (key.isNullOrBlank()) return@before
                                val value = features[key]
                                if (value != null && value is Boolean) result = value
                            }
                        }
                    }
                }
            }

            findMethod {
                matcher {
//                    name("getString")
                    paramTypes(classOf<ContentResolver>(), classOf<String>(), classOf<String>())
                    returnType(classOf<String>())
                }
            }.checkDataList("AppFeatureProviderUtils [$packageName] getString").apply {
                isGetString = singleOrNull() != null
                singleOrNull()?.let { data ->
                    val methodName = data.methodName
                    data.className.toClass().resolve().apply {
                        firstMethod {
                            name = methodName
                            parameters(
                                ContentResolver::class,
                                String::class,
                                String::class
                            )
                            returnType = String::class
                        }.hook {
                            before {
                                val key = arg(1).get<String>()
                                //空键不写 result；仅覆写配置为字符串的键，其余保留宿主默认值
                                if (key.isNullOrBlank()) return@before
                                val value = features[key]
                                if (value != null && value is String) result = value
                            }
                        }
                    }
                }
            }

            findMethod {
                matcher {
//                    name("getInt")
                    paramTypes(classOf<ContentResolver>(), classOf<String>(), classOf<Int>())
                    returnType(classOf<Int>())
                }
            }.checkDataList("AppFeatureProviderUtils [$packageName] getInt").apply {
                isGetInt = singleOrNull() != null
                singleOrNull()?.let { data ->
                    val methodName = data.methodName
                    data.className.toClass().resolve().apply {
                        firstMethod {
                            name = methodName
                            parameters(
                                ContentResolver::class,
                                String::class,
                                Int::class
                            )
                            returnType = Int::class
                        }.hook {
                            before {
                                val key = arg(1).get<String>()
                                //空键不写 result；仅覆写配置为整数的键，其余保留宿主默认值
                                if (key.isNullOrBlank()) return@before
                                val value = features[key]
                                if (value != null && value is Int) result = value
                            }
                        }
                    }
                }
            }
        }
    }
}