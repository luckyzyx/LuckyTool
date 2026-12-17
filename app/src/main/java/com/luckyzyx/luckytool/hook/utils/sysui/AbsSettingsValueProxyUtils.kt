package com.luckyzyx.luckytool.hook.utils.sysui

import android.content.Context
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.toClass

/**
 * SystemUI 全局设置代理 `AbsSettingsValueProxy` 的反射读取工具。
 *
 * 按设置命名空间（Global/Secure/System）与值类型选择同名重载并读取配置值；
 * 宿主方法缺失时会抛出解析异常，调用方需结合版本使用，读取结果为空时回落默认值。
 * @property classLoader SystemUI 进程的类加载器，用于解析设置代理类
 */
@Suppress("unused")
class AbsSettingsValueProxyUtils(val classLoader: ClassLoader?) {

    /** 解析得到的宿主设置代理类，所有 getter 都从该类定位。 */
    val clazz =
        "com.oplusos.systemui.common.settingsvalue.AbsSettingsValueProxy".toClass(classLoader)

    /** 读取 Settings.Global 中的整型值，缺失或返回空时回落 defValue。 */
    fun getGlobalIntValue(context: Context, key: String, defValue: Int): Int {
        return clazz.resolve().firstMethod {
            name = "getGlobalIntValue"
            parameters(Context::class, String::class, Int::class)
            returnType = Int::class
        }.invoke<Int>(context, key, defValue) ?: defValue
    }

    /** 读取当前用户的 Settings.Secure 整型值，缺失或返回空时回落 defValue。 */
    fun getSecureIntValue(context: Context, key: String, defValue: Int): Int {
        return clazz.resolve().firstMethod {
            name = "getSecureIntValue"
            parameters(Context::class, String::class, Int::class)
            returnType = Int::class
        }.invoke<Int>(context, key, defValue) ?: defValue
    }

    /** 读取指定用户（userId）的 Settings.Secure 整型值，缺失或返回空时回落 defValue。 */
    fun getSecureIntValue(context: Context, key: String, defValue: Int, userId: Int): Int {
        return clazz.resolve().firstMethod {
            name = "getSecureIntValue"
            parameters(Context::class, String::class, Int::class)
            returnType = Int::class
        }.invoke<Int>(context, key, defValue, userId) ?: defValue
    }

    /** 读取当前用户的 Settings.Secure 字符串值，缺失或返回空时回落空字符串。 */
    fun getSecureStringValue(context: Context, key: String): String {
        return clazz.resolve().firstMethod {
            name = "getSecureStringValue"
            parameters(Context::class, String::class)
            returnType = String::class
        }.invoke<String>(context, key) ?: ""
    }

    /** 读取指定用户（userId）的 Settings.Secure 字符串值，缺失或返回空时回落空字符串。 */
    fun getSecureStringValue(context: Context, key: String, userId: Int): String {
        return clazz.resolve().firstMethod {
            name = "getSecureStringValue"
            parameters(Context::class, String::class, Int::class)
            returnType = String::class
        }.invoke<String>(context, key, userId) ?: ""
    }

    /** 读取 Settings.System 中的浮点值，缺失或返回空时回落 defValue。 */
    fun getSystemFloatValue(context: Context, key: String, defValue: Float): Float {
        return clazz.resolve().firstMethod {
            name = "getSystemFloatValue"
            parameters(Context::class, String::class, Float::class)
            returnType = Float::class
        }.invoke<Float>(context, key, defValue) ?: defValue
    }

    /** 读取当前用户的 Settings.System 整型值，缺失或返回空时回落 defValue。 */
    fun getSystemIntValue(context: Context, key: String, defValue: Int): Int {
        return clazz.resolve().firstMethod {
            name = "getSystemIntValue"
            parameters(Context::class, String::class, Int::class)
            returnType = Int::class
        }.invoke<Int>(context, key, defValue) ?: defValue
    }

    /** 读取指定用户（userId）的 Settings.System 整型值，缺失或返回空时回落 defValue。 */
    fun getSystemIntValue(context: Context, key: String, defValue: Int, userId: Int): Int {
        return clazz.resolve().firstMethod {
            name = "getSystemIntValue"
            parameters(Context::class, String::class, Int::class, Int::class)
            returnType = Int::class
        }.invoke<Int>(context, key, defValue, userId) ?: defValue
    }

    /** 读取当前用户的 Settings.System 字符串值，缺失或返回空时回落空字符串。 */
    fun getSystemStringValue(context: Context, key: String): String {
        return clazz.resolve().firstMethod {
            name = "getSystemStringValue"
            parameters(Context::class, String::class)
            returnType = String::class
        }.invoke<String>(context, key) ?: ""
    }

    /** 读取指定用户（userId）的 Settings.System 字符串值，缺失或返回空时回落空字符串。 */
    fun getSystemStringValue(context: Context, key: String, userId: Int): String {
        return clazz.resolve().firstMethod {
            name = "getSystemStringValue"
            parameters(Context::class, String::class, Int::class)
            returnType = String::class
        }.invoke<String>(context, key, userId) ?: ""
    }

}