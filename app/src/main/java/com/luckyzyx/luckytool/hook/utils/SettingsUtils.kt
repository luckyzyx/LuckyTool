package com.luckyzyx.luckytool.hook.utils

import android.content.ContentResolver
import com.highcapable.kavaref.KavaRef.Companion.resolve

/**
 * Settings 类静态读写方法的反射工具：按方法与参数个数调用宿主 Settings.System/Secure/Global
 * 的 *ForUser 重载，供 hook 在指定用户维度读取或写入设置项。
 * 调用方传入目标 Settings 类（[Class]）；方法缺失时抛出异常暴露宿主签名问题。
 */
@Suppress("unused")
object SettingsUtils {

    /** 调用三参 getIntForUser(cr, key, userHandle) 读取指定用户的整数设置，无默认值重载。 */
    fun getIntForUser(type: Class<*>, cr: ContentResolver, key: String, userHandle: Int): Int? {
        return type.resolve().firstMethod {
            name = "getIntForUser"
            parameterCount = 3
        }.invoke<Int>(cr, key, userHandle)
    }

    /** 调用四参 getIntForUser(cr, key, def, userHandle) 读取指定用户的整数设置，读取失败返回 [def]。 */
    fun getIntForUser(
        type: Class<*>, cr: ContentResolver, key: String, def: Int, userHandle: Int
    ): Int? {
        return type.resolve().firstMethod {
            name = "getIntForUser"
            parameterCount = 4
        }.invoke<Int>(cr, key, def, userHandle)
    }

    /** 调用三参 getLongForUser(cr, key, userHandle) 读取指定用户的长整数设置，无默认值重载。 */
    fun getLongForUser(
        type: Class<*>, cr: ContentResolver, key: String, userHandle: Int
    ): Long? {
        return type.resolve().firstMethod {
            name = "getLongForUser"
            parameterCount = 3
        }.invoke<Long>(cr, key, userHandle)
    }

    /** 调用四参 getLongForUser(cr, key, def, userHandle) 读取指定用户的长整数设置，读取失败返回 [def]。 */
    fun getLongForUser(
        type: Class<*>, cr: ContentResolver, key: String, def: Long, userHandle: Int
    ): Long? {
        return type.resolve().firstMethod {
            name = "getLongForUser"
            parameterCount = 4
        }.invoke<Long>(cr, key, def, userHandle)
    }

    /** 调用三参 getFloatForUser(cr, key, userHandle) 读取指定用户的浮点设置，无默认值重载。 */
    fun getFloatForUser(
        type: Class<*>, cr: ContentResolver, key: String, userHandle: Int
    ): Float? {
        return type.resolve().firstMethod {
            name = "getFloatForUser"
            parameterCount = 3
        }.invoke<Float>(cr, key, userHandle)
    }

    /** 调用四参 getFloatForUser(cr, key, def, userHandle) 读取指定用户的浮点设置，读取失败返回 [def]。 */
    fun getFloatForUser(
        type: Class<*>, cr: ContentResolver, key: String, def: Float, userHandle: Int
    ): Float? {
        return type.resolve().firstMethod {
            name = "getFloatForUser"
            parameterCount = 4
        }.invoke<Float>(cr, key, def, userHandle)
    }

    /** 调用三参 getStringForUser(cr, key, userHandle) 读取指定用户的字符串设置，无默认值重载。 */
    fun getStringForUser(
        type: Class<*>, cr: ContentResolver, key: String, userHandle: Int
    ): String? {
        return type.resolve().firstMethod {
            name = "getStringForUser"
            parameterCount = 3
        }.invoke<String>(cr, key, userHandle)
    }

    /** 调用四参 putIntForUser(cr, key, value, userHandle) 写入指定用户的整数设置，返回宿主写入结果。 */
    fun putIntForUser(
        type: Class<*>, cr: ContentResolver, key: String, value: Int, userHandle: Int
    ): Boolean? {
        return type.resolve().firstMethod {
            name = "putIntForUser"
            parameterCount = 4
        }.invoke<Boolean>(cr, key, value, userHandle)
    }

    /** 调用四参 putLongForUser(cr, key, value, userHandle) 写入指定用户的长整数设置，返回宿主写入结果。 */
    fun putLongForUser(
        type: Class<*>, cr: ContentResolver, key: String, value: Long, userHandle: Int
    ): Boolean? {
        return type.resolve().firstMethod {
            name = "putLongForUser"
            parameterCount = 4
        }.invoke<Boolean>(cr, key, value, userHandle)
    }

    /** 调用四参 putFloatForUser(cr, key, value, userHandle) 写入指定用户的浮点设置，返回宿主写入结果。 */
    fun putFloatForUser(
        type: Class<*>, cr: ContentResolver, key: String, value: Float, userHandle: Int
    ): Boolean? {
        return type.resolve().firstMethod {
            name = "putFloatForUser"
            parameterCount = 4
        }.invoke<Boolean>(cr, key, value, userHandle)
    }

    /** 调用四参 putString(cr, key, value, overrideableByRestore) 写入可被恢复流程覆盖的字符串设置。 */
    fun putString(
        type: Class<*>, cr: ContentResolver, key: String, value: String,
        overrideableByRestore: Boolean
    ): Boolean? {
        return type.resolve().firstMethod {
            name = "putString"
            parameterCount = 4
        }.invoke<Boolean>(cr, key, value, overrideableByRestore)
    }

    /** 调用四参 putStringForUser(cr, key, value, userHandle) 写入指定用户的字符串设置，返回宿主写入结果。 */
    fun putStringForUser(
        type: Class<*>, cr: ContentResolver, key: String, value: String, userHandle: Int
    ): Boolean? {
        return type.resolve().firstMethod {
            name = "putStringForUser"
            parameterCount = 4
        }.invoke<Boolean>(cr, key, value, userHandle)
    }

    /** 调用五参 putStringForUser(cr, key, value, userHandle, overrideableByRestore) 写入字符串设置。 */
    fun putStringForUser(
        type: Class<*>, cr: ContentResolver, key: String, value: String, userHandle: Int,
        overrideableByRestore: Boolean
    ): Boolean? {
        return type.resolve().firstMethod {
            name = "putStringForUser"
            parameterCount = 5
        }.invoke<Boolean>(cr, key, value, userHandle, overrideableByRestore)
    }

    /** 调用七参 putStringForUser(cr, key, value, tag, makeDefault, userHandle, overrideableByRestore) 写入字符串设置。 */
    fun putStringForUser(
        type: Class<*>, cr: ContentResolver, key: String, value: String, tag: String,
        makeDefault: Boolean, userHandle: Int, overrideableByRestore: Boolean
    ): Boolean? {
        return type.resolve().firstMethod {
            name = "putStringForUser"
            parameterCount = 7
        }.invoke<Boolean>(cr, key, value, tag, makeDefault, userHandle, overrideableByRestore)
    }
}