package com.luckyzyx.luckytool.data

import kotlinx.serialization.Serializable

/**
 * 应用 Activity 级 MEMC 插帧配置：记录包名、目标 Activity 与插帧命令类型，
 * 以 JSON 存入模块偏好，由系统显示服务中的 MEMC hook 读取并组装成宿主的 Activity 列表与命令映射。
 */
@Serializable
data class MemcConfigActivity(
    /** 目标应用包名 */
    var packName: String,
    /** 目标 Activity 类名（不含包名前缀） */
    var activity: String,
    /** 宿主识别的 MEMC 命令类型字符串（如 "258-10-0-0"），作为该 Activity 的插帧参数 */
    var type: String
)