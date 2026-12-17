package com.luckyzyx.luckytool.data

import kotlinx.serialization.Serializable

/**
 * 单个应用的深色模式配置：记录包名与深色色值类型，以 JSON 存入模块偏好，
 * 由深色模式服务在重建支持列表时读取，决定该应用进入深色列表时使用的样式。
 */
@Serializable
data class DarkModeInfo(
    /** 应用包名，作为列表内应用的唯一标识 */
    var packName: String,
    /** 深色色值类型：0 使用宿主默认深色样式，非 0 写入宿主 mCurType 指定色值类型 */
    var curType: Int = 0,
)