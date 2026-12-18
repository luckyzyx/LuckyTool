package com.luckyzyx.luckytool.hook.utils.launcher

import android.content.Context
import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.toClass

/**
 * 桌面 `LauncherAppState` 的反射访问工具。
 *
 * 统一用桌面进程的类加载器解析宿主类，再调用其静态获取方法与实例方法；
 * 各方法在宿主版本缺少对应成员时会直接抛错，调用方应按版本条件使用。
 * @property classLoader 桌面进程的类加载器，用于解析 LauncherAppState 及其成员
 */
class LauncherAppStateUtils(val classLoader: ClassLoader?) {

    /** 解析得到的宿主 `LauncherAppState` 类，所有查询都基于它展开。 */
    val clazz = "com.android.launcher3.LauncherAppState".toClass(classLoader)

    /** 获取 LauncherAppState 单例，必要时会创建实例。 */
    fun getInstance(context: Context?): Any? {
        return clazz.resolve().firstMethod { name = "getInstance" }.invoke(context)
    }

    /** 获取已存在的 LauncherAppState 单例，不触发创建；未初始化时返回 null。 */
    fun getInstanceNoCreate(): Any? {
        return clazz.resolve().firstMethod { name = "getInstanceNoCreate" }.invoke()
    }

    /** 获取桌面设备配置文件名（InvariantDeviceProfile）；需要传入上下文以创建默认配置。 */
    fun getIDP(context: Context?): Any? {
        return clazz.resolve().firstMethod { name = "getIDP" }.invoke(context)
    }

    /** 从 LauncherAppState 实例取桌面上下文；实例为空时返回 null。 */
    fun getContext(ins: Any?): Context? {
        return ins?.asResolver()?.firstMethod { name = "getContext" }?.invoke<Context>()
    }

    /** 从 LauncherAppState 实例取 InvariantDeviceProfile 对象；实例为空时返回 null。 */
    fun getInvariantDeviceProfile(ins: Any?): Any? {
        return ins?.asResolver()?.firstMethod { name = "getInvariantDeviceProfile" }?.invoke()
    }

}