package com.luckyzyx.luckytool.hook.utils

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.toClass

/**
 * 色彩显示服务的反射工具：解析 ColorDisplayManager 及其内部 ColorDisplayManagerInternal，
 * 用于在 SystemUI 等进程里取得色彩显示服务实例。
 * @param classLoader 宿主类加载器，用于解析框架色彩显示类
 */
@Suppress("unused")
class IColorDisplayUtils(val classLoader: ClassLoader?) {

    /** 色彩显示服务在 ServiceManager 中的注册名 */
    val serviceName = "color_display"

    /** 宿主 ColorDisplayManager 类句柄 */
    val clazz = "android.hardware.display.ColorDisplayManager".toClass(classLoader)

    /** 宿主 ColorDisplayManagerInternal 类句柄，内部静态 getInstance 可取得服务实现 */
    val internal = "android.hardware.display.ColorDisplayManager\$ColorDisplayManagerInternal"
        .toClass(classLoader)

    /** 调用 ColorDisplayManagerInternal.getInstance() 获取色彩显示服务实例。 */
    fun getInstance(): Any? {
        return internal.resolve().firstMethod {
            name = "getInstance"
            emptyParameters()
        }.invoke()
    }
}