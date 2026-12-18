package com.luckyzyx.luckytool.data

import com.luckyzyx.luckytool.enums.IntentType
import kotlinx.serialization.Serializable

/**
 * 应用 intent 条目：记录某应用中一个 intent 的名称、所属包、action 与目标 activity，
 * 并附带类型标识；以 kotlinx.serialization 持久化保存。
 */
@Serializable
data class AppIntentInfo(
    /** 条目显示名称 */
    var name: String,
    /** 条目所属应用的包名 */
    var packName: String,
    /** intent action 字符串 */
    var action: String,
    /** 目标 activity 的类名 */
    var activity: String,
    /** intent 类型标识，用于区分跳转方式 */
    var type: IntentType
)