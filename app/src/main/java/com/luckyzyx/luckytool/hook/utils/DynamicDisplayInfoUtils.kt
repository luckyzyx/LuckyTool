package com.luckyzyx.luckytool.hook.utils

import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.luckyzyx.luckytool.data.DisplayMode

/**
 * 对宿主 DynamicDisplayInfo 对象的反射封装：读取支持的分辨率模式列表，
 * 并把单个显示模式对象拆成 [DisplayMode] 数据。
 * @param dynamicInfo 宿主 SurfaceControl.DynamicDisplayInfo 实例
 */
class DynamicDisplayInfoUtils(private val dynamicInfo: Any) {

    /** 读取支持的显示模式数组；字段缺失或取值为空时返回空数组。 */
    fun getSupportedDisplayModes(): Array<Any> {
        return dynamicInfo.asResolver().firstField {
            name = "supportedDisplayModes"
        }.get<Array<Any>>() ?: arrayOf()
    }

    /**
     * 把宿主显示模式对象转换成 (id, [DisplayMode])；id 缺失时返回 null。
     * 刷新率字段名随版本变化（C15 起为 peakRefreshRate），按名称包含 refreshRate 匹配，
     * 其余宽高与 DPI 字段按宿主字段名读取。
     */
    fun getDisplayMode(modeIns: Any): Pair<Int, DisplayMode>? {
        val id = modeIns.asResolver().firstField { name = "id" }.get<Int>() ?: return null
        val width = modeIns.asResolver().firstField { name = "width" }.get<Int>()
        val height = modeIns.asResolver().firstField { name = "height" }.get<Int>()
        val xDpi = modeIns.asResolver().firstField { name = "xDpi" }.get<Float>()
        val yDpi = modeIns.asResolver().firstField { name = "yDpi" }.get<Float>()
        //旧版为 refreshRate，C15 起改为 peakRefreshRate，按包含关系兼容两代字段名
        val refreshRate = modeIns.asResolver().firstField {
            name {
                //C15 peakRefreshRate
                it.contains("refreshRate", true)
            }
        }.get<Float>()
        val mode = DisplayMode(id, width, height, xDpi, yDpi, refreshRate)
        return Pair(id, mode)
    }
}