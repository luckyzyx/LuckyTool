package com.luckyzyx.luckytool.hook.utils.sysui

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.toClassOrNull

/**
 * SystemUI 快捷设置特性开关 `QSFeatureOption` 的反射访问工具。
 *
 * 宿主类在部分版本或 ROM 中可能不存在，因此类解析采用可空方式；
 * 所有读取失败都按特性不支持处理。
 * @property classLoader SystemUI 进程的类加载器，用于解析 QSFeatureOption
 */
class QSFeatureOptionUtils(val classLoader: ClassLoader?) {

    /** 解析得到的宿主 `QSFeatureOption` 类；类不存在时为 null。 */
    val clazz = "com.oplusos.systemui.common.feature.QSFeatureOption".toClassOrNull(classLoader)

    /** 读取静态单例 INSTANCE；宿主类缺失或字段不可用时返回 null。 */
    fun getInstance(): Any? {
        return clazz?.resolve()?.firstField { name = "INSTANCE" }?.get()
    }

    /** 判断是否支持音量调节条；宿主类、方法或单例缺失时回落 false。 */
    fun isSupportVolumeSeekBar(): Boolean {
        return clazz?.resolve()?.firstMethodOrNull { name = "isSupportVolumeSeekBar" }
            ?.of(getInstance())?.invoke<Boolean>() ?: false
    }
}