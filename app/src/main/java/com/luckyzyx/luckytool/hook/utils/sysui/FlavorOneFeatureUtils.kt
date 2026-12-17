package com.luckyzyx.luckytool.hook.utils.sysui

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.toClass
import com.luckyzyx.luckytool.utils.A14
import com.luckyzyx.luckytool.utils.SDK

/**
 * SystemUI 特性开关 `FlavorOneFeatureOption` 的反射访问工具。
 *
 * 读取其单例并判断设备是否为 FlavorOne 形态；该类仅在 A14 及以上存在单例字段。
 * @property classLoader SystemUI 进程的类加载器，用于解析特性开关类
 */
class FlavorOneFeatureUtils(val classLoader: ClassLoader?) {

    /** 解析得到的宿主特性开关类，用于后续字段与方法查询。 */
    val clazz = "com.oplusos.systemui.common.feature.FlavorOneFeatureOption".toClass(classLoader)

    /** 读取特性开关单例 INSTANCE；A14 以下无该实现，直接返回 null。 */
    fun getInstance(): Any? {
        return if (SDK >= A14) clazz.resolve().firstField { name = "INSTANCE" }.get() else null
    }

    /** 判断当前设备是否为 FlavorOne（单机型/差异化形态）设备；宿主无此方法或返回 null 时结果为 null。 */
    fun isFlavorOneDevice(): Boolean? {
        return clazz.resolve().firstMethod { name = "isFlavorOneDevice" }.of(getInstance())
            .invoke<Boolean>()
    }
}