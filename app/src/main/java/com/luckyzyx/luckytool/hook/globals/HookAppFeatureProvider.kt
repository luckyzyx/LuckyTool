package com.luckyzyx.luckytool.hook.globals

import android.content.ContentResolver
import android.database.Cursor
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.condition.type.VagueType
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import org.luckypray.dexkit.DexKitBridge
import org.luckypray.dexkit.result.ClassDataList

/**
 * 拦截宿主应用特性读取的底层实现，用 onHook 时传入的 features 表覆写对应特性键的返回值；
 * 未配置的键或配置值类型与请求类型不一致时保持宿主原行为。
 *
 * 新版本把 isFeatureSupport / getBoolean / getString / getInt 都收敛到
 * getStringForFeature(ContentResolver, FeatureID, String name, String type)，
 * 旧版本收敛到 getStringForFeature(ContentResolver, String name, String type)，
 * 两者都从 provider 返回的 parameters 列按 type:value 解析取值，因此直接拦截这两个底层方法即可覆盖各读取入口。
 * 旧版本 isFeatureSupport(ContentResolver, String) 只判断游标是否有行、不经过底层读取，需要单独拦截。
 *
 * 宿主类与方法名随版本混淆，统一在 onHook 内用 DexKit 按 URI 与特征方法定位；
 * DexKit 桥只在 onHook 内有效，运行期回调只使用已解析的方法句柄。
 * @property dexKitBridge 仅在 onHook 内有效的 DexKit 桥
 * @property features 特性名到覆写值（布尔/字符串/整数）的映射
 */
class HookAppFeatureProvider(
    val dexKitBridge: DexKitBridge, private val features: Map<String, Any>
) : YukiBaseHooker() {

    companion object {
        /** 宿主特性参数列的列名，作为底层读取方法的定位锚点 */
        private const val PARAMETERS_COLUMN = "parameters"
    }

    /**
     * 先按 URI 与特征方法定位宿主特性读取类，再直接拦截其底层读取实现。
     * features 为空时没有需要覆写的值，直接返回。
     */
    override fun onHook() {
        if (features.isEmpty()) return

        //Source AppFeatureProviderUtils
        dexKitBridge.findClass {
            matcher {
                addMethod { paramTypes(classOf<ContentResolver>(), null) }
                addMethod {
                    usingStrings("featurename")
                    returnType(classOf<Cursor>())
                }
                usingStrings(
                    "content://com.oplus.customize.coreapp.configmanager.configprovider.AppFeatureProvider"
                )
            }
        }.apply {
            checkDataList("AppFeatureProviderUtils [$packageName]")
            //新版底层读取：参数多一个 FeatureID 枚举，排在 key 之前
            val hookedNew = hookStringForFeature4()
            //旧版底层读取：key 直接作为第二个参数
            val hookedOld = hookStringForFeature3()
            hookLegacyIsFeatureSupport()
            if (!hookedNew && !hookedOld) {
                YLog.debug("AppFeatureProviderUtils [$packageName] -> getStringForFeature not found")
            }
        }
    }

    /**
     * 拦截新版 getStringForFeature(ContentResolver, FeatureID, String, String)。
     * 命中特性配置且配置值类型与请求的 type 标记一致时直接返回配置值的字符串形式，否则走原实现。
     * @return 是否定位并安装了 hook
     */
    private fun ClassDataList.hookStringForFeature4(): Boolean {
        val methods = findMethod {
            matcher {
                paramTypes(classOf<ContentResolver>(), null, classOf<String>(), classOf<String>())
                returnType(classOf<String>())
                usingStrings(PARAMETERS_COLUMN)
            }
        }
        methods.distinctBy { it.className to it.methodName }.forEach { data ->
            val methodName = data.methodName
            data.className.toClass().resolve().apply {
                firstMethod {
                    name = methodName
                    parameters(ContentResolver::class, VagueType, String::class, String::class)
                    returnType = String::class
                }.intercept {
                    val key = arg(2) as? String
                    if (!canOverride(key, arg(3) as? String)) return@intercept proceed()
                    features[key].toString()
                }
            }
        }
        return methods.isNotEmpty()
    }

    /**
     * 拦截旧版 getStringForFeature(ContentResolver, String, String)。
     * 命中特性配置且配置值类型与请求的 type 标记一致时直接返回配置值的字符串形式，否则走原实现。
     * @return 是否定位并安装了 hook
     */
    private fun ClassDataList.hookStringForFeature3(): Boolean {
        val methods = findMethod {
            matcher {
                paramTypes(classOf<ContentResolver>(), classOf<String>(), classOf<String>())
                returnType(classOf<String>())
                usingStrings(PARAMETERS_COLUMN)
            }
        }
        methods.distinctBy { it.className to it.methodName }.forEach { data ->
            val methodName = data.methodName
            data.className.toClass().resolve().apply {
                firstMethod {
                    name = methodName
                    parameters(ContentResolver::class, String::class, String::class)
                    returnType = String::class
                }.intercept {
                    val key = arg(1) as? String
                    if (!canOverride(key, arg(2) as? String)) return@intercept proceed()
                    features[key].toString()
                }
            }
        }
        return methods.isNotEmpty()
    }

    /**
     * 拦截 isFeatureSupport 的两个重载：
     * - isFeatureSupport(ContentResolver, String) -> Boolean，key 在第二个参数；
     * - isFeatureSupport(ContentResolver, FeatureID, String) -> Boolean，key 在第三个参数。
     * 这两个方法只判断游标是否有行、不经过 getStringForFeature；命中布尔特性配置时直接覆盖返回值，否则走原实现。
     */
    private fun ClassDataList.hookLegacyIsFeatureSupport() {
        //旧版两参重载：key 直接作为第二个参数
        findMethod {
            matcher {
                paramTypes(classOf<ContentResolver>(), classOf<String>())
                returnType(classOf<Boolean>())
            }
        }.distinctBy { it.className to it.methodName }.forEach { data ->
            val methodName = data.methodName
            data.className.toClass().resolve().apply {
                firstMethod {
                    name = methodName
                    parameters(ContentResolver::class, String::class)
                    returnType = Boolean::class
                }.intercept {
                    val key = arg(1) as? String
                    val value = if (key.isNullOrBlank()) null else features[key]
                    value as? Boolean ?: proceed()
                }
            }
        }
        //新版三参重载：参数多一个 FeatureID 枚举，key 在第三个参数
        findMethod {
            matcher {
                paramTypes(classOf<ContentResolver>(), null, classOf<String>())
                returnType(classOf<Boolean>())
            }
        }.distinctBy { it.className to it.methodName }.forEach { data ->
            val methodName = data.methodName
            data.className.toClass().resolve().apply {
                firstMethod {
                    name = methodName
                    parameters(ContentResolver::class, VagueType, String::class)
                    returnType = Boolean::class
                }.intercept {
                    val key = arg(2) as? String
                    val value = if (key.isNullOrBlank()) null else features[key]
                    value as? Boolean ?: proceed()
                }
            }
        }
    }

    /**
     * 判断特性配置能否按宿主请求的类型标记覆写。
     * 只有配置值类型与 type 标记一致时才允许覆写，避免把布尔值当成字符串返回；
     * type 标记来自宿主 getStringForFeature 的 type 参数（如 boolean、int、String）。
     * @param key 宿主请求的特性键
     * @param type 宿主请求的类型标记
     * @return 配置存在且类型与标记匹配时为 true
     */
    private fun canOverride(key: String?, type: String?): Boolean {
        return !(key.isNullOrBlank() || type.isNullOrBlank()) && when (features[key]) {
            is Boolean -> type.equals("boolean", ignoreCase = true)
            is Int -> type.equals("int", ignoreCase = true)
            is String -> type.equals("string", ignoreCase = true)
            else -> false
        }
    }
}