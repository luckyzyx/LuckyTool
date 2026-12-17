package com.luckyzyx.luckytool.hook.utils.sysui

import android.content.Context
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.VariousClass

/**
 * 锁屏时钟 `ClockSwitchHelper` 的反射访问工具。
 *
 * 按宿主版本兼容不同包名解析目标类，再获取实例与其天气信息；
 * 宿主缺少对应方法时会直接抛错，调用方需保证版本匹配或自行捕获。
 * @property classLoader SystemUI 进程的类加载器，用于按版本解析 ClockSwitchHelper
 */
@Suppress("unused")
class ClockSwitchHelper(val classLoader: ClassLoader?) {

    /** 各版本宿主中 ClockSwitchHelper 的候选类名（C12/C13 与 C14 起包名不同）。 */
    val clazz = VariousClass(
        "com.oplusos.systemui.keyguard.clock.ClockSwitchHelper",  //C12 C13
        "com.oplus.systemui.keyguard.clock.ClockSwitchHelper"  //C14
    ).load(classLoader)

    /** 调用静态方法 getInstance(context) 获取 ClockSwitchHelper 单例。 */
    fun getInstance(context: Context): Any? {
        return clazz.resolve().firstMethod {
            name = "getInstance"
            parameterCount = 1
        }.invoke(context)
    }

    /** 在给定实例上调用无参方法 getLocatedWeatherInfo，返回定位天气信息对象。 */
    fun getLocatedWeatherInfo(instance: Any): Any? {
        return clazz.resolve().firstMethod {
            name = "getLocatedWeatherInfo"
            emptyParameters()
        }.of(instance).invoke()
    }

    /** 在给定实例上调用无参方法 getResidentWeatherInfo，返回常驻天气信息对象。 */
    fun getResidentWeatherInfo(instance: Any): Any? {
        return clazz.resolve().firstMethod {
            name = "getResidentWeatherInfo"
            emptyParameters()
        }.of(instance).invoke()
    }
}