package com.luckyzyx.luckytool.data

import java.io.Serializable

/**
 * 相机滤镜条目：表示一个滤镜的偏好键、显示标题与启用状态，
 * 用于相机功能页的滤镜多选展示与偏好集合回写；实现 Serializable 便于在页面间传递。
 */
data class CameraFilter(
    /** 滤镜标识键，写入启用滤镜集合时使用（如 master_filter） */
    val key: String,
    /** 滤镜显示标题，为本地化文案 */
    val title: String,
    /** 当前是否勾选启用；构造预置列表时由调用方按偏好填充 */
    var isEnable: Boolean = false
) : Serializable