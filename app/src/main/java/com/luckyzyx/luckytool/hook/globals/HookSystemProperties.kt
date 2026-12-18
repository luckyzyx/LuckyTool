package com.luckyzyx.luckytool.hook.globals

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.resolver.FieldResolver
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.hookAll
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import java.util.concurrent.ConcurrentHashMap

/**
 * 覆写宿主系统属性读取结果的 hooker，运行在加载本 hooker 的各宿主进程。
 * 直接拦截 android.os.SystemProperties 的静态读取方法（ColorOS 包装类最终也转发到这些方法），
 * 同时拦截会绕过静态入口的 SystemProperties.Handle 读取；返回 [props] 中配置的值，未配置的属性键保持宿主原实现。
 * @param props 系统属性名到覆写值（布尔/字符串/整数）的映射
 */
class HookSystemProperties(private val props: Map<String, Any>) : YukiBaseHooker() {

    /**
     * 定位 Android 原生 SystemProperties 的静态读取方法并安装 hook；
     * 若宿主提供 Handle 读取路径，再通过 find 建立长句柄与属性名的对应关系并拦截 Handle 的读取方法。
     */
    override fun onHook() {
        if (props.isEmpty()) return

        val systemProperties = "android.os.SystemProperties".toClassOrNull()?.resolve()
        if (systemProperties == null) {
            YLog.debug("HookSystemProperties -> android.os.SystemProperties not found, skip")
            return
        }

        //Source SystemProperties：静态方法直接读取原生属性，包装类最终转发到这些方法，只拦截这一处
        systemProperties.apply {
            //get 有多个重载（String/String 默认值等），全部拦截后按属性名覆写
            method { name = "get"; returnType = String::class }.hookAll {
                before {
                    val key = firstArg().get<String>()
                    //空键或未配置的键不写 result，直接走宿主原实现
                    if (key.isNullOrBlank()) return@before
                    stringValue(props[key])?.let { result = it }
                }
            }
            firstMethod { name = "getBoolean"; returnType = Boolean::class }.hook {
                before {
                    val key = firstArg().get<String>()
                    if (key.isNullOrBlank()) return@before
                    booleanValue(props[key])?.let { result = it }
                }
            }
            firstMethod { name = "getInt"; returnType = Int::class }.hook {
                before {
                    val key = firstArg().get<String>()
                    if (key.isNullOrBlank()) return@before
                    intValue(props[key])?.let { result = it }
                }
            }
            firstMethod { name = "getLong"; returnType = Long::class }.hook {
                before {
                    val key = firstArg().get<String>()
                    if (key.isNullOrBlank()) return@before
                    longValue(props[key])?.let { result = it }
                }
            }
        }

        hookHandle(systemProperties)
    }

    /**
     * 拦截 SystemProperties.Handle 的读取：Handle 直接调用 native 长句柄方法，会绕过静态方法上的 hook。
     * 先拦截 SystemProperties.find(String) 记录返回句柄的 native 句柄值到属性名的映射，
     * 再在 Handle.get/getBoolean/getInt/getLong 的 before 中按映射覆写；未映射或未配置的句柄走原实现。
     */
    private fun hookHandle(systemProperties: com.highcapable.kavaref.KavaRef.MemberScope<Any>) {
        val handleClass = "android.os.SystemProperties\$Handle".toClassOrNull()?.resolve() ?: run {
            YLog.debug("HookSystemProperties -> android.os.SystemProperties\$Handle not found, skip")
            return
        }
        val handleField = handleClass.firstFieldOrNull { name = "mNativeHandle" } ?: run {
            YLog.debug("HookSystemProperties -> SystemProperties.Handle.mNativeHandle not found, skip")
            return
        }
        //同一属性名对应的 native 句柄在进程内稳定，按句柄值记录属性名供 Handle 读取时命中
        val handleNames = ConcurrentHashMap<Long, String>()

        val findMethod = systemProperties.firstMethodOrNull {
            name = "find"
            parameters(String::class)
        }
        if (findMethod == null) {
            YLog.debug("HookSystemProperties -> SystemProperties.find not found, skip Handle hook")
            return
        }
        findMethod.hook {
            after {
                val key = firstArg().get<String>() ?: return@after
                if (!props.containsKey(key)) return@after
                val handle = result<Any?>() ?: return@after
                val nativeHandle = readNativeHandle(handleField, handle) ?: return@after
                handleNames[nativeHandle] = key
            }
        }

        handleClass.firstMethodOrNull { name = "get"; returnType = String::class }?.hook {
            before {
                val key = handleKey(instance, handleField, handleNames) ?: return@before
                stringValue(props[key])?.let { result = it }
            }
        }
        handleClass.firstMethodOrNull { name = "getBoolean"; returnType = Boolean::class }?.hook {
            before {
                val key = handleKey(instance, handleField, handleNames) ?: return@before
                booleanValue(props[key])?.let { result = it }
            }
        }
        handleClass.firstMethodOrNull { name = "getInt"; returnType = Int::class }?.hook {
            before {
                val key = handleKey(instance, handleField, handleNames) ?: return@before
                intValue(props[key])?.let { result = it }
            }
        }
        handleClass.firstMethodOrNull { name = "getLong"; returnType = Long::class }?.hook {
            before {
                val key = handleKey(instance, handleField, handleNames) ?: return@before
                longValue(props[key])?.let { result = it }
            }
        }
    }

    /** 读取 Handle 实例里的 native 句柄值，字段读取失败时返回 null 让调用方跳过覆写。 */
    private fun readNativeHandle(field: FieldResolver<Any>, handle: Any): Long? =
        runCatching { field.copy().of(handle).get<Long>() }.getOrNull()

    /** 根据 Handle 实例的 native 句柄值查找对应的属性名，未记录时返回 null。 */
    private fun handleKey(instance: Any?, field: FieldResolver<Any>, names: Map<Long, String>): String? {
        if (instance == null) return null
        val nativeHandle = readNativeHandle(field, instance) ?: return null
        return names[nativeHandle]
    }

    /** 把配置值转换成 get 返回的字符串形式；不支持的类型返回 null，保留宿主原结果。 */
    private fun stringValue(value: Any?): String? = when (value) {
        is Boolean -> value.toString()
        is String -> value
        is Int -> value.toString()
        else -> null
    }

    /** 把配置值转换成 getBoolean 可用的布尔值；无法识别的取值返回 null。 */
    private fun booleanValue(value: Any?): Boolean? = when (value) {
        "1", "true" -> true
        "0", "false" -> false
        is Boolean -> value
        else -> null
    }

    /** 把整数配置值转换为 Int；字符串、布尔或其它类型返回 null，保留宿主原结果。 */
    private fun intValue(value: Any?): Int? = when (value) {
        is Int -> value
        is Long -> value.toInt()
        else -> null
    }

    /** 把整数配置值提升为 Long；非整数类型返回 null，保留宿主原结果。 */
    private fun longValue(value: Any?): Long? = when (value) {
        is Int -> value.toLong()
        is Long -> value
        else -> null
    }
}