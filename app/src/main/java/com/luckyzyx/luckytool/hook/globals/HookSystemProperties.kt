package com.luckyzyx.luckytool.hook.globals

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.hookAll
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog

/**
 * 覆写宿主系统属性读取结果的 hooker，运行在加载本 hooker 的各宿主进程。
 * 拦截 SystemProperties 的 get / getBoolean / getInt / getLong，返回 [props] 中配置的值；
 * 未配置的属性键不写 result，保持宿主原实现。
 * @param props 系统属性名到覆写值（布尔/字符串/整数）的映射
 */
class HookSystemProperties(private val props: Map<String, Any>) : YukiBaseHooker() {

    /**
     * 依次处理 Android 原生 SystemProperties 与 ColorOS 包装类：两个类都按属性读取方法安装 hook，
     * 包装类在部分宿主上不存在，缺失时记录日志并跳过，不影响原生类的拦截。
     */
    override fun onHook() {
        if (props.isEmpty()) return
        //Source SystemProperties
        arrayOf(
            "android.os.SystemProperties",
            "com.oplus.wrapper.os.SystemProperties"
        ).forEach { className ->
            className.toClassOrNull()?.resolve()?.apply {
                //get 有多个重载（String/String 默认值等），全部拦截后按属性名覆写
                method { name = "get"; returnType = String::class }.hookAll {
                    before {
                        val key = firstArg().get<String>()
                        //空键或未配置的键不写 result，直接走宿主原实现
                        if (key.isNullOrBlank()) return@before
                        when (val value = props[key]) {
                            null -> return@before
                            is Boolean -> result = value.toString()
                            is String -> result = value
                            is Int -> result = value
                        }
                    }
                }
                firstMethod { name = "getBoolean"; returnType = Boolean::class }.hook {
                    before {
                        val key = firstArg().get<String>()
                        if (key.isNullOrBlank()) return@before
                        //配置值可能是字符串或布尔，统一转换成宿主 getBoolean 能识别的结果
                        when (val value = props[key]) {
                            null -> return@before
                            "1" -> result = true
                            "0" -> result = false
                            "true" -> result = true
                            "false" -> result = false
                            is Boolean -> result = value
                        }
                    }
                }
                firstMethod { name = "getInt"; returnType = Int::class }.hook {
                    before {
                        val key = firstArg().get<String>()
                        if (key.isNullOrBlank()) return@before
                        //只覆写整数或长整数类型的配置值，字符串/布尔配置保留宿主原结果
                        when (val value = props[key]) {
                            null -> return@before
                            is Long -> result = value.toInt()
                            is Int -> result = value
                        }
                    }
                }
                firstMethod { name = "getLong"; returnType = Long::class }.hook {
                    before {
                        val key = firstArg().get<String>()
                        if (key.isNullOrBlank()) return@before
                        //整数配置自动提升为 Long，其余类型保留宿主原结果
                        when (val value = props[key]) {
                            null -> return@before
                            is Int -> result = value.toLong()
                            is Long -> result = value
                        }
                    }
                }
            } ?: YLog.debug("HookSystemProperties -> $className not found, skip")
        }
    }
}