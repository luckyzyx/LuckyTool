package com.luckyzyx.luckytool.data

import kotlinx.serialization.Serializable

/**
 * 应用包级 MEMC 配置：记录包名、屏幕刷新率与 SDR 转 HDR 命令类型，
 * 以 JSON 存入模块偏好，由系统显示服务中的 MEMC hook 读取并组装成应用列表、刷新率映射与命令映射。
 */
@Serializable
data class MemcConfigPackage(
    /** 目标应用包名 */
    var packName: String,
    /** 该应用在 MEMC 场景下使用的屏幕刷新率字符串 */
    var rate: String,
    /** 宿主识别的 SDR 转 HDR 命令类型字符串 */
    var type: String
)