package com.luckyzyx.luckytool.data

import java.io.Serializable

/**
 * 显示模式信息：记录一个屏幕刷新率模式的 ID、分辨率、DPI 与刷新率，
 * 用于刷新率列表展示与模式切换；实现 Serializable 便于在服务与界面间传递。
 */
data class DisplayMode(
    /** 显示模式 ID，由系统分配，切换刷新率时用于指定目标模式 */
    var id: Int,
    /** 模式宽度（像素），未知时为 null */
    var width: Int? = null,
    /** 模式高度（像素），未知时为 null */
    var height: Int? = null,
    /** 水平方向每英寸像素数，未知时为 null */
    var xDpi: Float? = null,
    /** 垂直方向每英寸像素数，未知时为 null */
    var yDpi: Float? = null,
    /** 刷新率（Hz），未知时为 null */
    var refreshRate: Float? = null,
) : Serializable {

    /** 无参构造：生成 id 为 -1 的空模式，供按字段解析 dumpsys 输出或占位时使用 */
    constructor() : this(-1)

}