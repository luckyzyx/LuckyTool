package com.luckyzyx.luckytool.hook.utils.sysui

import android.content.Context
import android.os.Build
import androidx.annotation.DeprecatedSinceApi
import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.VariousClass
import com.luckyzyx.luckytool.utils.A14
import com.luckyzyx.luckytool.utils.SDK

/**
 * 锁屏充电动画组件的反射访问与充电技术名称映射工具。
 *
 * 高版本通过 `OplusBatteryController` 读取充电状态，A13 使用 `ChargingAnimationImpl`；
 * 读取失败按空值/默认值降级，技术名称按宿主给出的枚举值翻译成界面文案。
 * @property classLoader SystemUI 进程的类加载器，用于按版本解析充电控制器类
 */
@Suppress("unused")
class BatteryControllerUtils(val classLoader: ClassLoader?) {

    /** 按版本加载充电控制器类：C12/C13 为充电动画实现，C14 起为电池控制器。 */
    val clazz = VariousClass(
        "com.oplusos.systemui.keyguard.charginganim.ChargingAnimationImpl", //C12 C13
        "com.oplusos.systemui.common.battery.OplusBatteryController" //C14
    ).load(classLoader)

    /** 获取充电控制器单例；宿主方法无参或有参（context）时分别适配调用。 */
    fun getInstance(context: Context): Any? {
        return clazz.resolve().firstMethod { name = "getInstance" }.let {
            // 不同版本签名不同：无参直接调用，有参版本传入 context
            if (it.self.parameterCount == 0) it.invoke()
            else it.invoke(context)
        }
    }

    /** 读取充电技术枚举值（仅 A13 的旧控制器提供）；方法缺失时回落 0。 */
    @DeprecatedSinceApi(Build.VERSION_CODES.TIRAMISU, "仅在A13中使用")
    fun getChargerTechnology(instance: Any): Int {
        return instance.asResolver().firstMethod { name = "getChargerTechnology" }.invoke<Int>()
            ?: 0
    }

    /** 读取 PPS/UFCS 快速充电模式；A14 起字段名为 chargeMode，旧版为 mPPSState，缺失时回落 0。 */
    @DeprecatedSinceApi(Build.VERSION_CODES.TIRAMISU, "仅在A13中使用")
    fun getPPSMode(instance: Any): Int {
        return instance.asResolver().firstField {
            name = if (SDK >= A14) "chargeMode" else "mPPSState"
        }.get<Int>() ?: 0
    }

    /** 判断是否处于无线充电；A14 起方法名为 getWirelessCharging，旧版为 isWirelessCharging，缺失时回落 false。 */
    @DeprecatedSinceApi(Build.VERSION_CODES.TIRAMISU, "仅在A13中使用")
    fun isWirelessCharging(instance: Any): Boolean {
        return instance.asResolver().firstMethod {
            name = if (SDK >= A14) "getWirelessCharging" else "isWirelessCharging"
        }.invoke<Boolean>() ?: false
    }

    /**
     * 将新版充电状态枚举翻译为展示用技术名称。
     *
     * usb_fast_chg_type 取值：1 vooc、2 svooc、3 pd、4 qc、5 pps、6 ufcs；
     * technology 区分 USB 快充（1）、VOOC 系（2）与 PPS/UFCS 系（3），无法识别时统一返回 Normal。
     */
    fun getTechnologyName(
        technology: Int = 0, usbFastChgType: Int = 0, ppsMode: Int = 0, isWireless: Boolean = false
    ): String {
//        YLog.debug("getTechnologyName -> $technology | $usbFastChgType | $ppsMode")
        return when (technology) {
            // USB 快充：只区分 PD 与 QC，其余协议按普通充电显示
            1 -> when (usbFastChgType) {
                3 -> "PD"
                4 -> "QC"
                else -> "Normal"
            }

            // VOOC 系：无线底座显示 AirVOOC，其余显示 VOOC
            2 -> if (isWireless) "AirVOOC" else "VOOC"

            // PPS/UFCS 系：优先按 usb_fast_chg_type 细分，未命中时回落 SUPERVOOC
            3 -> when (usbFastChgType) {
                5 -> when (ppsMode) {
                    // PPS 模式：1 私有、2 公有
                    1 -> "PrivatePPS"
                    2 -> "PublicPPS"
                    else -> "Normal"
                }

                6 -> when (ppsMode) {
                    // UFCS 模式：3 公有、4 私有
                    3 -> "PublicUFCS"
                    4 -> "PrivateUFCS"
                    else -> "Normal"
                }

                else -> if (isWireless) "AirVOOC" else "SUPERVOOC"
            }

            else -> "Normal"
        }
    }

    /**
     * 将旧版充电技术枚举翻译为展示用技术名称。
     *
     * technology 覆盖 PPS/UFCS 复合枚举（0 配合 ppsMode）、VOOC、SUPERVOOC、PD、QC 等；
     * 无法识别的值输出形如 `[值]` 的原始标识，便于定位新枚举。
     */
    fun getTechnologyNameOld(
        technology: Int = 0, ppsMode: Int = 0, isWireless: Boolean = false
    ): String {
        return when (technology) {
            // 0 表示 PPS/UFCS 系列，进一步按 ppsMode 细分协议类型
            0 -> when (ppsMode) {
                1 -> "PrivatePPS"
                2 -> "PublicPPS"
                3 -> "PublicUFCS"
                4 -> "PrivateUFCS"
                else -> "Normal"
            }

            // 1/2/20/30/25 为各代 VOOC、SUPERVOOC 枚举，无线充电统一显示 AirVOOC
            1 -> if (isWireless) "AirVOOC" else "VOOC"
            2 -> if (isWireless) "AirVOOC" else "SUPERVOOC"
            20 -> if (isWireless) "AirVOOC" else "SUPERVOOC2.0"
            30 -> if (isWireless) "AirVOOC" else "SUPERVOOC Athena Foreign Pro"
            25 -> if (isWireless) "AirVOOC" else "VOOC Beta Pro"
            3 -> "PD"
            4 -> "QC"
            5 -> "PPS" //null
            6 -> "UFCS" //null
            else -> "[${technology}]"
        }
    }
}