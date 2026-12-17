package com.luckyzyx.luckytool.hook.utils

import com.highcapable.yukihookapi.hook.xposed.preference.YukiHookPreferences
import com.luckyzyx.luckytool.data.AppVerInfo
import com.luckyzyx.luckytool.utils.safeOfNull
import kotlinx.serialization.json.Json

/**
 * 读取模块侧 [com.luckyzyx.luckytool.utils.AppUtils.getAppVerInfo] 写入的宿主版本信息。
 * 宿主版本信息以 JSON 字符串集合存放，这里取集合首个元素反序列化；
 * 集合为空或 JSON 解析失败时返回 null，由调用方决定是否跳过依赖版本的功能。
 * @param packName 宿主包名，同时也是写入版本信息时使用的偏好键
 */
fun YukiHookPreferences.getAppVerInfo(packName: String): AppVerInfo? {
    val set = getStringSet(packName, emptySet())
    //没有写入过版本信息时直接返回 null，避免对空字符串做反序列化
    return if (set.isEmpty()) null else safeOfNull {
        Json.decodeFromString<AppVerInfo>(set.firstOrNull() ?: "")
    }
}