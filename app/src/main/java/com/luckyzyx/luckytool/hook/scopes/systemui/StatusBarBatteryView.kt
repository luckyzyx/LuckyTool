package com.luckyzyx.luckytool.hook.scopes.systemui

import android.graphics.Typeface
import android.util.TypedValue
import android.widget.TextView
import com.highcapable.betterandroid.ui.extension.view.textToString
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.hookAll
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.getOSVersionCode
import com.luckyzyx.luckytool.utils.safeOfNull

/**
 * 状态栏电量文字的样式定制。
 *
 * 支持去掉百分号、自定义字体（常规/加粗）与字号，并可选应用到电池图标内的文字。
 * Android 11 起与更早系统使用不同的宿主视图类，由入口 hooker 按版本装载对应实现。
 */
object StatusBarBatteryView : YukiBaseHooker() {

    /** 读取系统版本并装载电池文字样式实现：Android 11 起走新管线，更早走 C13 实现。 */
    override fun onHook() {
        val osCode = getOSVersionCode
        if (osCode >= 30) loadHooker(StatusBarPowerStyle)
        else loadHooker(StatusBarPowerStyleC13)
    }

    /**
     * Android 11 起的状态栏电池文字样式。
     *
     * 在 BatteryViewBinder 各绑定方法执行完后统一处理其中的 TextView，并屏蔽宿主的字体设置，
     * 避免宿主方法把自定义字体覆盖回默认值。
     */
    object StatusBarPowerStyle : YukiBaseHooker() {

        /** 日志统一前缀 */
        private const val TAG = "StatusBarPowerStyle"

        /** 在电池视图绑定方法之后调整百分比文字样式，并拦截宿主的字体设置。 */
        override fun onHook() {
            val removePercent =
                preferences(ModulePrefs).getBoolean("remove_statusbar_battery_percent", false)
            val userTypeface =
                preferences(ModulePrefs).getBoolean("statusbar_power_user_typeface", false)
            val useBoldFont =
                preferences(ModulePrefs).getBoolean("statusbar_power_use_bold_font_style", false)
            val customFontSize = preferences(ModulePrefs).getInt("statusbar_power_font_size", 0)
            val applyToIcon =
                preferences(ModulePrefs).getBoolean("statusbar_power_apply_to_battery_icon", false)

            //Source BatteryViewBinder
            "com.oplus.systemui.statusbar.pipeline.battery.ui.binder.BatteryViewBinder".toClass()
                .resolve().apply {
                    method {
                        name {
                            it in setOf(
                                "bind\$initView",
                                "updateText",
                                "bind\$updateOldHorizontal",
                                "bind\$updateOldHorizontalViewContent",
                                "bind\$updatePercentOutView",
                                "bind\$updateBatteryIconStyle"
                            )
                        }
                    }.hookAll {
                        after {
                            // 绑定方法拿到的 TextView 已带上最新文本，逐个套用样式
                            args.filterIsInstance<TextView>().forEach { view ->
                                view.handBatteryTextView(
                                    removePercent,
                                    userTypeface,
                                    useBoldFont,
                                    customFontSize,
                                    applyToIcon
                                )
                            }
                        }
                    }
                }

            //Source StatBatteryMeterView
            "com.oplus.systemui.statusbar.pipeline.battery.ui.view.StatBatteryMeterView".toClass()
                .resolve().apply {
                    (firstMethodOrNull { name = "setTextTypeface" }
                        ?: firstMethod { name = "setFontTypeface" }).intercept { if (userTypeface) null else proceed() }
                }
        }
    }

    /**
     * Android 10 及以下的状态栏电池文字样式。
     *
     * 在 StatBatteryMeterView 刷新百分比文字后处理图标与百分比两个 TextView。
     */
    object StatusBarPowerStyleC13 : YukiBaseHooker() {

        /** 日志统一前缀 */
        private const val TAG = "StatusBarPowerStyleC13"

        /** 在配置变化与百分比刷新之后应用文字样式。 */
        override fun onHook() {
            val removePercent =
                preferences(ModulePrefs).getBoolean("remove_statusbar_battery_percent", false)
            val userTypeface =
                preferences(ModulePrefs).getBoolean("statusbar_power_user_typeface", false)
            val useBoldFont =
                preferences(ModulePrefs).getBoolean("statusbar_power_use_bold_font_style", false)
            val customFontSize = preferences(ModulePrefs).getInt("statusbar_power_font_size", 0)
            val applyToIcon =
                preferences(ModulePrefs).getBoolean("statusbar_power_apply_to_battery_icon", false)

            //Source StatBatteryMeterView
            "com.oplusos.systemui.statusbar.widget.StatBatteryMeterView".toClass().resolve().apply {
                firstMethod { name = "onConfigChanged" }.hook {
                    after {
                        // 配置变化后宿主会重算文字，这里主动刷新一次；方法缺失时跳过
                        firstMethodOrNull { name = "updatePercentText" }?.of(instance)?.invoke()
                            ?: YLog.debug("$TAG updatePercentText not found")
                    }
                }
                firstMethod { name = "updatePercentText" }.hook {
                    after {
                        // 运行期回调里按 *OrNull 取视图：宿主版本没有对应字段时跳过该视图
                        if (applyToIcon) {
                            firstFieldOrNull { name = "batteryPercentView" }?.of(instance)
                                ?.get<TextView>()?.handBatteryTextView(
                                    removePercent, userTypeface, useBoldFont, customFontSize, true
                                ) ?: YLog.debug("$TAG batteryPercentView not found")
                        }
                        firstFieldOrNull { name = "batteryPercentText" }?.of(instance)
                            ?.get<TextView>()?.handBatteryTextView(
                                removePercent,
                                userTypeface,
                                useBoldFont,
                                customFontSize,
                                applyToIcon
                            ) ?: YLog.debug("$TAG batteryPercentText not found")
                    }
                }
            }
        }
    }

    /**
     * 按视图资源 id 决定是否处理该电池文字视图，并应用去百分号、字体与字号设置。
     *
     * @param removePercent 是否去掉文本里的百分号
     * @param userTypeface 是否替换为自定义字体（常规 / 加粗）
     * @param useBoldFont 替换字体时是否使用加粗
     * @param customFontSize 自定义字号，0 表示使用默认 12dp
     * @param applyToIcon 是否连电池图标内的 battery_text 一起处理
     */
    fun TextView.handBatteryTextView(
        removePercent: Boolean, userTypeface: Boolean, useBoldFont: Boolean,
        customFontSize: Int, applyToIcon: Boolean
    ) {
        // 只处理电池百分比文字与可选的图标内文字，其它电池视图不碰
        val entryName = safeOfNull { resources.getResourceEntryName(id) }
        when (entryName) {
            "battery_text" -> if (!applyToIcon) return

            "battery_percentage_view" -> {}
            else -> return
        }
        if (removePercent) text = textToString().replace("%", "")
        if (userTypeface) {
            typeface = if (useBoldFont) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            setTextSize(
                TypedValue.COMPLEX_UNIT_DIP,
                if (customFontSize == 0) 12F else customFontSize.toFloat() * 2
            )
        }
    }
}