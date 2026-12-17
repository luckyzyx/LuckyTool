package com.luckyzyx.luckytool.data

import kotlinx.serialization.Serializable

/**
 * 应用版本信息：记录应用名称、包名、版本名、版本号与版本提交号，
 * 供按版本判断宿主行为差异；以 JSON 存入模块偏好（键为包名），hook 侧读取使用。
 */
@Serializable
data class AppVerInfo(
    /** 应用显示名称 */
    var name: String,
    /** 应用包名，同时作为偏好存储的键 */
    var packName: String,
    /** 版本名（versionName），如 1.2.3 */
    var versionName: String,
    /** 版本号（longVersionCode） */
    var versionCode: Long,
    /** 版本提交号：优先取 versionCommit 元数据，缺失时回退 versionDate */
    var versionCommit: String
)