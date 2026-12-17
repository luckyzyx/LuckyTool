package com.luckyzyx.luckytool.hook.utils.sysui

import android.content.Context
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.toClass

/**
 * SystemUI 无线网络工具 `WifiUtils` 的反射访问工具。
 *
 * 通过宿主单例读取双 Wi-Fi 与 Passpoint AP 状态；宿主成员缺失时抛出解析异常，调用方需按版本使用。
 * @property classLoader SystemUI 进程的类加载器，用于解析 WifiUtils
 */
class WifiUtils(val classLoader: ClassLoader?) {

    /** 解析得到的高版本宿主 `WifiUtils` 类（`com.oplus.systemui.statusbar.util`）。 */
    val clazz = "com.oplus.systemui.statusbar.util.WifiUtils".toClass(classLoader)

    /** 读取静态单例字段 INSTANCE；宿主未初始化时返回 null。 */
    fun getInstance(): Any? {
        return clazz.resolve().firstField { name = "INSTANCE" }.get()
    }

    /** 判断当前是否处于双 Wi-Fi 连接状态；调用失败或返回空时回落 false。 */
    fun isDualWifiConnected(context: Context): Boolean {
        return clazz.resolve().firstMethod { name = "isDualWifiConnected" }.of(getInstance())
            .invoke<Boolean>(context) ?: false
    }

    /** 判断当前连接的 Wi-Fi 是否为 Passpoint AP；调用失败或返回空时回落 false。 */
    fun isPassPointAp(context: Context): Boolean {
        return clazz.resolve().firstMethod { name = "isPassPointAp" }.of(getInstance())
            .invoke<Boolean>(context) ?: false
    }

}