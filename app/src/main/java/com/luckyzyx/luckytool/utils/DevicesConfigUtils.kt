package com.luckyzyx.luckytool.utils

import org.json.JSONObject
import java.io.File

/**
 * 设备硬件能力配置读取工具。
 *
 * 解析 /odm/etc/devices_config/devices_config.json，在首次访问（对象初始化）时缓存顶层 JSON 及各硬件小节，
 * 之后通过只读属性查询充电、无线充电、USB 等能力项。文件缺失或字段不存在时属性返回 null。
 */
@Suppress("unused")
object DevicesConfigUtils {
    /** 设备能力配置文件路径（ODM 分区，只读）。 */
    private val configName = "/odm/etc/devices_config/devices_config.json"
    /** 指向配置文件的对象，用于初始化时一次性读取文本。 */
    private var configFile = File(configName)
    /** 整份设备能力 JSON；读取或解析失败时为 null。 */
    private var deviceConfig: JSONObject? = null

    /** 充电能力小节（charge）；字段缺失时为 null。 */
    private var chargeConfig: JSONObject? = null
    /** OTG 能力小节（otg）；字段缺失时为 null。 */
    private var otgConfig: JSONObject? = null
    /** 肩键能力小节（shouder）；字段缺失时为 null。 */
    private var shouderConfig: JSONObject? = null
    /** USB 能力小节（usb）；字段缺失时为 null。 */
    private var usbConfig: JSONObject? = null
    /** 振动器能力小节（vibrator）；字段缺失时为 null。 */
    private var vibratorConfig: JSONObject? = null
    /** 白色指示灯能力小节（lights_white）；字段缺失时为 null。 */
    private var lightsWhiteConfig: JSONObject? = null
    /** 无线充电能力小节（wireless_charge）；字段缺失时为 null。 */
    private var wirelessChargeConfig: JSONObject? = null

    init {
        // 只在首次进程内加载时解析，解析失败让所有小节保持 null，由各属性返回 null 表示未知
        if (deviceConfig == null) deviceConfig = safeOfNull {
            JSONObject(configFile.readText())
        }
        if (chargeConfig == null) chargeConfig = deviceConfig?.optJSONObject("charge")
        if (otgConfig == null) otgConfig = deviceConfig?.optJSONObject("otg")
        if (shouderConfig == null) shouderConfig = deviceConfig?.optJSONObject("shouder")
        if (usbConfig == null) usbConfig = deviceConfig?.optJSONObject("usb")
        if (vibratorConfig == null) vibratorConfig = deviceConfig?.optJSONObject("vibrator")
        if (lightsWhiteConfig == null) lightsWhiteConfig =
            deviceConfig?.optJSONObject("lights_white")
        if (wirelessChargeConfig == null) wirelessChargeConfig =
            deviceConfig?.optJSONObject("wireless_charge")
    }

    /**
     * 是否为串联双电芯电池（charge.series_dual_battery_support）。
     *
     * 配置项缺失时返回 null，调用方需按「未知」处理。
     */
    val isSeriesDualBattery
        get() : Boolean? = chargeConfig?.optBoolean("series_dual_battery_support")

    /**
     * 是否为并联双电芯电池（charge.parallel_dual_battery_support）。
     *
     * 配置项缺失时返回 null。
     */
    val isParallelDualBattery
        get() : Boolean? = chargeConfig?.optBoolean("parallel_dual_battery_support")


    /**
     * 是否支持电池电压偏差补偿（charge.qg_vbat_deviation_support）。
     *
     * 配置项缺失时返回 null。
     */
    val isVBatDeviation
        get() : Boolean? = chargeConfig?.optBoolean("qg_vbat_deviation_support")


    /** 无线充电是否支持 Air SVOOC（wireless_charge.air_svooc_support）；字段缺失时为 null。 */
    val isAirSVOOCSupport
        get() = wirelessChargeConfig?.optBoolean("air_svooc_support")


    /** 无线充电是否支持 Air VOOC（wireless_charge.air_vooc_support）；字段缺失时为 null。 */
    val isAirVOOCSupport
        get() = wirelessChargeConfig?.optBoolean("air_vooc_support")

}