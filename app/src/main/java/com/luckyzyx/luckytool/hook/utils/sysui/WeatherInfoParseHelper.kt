package com.luckyzyx.luckytool.hook.utils.sysui

import android.content.Context
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.VariousClass
import com.highcapable.kavaref.extension.toClass

/**
 * 锁屏天气信息解析器 `WeatherInfoParseHelper` 的反射访问工具。
 *
 * 负责解析宿主主类及其 HolderInnerClass、WeatherInfo、TimeInfo 内部类，
 * 并提供获取本地/常驻时间信息的方法；宿主缺少内部类时会直接抛错。
 * @property classLoader SystemUI 进程的类加载器，用于解析解析器类及其内部类
 */
@Suppress("MemberVisibilityCanBePrivate")
class WeatherInfoParseHelper(val classLoader: ClassLoader?) {
    /** 各版本天气解析器的候选类名（C13 与 C14 起包名不同）。 */
    val clazz = VariousClass(
        "com.oplusos.systemui.keyguard.clock.WeatherInfoParseHelper",  //C13
        "com.oplus.systemui.keyguard.clock.WeatherInfoParseHelper"  //C14
    ).load(classLoader)

    /** 宿主内部类 HolderInnerClass，持有解析器单例字段。 */
    val holderInnerClazz = "${clazz.name}\$HolderInnerClass".toClass(classLoader)
    /** 宿主内部类 WeatherInfo 的类型，供调用方解析天气数据结构。 */
    val weatherInfoClazz = "${clazz.name}\$WeatherInfo".toClass(classLoader)
    /** 宿主内部类 TimeInfo 的类型，供调用方解析时间信息结构。 */
    val timeInfoClazz = "${clazz.name}\$TimeInfo".toClass(classLoader)

    /** 读取 HolderInnerClass 中类型为解析器类的静态字段，取得解析器单例。 */
    fun getInstance(): Any? {
        return holderInnerClazz.resolve().firstField { type = clazz }.get()
    }

    /** 获取当前时区的本地时间信息；宿主方法缺失时会抛错。 */
    fun getLocalTimeInfo(context: Context): Any? {
        return clazz.resolve().firstMethod {
            name = "getLocalTimeInfo"
            parameters(Context::class)
        }.of(getInstance()).invoke(context)
    }

    /** 获取指定常驻时区的时间信息；宿主方法缺失时会抛错。 */
    fun getResidentTimeInfo(context: Context, residentTimeZone: String): Any? {
        return clazz.resolve().firstMethod {
            name = "getResidentTimeInfo"
            parameters(Context::class, String::class)
        }.of(getInstance()).invoke(context, residentTimeZone)
    }
}