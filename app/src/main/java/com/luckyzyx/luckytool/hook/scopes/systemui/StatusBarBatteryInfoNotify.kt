package com.luckyzyx.luckytool.hook.scopes.systemui

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.os.BatteryManager
import android.os.SystemProperties
import android.util.TypedValue
import android.widget.RemoteViews
import androidx.core.graphics.drawable.IconCompat
import com.highcapable.betterandroid.ui.component.notification.NotificationPoster
import com.highcapable.betterandroid.ui.component.notification.factory.Notification
import com.highcapable.betterandroid.ui.component.notification.factory.NotificationChannel
import com.highcapable.betterandroid.ui.component.notification.factory.asPoster
import com.highcapable.betterandroid.ui.component.notification.type.NotificationImportance
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.BuildConfig
import com.luckyzyx.luckytool.R
import com.luckyzyx.luckytool.hook.utils.IChargerUtils
import com.luckyzyx.luckytool.hook.utils.sysui.BatteryControllerUtils
import com.luckyzyx.luckytool.utils.DeviceUtils.calcLocalHealth
import com.luckyzyx.luckytool.utils.DevicesConfigUtils
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.formatDate
import com.luckyzyx.luckytool.utils.formatDecimals
import com.luckyzyx.luckytool.utils.getBooleanProperty
import com.luckyzyx.luckytool.utils.getIntProperty
import com.luckyzyx.luckytool.utils.getOSVersionCode
import com.luckyzyx.luckytool.utils.getStringProperty
import com.luckyzyx.luckytool.utils.safeOf
import java.io.StringReader
import java.util.Properties
import kotlin.math.abs

/**
 * 状态栏电池信息通知。
 *
 * 监听电池广播与宿主扩展充电广播，查询充电信息后在通知栏常驻显示电量、温度、电压、电流、功率、
 * 充电技术、健康度和更新时间；显示模式与各项内容由偏好控制，dataChannel 推送时立即重新发送。
 * 所有宿主反射都按 *OrNull 查询，缺失时回退为不显示对应内容，不让异常影响 SystemUI。
 */
object StatusBarBatteryInfoNotify : YukiBaseHooker() {

    /** 电池状态文本（充电/放电/未充电/已充满/未知），由 initInfo 根据 battery_status 生成 */
    private var status: String = ""
    /** 电池状态原始值（2 充电、3 放电、4 未充电、5 已充满） */
    private var statusValue: Int = 0
    /** 充电接口类型文本（Battery/AC/USB/WIRELESS/DOCK/Null） */
    private var plugged: String = ""
    /** 主电池电量百分比 */
    private var level: Int = 0
    /** 副电池电量百分比（双电池机型） */
    private var level_sub: Int = 0
    /** 主电池温度（摄氏度） */
    private var temperature: Double = 0.0
    /** 未插电时的电池温度（摄氏度） */
    private var temperature_noplug: Double = 0.0
    /** 主电池电压（V） */
    private var voltage: Double = 0.0
    /** 副电池电压（V，串/并联双电池时有值） */
    private var voltage2: Double = 0.0
    /** 电池电流（mA） */
    private var electricCurrent: Int = 0
    /** 无线充电电压（V） */
    private var wirelessVol: Double = 0.0
    /** 无线充电电流（mA） */
    private var wirelessCur: Int = 0
    /** 充电器电压（mV，无线充电非 AirSVOOC 分支折算电压时使用） */
    private var chargerVoltage: Int = 0

    /** 是否处于充电或已充满状态（statusValue 为 2 或 5） */
    private var isCharging: Boolean = false
    /** 是否无线充电（plugged 为 WIRELESS） */
    private var isWireless: Boolean = false

    /** 充电器技术编码（来自 ADDITIONAL_BATTERY_CHANGED 的 chargertechnology） */
    private var chargerTechnology: Int = 0
    /** 充电功率（W，来自 ADDITIONAL_BATTERY_CHANGED 的 chargewattage） */
    private var chargeWattage: Int = 0
    /** PPS 快充模式（来自 ADDITIONAL_BATTERY_CHANGED 的 pps_chg_mode） */
    private var ppsMode: Int = 0
    /** CPA 充电功率（W，来自 ADDITIONAL_BATTERY_CHANGED 的 cpa_charge_wattage） */
    private var chargerWattageCpa: Int = -1
    /** USB 快充类型（chargeInfo 的 usb_fast_chg_type） */
    private var usbFastChgType: Int = 0

    /** 是否串联双电池 */
    private var isSeriesDual = false
    /** 是否并联双电池 */
    private var isParallelDual = false
    /** 充电器类型文本（chargeInfo 的 charger_type） */
    private var chargerType = ""

    /** 宿主充电信息查询对象的缓存，首次查询时通过 IChargerUtils.getInstance 创建 */
    private var oplusCharger: Any? = null
    /** 最近一次查询到的充电信息，initInfo 时刷新；未初始化前 initSend 不发送通知 */
    private lateinit var chargeInfo: Properties
    /** 是否 MTK 平台（按 ro.board.platform 判断），首次 initInfo 时计算后缓存 */
    private var isMTKPlatform: Boolean? = null

    /** 电池健康度百分比，首次需要显示时计算并缓存 */
    private var curHealth: Int? = null

    /** 通知显示模式（"0" 不显示、"1" 始终显示、"2" 仅充电时显示） */
    private lateinit var displayMode: String
    /** 是否显示充电器信息（充电技术、功率） */
    private var showChargerInfo: Boolean = false
    /** 是否显示更新时间 */
    private var showUpdateTime: Boolean = false
    /** 电压显示模式（"0" 不显示、"1" 单电压、"2" 双电池显示两路电压） */
    private var showVolMode: String = "0"
    /** 是否显示电池健康度 */
    private var isHealth: Boolean = false
    /** 电流是否始终显示为正值（去掉负号） */
    private var isPositive: Boolean = false
    /** 是否使用精简模式（不显示字段标签） */
    private var isSimple: Boolean = false
    /** 通知正文字号（sp） */
    private var fontSize: Int = 11

    /** 电池信息通知的固定通知 id */
    private const val NOTIFY_ID = 112233
    /** 通知渠道 id */
    private const val CHANNEL_ID = "luckytool_notify"
    /** 通知渠道名称 */
    private const val CHANNEL_NAME = "LuckyTool"

    /** 当前电池信息通知的发送器，用于更新或取消通知 */
    private var notifyPoster: NotificationPoster? = null
    /** 电池信息通知的渠道配置（默认重要度、静音） */
    private val channel = NotificationChannel(
        channelId = CHANNEL_ID, importance = NotificationImportance.DEFAULT
    ) {
        name = CHANNEL_NAME
        sound(null)
    }

    /** 读取电池信息偏好并监听 dataChannel 推送，注册应用生命周期以接收电池与充电广播。 */
    override fun onHook() {
        displayMode = preferences(ModulePrefs).getString("battery_information_display_mode", "0")
        dataChannel.wait<String>("battery_information_display_mode") {
            displayMode = it
            initSend(hostApplication)
        }
        showChargerInfo =
            preferences(ModulePrefs).getBoolean("battery_information_show_charge_info", false)
        dataChannel.wait<Boolean>("battery_information_show_charge_info") {
            showChargerInfo = it
            initSend(hostApplication)
        }
        showUpdateTime =
            preferences(ModulePrefs).getBoolean("battery_information_show_update_time", false)
        dataChannel.wait<Boolean>("battery_information_show_update_time") {
            showUpdateTime = it
            initSend(hostApplication)
        }
        showVolMode =
            preferences(ModulePrefs).getString("battery_information_voltage_display_mode", "0")
        dataChannel.wait<String>("battery_information_voltage_display_mode") {
            showVolMode = it
            initSend(hostApplication)
        }
        isHealth =
            preferences(ModulePrefs).getBoolean("battery_information_show_battery_health", false)
        dataChannel.wait<Boolean>("battery_information_show_battery_health") {
            isHealth = it
            initSend(hostApplication)
        }
        isPositive = preferences(ModulePrefs).getBoolean(
            "battery_information_always_show_positive_current", false
        )
        dataChannel.wait<Boolean>("battery_information_always_show_positive_current") {
            isPositive = it
            initSend(hostApplication)
        }
        isSimple =
            preferences(ModulePrefs).getBoolean("battery_information_show_simple_mode", false)
        dataChannel.wait<Boolean>("battery_information_show_simple_mode") {
            isSimple = it
            initSend(hostApplication)
        }
        fontSize = preferences(ModulePrefs).getInt("battery_information_custom_font_size", 11)
        dataChannel.wait<Int>("battery_information_custom_font_size") {
            fontSize = it
            initSend(hostApplication)
        }

        // 生命周期回调不向宿主抛异常：失败只记日志
        registerAppLifecycle(throwToHostOnFailure = false) {
            //BatteryService
            registerReceiver(Intent.ACTION_BATTERY_CHANGED) { context: Context, _: Intent ->
                // 电池广播回调里任何异常都在此吞掉并记日志
                runCatching {
                    initInfo()
                    initSend(context)
                }.onFailure { YLog.error("StatusBarBatteryInfoNotify -> ACTION_BATTERY_CHANGED", it) }
            }
            //OplusBatteryService
            registerReceiver("android.intent.action.ADDITIONAL_BATTERY_CHANGED") { context: Context, intent: Intent ->
                runCatching {
                    // 宿主扩展广播补充充电技术、功率与 PPS 模式，再统一刷新信息并发送
                    chargerTechnology = intent.getIntExtra("chargertechnology", 0)
                    chargeWattage = intent.getIntExtra("chargewattage", 0)
                    ppsMode = intent.getIntExtra("pps_chg_mode", 0)
                    chargerWattageCpa = intent.getIntExtra("cpa_charge_wattage", 0)

                    initInfo()
                    initSend(context)
                }.onFailure {
                    YLog.error("StatusBarBatteryInfoNotify -> ADDITIONAL_BATTERY_CHANGED", it)
                }
            }
        }
    }

    /** 查询宿主充电信息并解析出电量、温度、电压、电流等字段；查询失败只记日志，保留上一次的值。 */
    private fun initInfo() {
        try {
            chargeInfo = getChargeInfo()
            statusValue = chargeInfo.getIntProperty("battery_status")
            status = when (statusValue) {
                2 -> safeOf("Charging") { module.resources.getString(R.string.battery_status_charging) }
                3 -> safeOf("Discharging") { module.resources.getString(R.string.battery_status_discharging) }
                4 -> safeOf("Not Charging") { module.resources.getString(R.string.battery_status_not_charging) }
                5 -> safeOf("Full") { module.resources.getString(R.string.battery_status_full) }
                else -> safeOf("Unknown") { module.resources.getString(R.string.battery_status_unknown) }
            }
            isCharging = statusValue == 2 || statusValue == 5
            plugged = when (getPlugType(chargeInfo)) {
                0 -> "Battery"
                BatteryManager.BATTERY_PLUGGED_AC -> "AC"
                BatteryManager.BATTERY_PLUGGED_USB -> "USB"
                BatteryManager.BATTERY_PLUGGED_WIRELESS -> "WIRELESS"
                BatteryManager.BATTERY_PLUGGED_DOCK -> "DOCK"
                else -> "Null"
            }
            isWireless = plugged == "WIRELESS"
            level = chargeInfo.getIntProperty("battery_capacity")
            level_sub = chargeInfo.getIntProperty("sub_soc")
            temperature = chargeInfo.getIntProperty("battery_temp") / 10.0
            temperature_noplug = chargeInfo.getIntProperty("battery_temp_not_plug") / 10.0
            isSeriesDual = DevicesConfigUtils.isSeriesDualBattery == true
            isParallelDual = DevicesConfigUtils.isParallelDualBattery == true
            chargerType = chargeInfo.getStringProperty("charger_type", "")
//            ppsMode = chargeInfo.getIntProperty("battery_ppschg_ing", 0)
            usbFastChgType = chargeInfo.getIntProperty("usb_fast_chg_type", 0)
            voltage = chargeInfo.getIntProperty("battery_voltage_now") / 1000.0
            voltage2 = if (isSeriesDual) chargeInfo.getIntProperty("battery_voltage_min") / 1000.0
            else if (isParallelDual) chargeInfo.getIntProperty("sub_voltage") / 1000.0
            else 0.0
            chargerVoltage = chargeInfo.getIntProperty("battery_charge_now")
            if (isMTKPlatform == null) isMTKPlatform = SystemProperties.get(
                "ro.board.platform", "unknown"
            ).lowercase().startsWith("mt")
            if (isMTKPlatform == false) {
                voltage /= 1000.0
                voltage2 /= 1000.0
            }
            electricCurrent = chargeInfo.getIntProperty("battery_current_now")
            if (isWireless) {
                val isAirSVOOC = DevicesConfigUtils.isAirSVOOCSupport
                val mBatteryReverse = chargeInfo.getIntProperty("wireless_enable_tx")
                wirelessCur = chargeInfo.getIntProperty("wireless_current_now")
                wirelessVol = if (isAirSVOOC == true) {
                    if (isWireless || mBatteryReverse == 2 || mBatteryReverse == 1) {
                        chargeInfo.getIntProperty("wireless_voltage_now") / 1000.0
                    } else chargerVoltage * 1.0
                } else chargeInfo.getIntProperty("wireless_voltage_now") / 1000.0
            }
        } catch (e: Exception) {
            YLog.error("StatusBarBatteryInfoNotify -> InitInfo", e)
        }
    }

    /** 按显示模式决定更新还是取消通知；dataChannel 推送也会调用，异常在内部吞掉并记日志。 */
    private fun initSend(context: Context?) {
        //hostApplication 可能先于首次电池广播可用，未初始化数据前不发送
        if (context == null || !::chargeInfo.isInitialized) return
        runCatching {
            when (displayMode) {
                "1" -> sendNotification(
                    context, showChargerInfo && isCharging, showUpdateTime, isSimple, showVolMode
                )

                "2" -> if (isCharging) sendNotification(
                    context, showChargerInfo, showUpdateTime, isSimple, showVolMode
                ) else notifyPoster?.cancel()

                else -> notifyPoster?.cancel()
            }
        }.onFailure { YLog.error("StatusBarBatteryInfoNotify -> initSend", it) }
    }

    /** 拼装电池信息通知内容（电量、温度、电压、电流、功率、充电技术、健康度、更新时间）并发送常驻通知。 */
    @SuppressLint("DiscouragedApi", "MissingPermission", "RestrictedApi")
    private fun sendNotification(
        context: Context,
        isCharging: Boolean,
        isUpdateTime: Boolean,
        isSimple: Boolean,
        showVolMode: String
    ) {
        //com.oplusos.systemui.keyguard.charginganim.ChargingTypeConstants C14.1-
        // hostClassLoader 为空时拿不到宿主充电技术类，直接放弃本次通知
        val loader = hostClassLoader ?: return
        val technology = BatteryControllerUtils(loader).let {
            if (getOSVersionCode >= 34) it.getTechnologyName(
                chargerTechnology, usbFastChgType, ppsMode, isWireless
            )
            else it.getTechnologyNameOld(chargerTechnology, ppsMode, isWireless)
        }
//        YLog.debug("tech: $chargerTechnology | usbFastChgType: $usbFastChgType | pps: $ppsMode -> $technology")

        val powerCalc = if (isSeriesDual || isParallelDual) {
            (voltage + voltage2) * electricCurrent / 1000.0
        } else voltage * electricCurrent / 1000.0

        val batteryIcon = safeOf(android.R.drawable.sym_def_app_icon) {
            if (isCharging) R.drawable.ic_round_battery_charging_full_24
            else when (level) {
                100 -> R.drawable.round_battery_full_24
                in 80..99 -> R.drawable.round_battery_6_bar_24
                in 65..79 -> R.drawable.round_battery_5_bar_24
                in 50..64 -> R.drawable.round_battery_4_bar_24
                in 35..49 -> R.drawable.round_battery_3_bar_24
                in 25..34 -> R.drawable.round_battery_2_bar_24
                in 10..24 -> R.drawable.round_battery_1_bar_24
                in 0..9 -> R.drawable.round_battery_0_bar_24
                else -> R.drawable.round_battery_unknown_24
            }
        }
        val tempStr = safeOf("Temp") { module.resources.getString(R.string.battery_temperature) }
        val volStr = safeOf("Vol") { module.resources.getString(R.string.battery_voltage) }
        val curStr = safeOf("Cur") { module.resources.getString(R.string.battery_electric_current) }
        val hltStr = safeOf("Cur") { module.resources.getString(R.string.battery_health) }
        val typeStr = safeOf("Type") { module.resources.getString(R.string.battery_charger_type) }
        val pwrStr = safeOf("Pwr") { module.resources.getString(R.string.battery_power) }
        val techStr = safeOf("Tech") { module.resources.getString(R.string.battery_technology) }
        val updateTimeStr =
            safeOf("UpdateTime") { module.resources.getString(R.string.battery_update_time) }

        val power = abs(powerCalc).formatDecimals(2) + "W"
        val wattage = if (chargeWattage == 0) {
            if (chargerWattageCpa == 0) "" else "${chargerWattageCpa}W"
        } else "${chargeWattage}W"

        val finalTemp = if (temperature < 0) "NaN" else "$temperature℃"
        val tem = if (isSimple) finalTemp else "${tempStr}: $finalTemp"
        val formatVol = voltage.formatDecimals(2)
        val formatVol2 = voltage2.formatDecimals(2)
        val vol = when (showVolMode) {
            "1" -> if (isSimple) "${formatVol}V"
            else "${volStr}: ${formatVol}V"

            "2" -> if (isSeriesDual || isParallelDual) {
                if (isSimple) "${formatVol}V ${formatVol2}V"
                else "${volStr}: ${formatVol}V ${formatVol2}V"
            } else {
                if (isSimple) "${formatVol}V"
                else "${volStr}: ${formatVol}V"
            }

            else -> ""
        }
        val formatCur = if (abs(electricCurrent) >= 1000) {
            (electricCurrent / 1000.0).formatDecimals(1).let {
                if (isPositive) it.replace("-", "") else it
            } + "A"
        } else if (isPositive) abs(electricCurrent).toString() + "mA"
        else "${electricCurrent}mA"
        val cur = if (isSimple) formatCur
        else "${curStr}: $formatCur"
        val health = if (isHealth) {
            if (curHealth == null) curHealth = context.calcLocalHealth()
            val value = "${curHealth}%"
            if (isSimple) value else "${hltStr}: $value"
        } else ""

        val sp = if (isSimple) "$level%" else "$status: $level%"

        val ct = if (isSimple) {
            if (isWireless) plugged
            else plugged + if (chargerType.isNotBlank()) " $chargerType" else ""
        } else {
            if (isWireless) "${typeStr}: $plugged"
            else "${typeStr}: $plugged" + if (chargerType.isNotBlank()) " $chargerType" else ""
        }
        val pwr = if (isSimple) power
        else "${pwrStr}: $power"
        val tech = if (isSimple) "$technology $wattage"
        else "${techStr}: $technology $wattage"

        val formatWireVol = wirelessVol.formatDecimals(2)
        val wireVol = if (isSimple) "${formatWireVol}V"
        else "${volStr}: ${formatWireVol}V"
        val formatwireCur = if (abs(wirelessCur) >= 1000) {
            (wirelessCur / 1000.0).formatDecimals(1).let {
                if (isPositive) it.replace("-", "") else it
            } + "A"
        } else if (isPositive) abs(wirelessCur).toString() + "mA"
        else "${wirelessCur}mA"
        val wireCur = if (isSimple) formatwireCur
        else "${curStr}: $formatwireCur"
        val wirePwrCalc = (wirelessVol * wirelessCur / 1000.0).formatDecimals(2)
        val wirePwr = if (isSimple) "${wirePwrCalc}W"
        else "${pwrStr}: ${wirePwrCalc}W"

        val batteryInfo = if (isSimple) formatStringInfoSpace(tem, vol, cur, power, health)
        else formatStringInfoSpace(tem, vol, cur, health)
        val chargeInfo = if (isCharging) {
            if (isSimple) {
                if (isWireless) formatStringInfoSpace(wireVol, wireCur, wirePwr, "\n", sp, tech)
                else formatStringInfoSpace(sp, ct, tech)
            } else {
                if (statusValue == 5) formatStringInfoSpace(sp, tech)
                else {
                    if (isWireless) formatStringInfoSpace(
                        sp, wireVol, wireCur, wirePwr, "\n", ct, tech
                    ) else formatStringInfoSpace(sp, ct, pwr, "\n", tech)
                }
            }
        } else ""
        val updateTime = if (isUpdateTime) {
            if (isSimple) formatDate("HH:mm:ss")
            else "${updateTimeStr}: " + formatDate("HH:mm:ss")
        } else ""

        val remoteViews =
            RemoteViews(BuildConfig.APPLICATION_ID, R.layout.layout_battery_notify_view)
        val info = formatStringInfoLine(batteryInfo, chargeInfo, updateTime)
        remoteViews.setTextViewText(R.id.battery_notify_tv, info)
        remoteViews.setTextViewTextSize(
            R.id.battery_notify_tv, TypedValue.COMPLEX_UNIT_SP, fontSize.toFloat()
        )
        val notify = Notification(context = context, channel = channel) {
            smallIcon(
                IconCompat.createWithResource(
                    module.resources, BuildConfig.APPLICATION_ID, batteryIcon
                )
            )
            contentTitle = "BatteryInfo"
            contentText = info
            customContentView = remoteViews
            customBigContentView = remoteViews
            autoCancel(false)
            ongoing(true)
        }
        notifyPoster = notify.asPoster().post(NOTIFY_ID)
    }

    /** 查询宿主充电信息字符串并解析为 Properties；宿主加载器缺失、查询失败或解析失败时返回空 Properties。 */
    private fun getChargeInfo(): Properties {
        val loader = hostClassLoader ?: run {
            YLog.error("StatusBarBatteryInfoNotify -> getChargeInfo hostClassLoader is null")
            return Properties()
        }
        return try {
            val queryChargeInfo = IChargerUtils(loader).let {
                if (oplusCharger == null) oplusCharger = it.getInstance()
                it.queryChargeInfo(oplusCharger)
            } ?: ""
//            YLog.d("getChargeInfo -> queryChargeInfo : $queryChargeInfo")
            Properties().apply {
                if (queryChargeInfo.isNotBlank()) load(StringReader(queryChargeInfo))
            }
        } catch (e: Exception) {
            YLog.error("StatusBarBatteryInfoNotify -> getChargeInfo", e)
            Properties()
        }
    }

    /** 从充电信息属性推导充电接口类型编码：1 交流、2 USB、4 无线，未插电返回 0。 */
    private fun getPlugType(properties: Properties): Int {
        if (properties.getBooleanProperty("chargerAcOnline")) {
            return 1
        }
        if (properties.getBooleanProperty("chargerUSBOnline")) {
            return 2
        }
        if (properties.getBooleanProperty("chargerWirelessOnline")) {
            return 4
        }
        return 0
    }

    /** 把非空片段用空格拼成一行文本。 */
    private fun formatStringInfoSpace(vararg info: String) = formatStringInfo(info.toList(), " ")
    /** 把片段用换行符分隔拼成多行文本；片段本身为 "\n" 时表示额外的强制换行。 */
    private fun formatStringInfoLine(vararg info: String) = formatStringInfo(info.toList(), "\n")
    /** 过滤空白片段并按分隔符拼接；遇到 "\n" 片段直接输出换行且不额外补分隔符。 */
    private fun formatStringInfo(infos: List<String>, text: String): String {
        var finalText = ""
        infos.forEachIndexed { index, it ->
            if (it != "\n") {
                if (it.isBlank()) return@forEachIndexed
                if (index > 0 && infos[index - 1] != "\n") finalText += text
            }
            finalText += it
        }
        return finalText
    }
}