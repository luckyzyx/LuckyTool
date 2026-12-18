package com.luckyzyx.luckytool.utils

import android.text.TextUtils
import java.util.Properties

/** 读取字符串属性：键为空或属性不存在时返回 null。 */
fun Properties.getStringProperty(key: String): String? {
    return if (TextUtils.isEmpty(key)) {
        null
    } else getProperty(key)
}

/** 读取字符串属性，键为空或属性缺失时返回 [def]。 */
fun Properties.getStringProperty(key: String, def: String = ""): String {
    return if (TextUtils.isEmpty(key)) def
    else getStringProperty(key) ?: def
}

/**
 * 读取 Int 属性：键为空、属性缺失或内容不是合法整数时返回 [def]，[def] 为 null 时回落 0。
 * @receiver Properties
 * @param key String
 * @return Int 不存在或异常时返回 def 或 0
 */
fun Properties.getIntProperty(key: String, def: Int? = null): Int {
    val stringProperty = getStringProperty(key)
    if (TextUtils.isEmpty(stringProperty)) return def ?: 0
    // 先取非空值再去掉首尾空白，避免 !! 解包；解析失败统一回落默认值
    val value = stringProperty ?: return def ?: 0
    return try {
        value.trim { it <= ' ' }.toInt()
    } catch (e: Exception) {
        def ?: 0
    }
}

/** 读取布尔属性：仅忽略大小写的 "true" 视为 true，缺失、空值或其它内容一律按 false 处理。 */
fun Properties.getBooleanProperty(key: String): Boolean {
    val stringProperty = getStringProperty(key)
    return if (TextUtils.isEmpty(stringProperty)) {
        false
    } else try {
        // parseBoolean 本身不抛异常，包一层 try 只作为格式异常时的兜底
        java.lang.Boolean.parseBoolean(stringProperty)
    } catch (e: Exception) {
        false
    }
}