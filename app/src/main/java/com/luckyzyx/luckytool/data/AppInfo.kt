package com.luckyzyx.luckytool.data

import android.graphics.drawable.Drawable
import java.io.Serializable

/**
 * 应用信息快照：用于应用列表展示与排序，携带包名、图标、体积、版本与安装时间等只读信息，
 * 以及系统应用 / 覆盖层 / 启用状态等标记。可序列化，便于在页面间通过 Intent 传递。
 */
data class AppInfo(
    /** 应用显示名称 */
    val name: String,
    /** 应用包名，唯一标识 */
    val packageName: String,
    /** 应用图标，可能为 null（图标加载失败或无图标） */
    val icon: Drawable?,
    /** 应用占用空间大小，单位字节 */
    val size: Long,
    /** 版本名称，如 1.2.3 */
    val versionName: String,
    /** 版本号（versionCode） */
    val versionCode: Long,
    /** 首次安装时间戳（毫秒） */
    val installTime: Long,
    /** 最近一次更新时间戳（毫秒） */
    val lastInstallTime: Long,
    /** targetSdkVersion */
    val target: Int,
    /** 是否为系统应用，列表操作时可据此限制卸载等行为 */
    var isSystem: Boolean,
    /** 是否为覆盖层（Overlay）应用 */
    var isOverlay: Boolean,
    /** 是否处于启用状态 */
    var isEnable: Boolean
) : Serializable