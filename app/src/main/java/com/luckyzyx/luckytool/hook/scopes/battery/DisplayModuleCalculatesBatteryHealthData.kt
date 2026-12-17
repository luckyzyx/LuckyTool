package com.luckyzyx.luckytool.hook.scopes.battery

import android.annotation.SuppressLint
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.R
import com.luckyzyx.luckytool.utils.DeviceUtils.calcLocalHealth
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.filterNumber
import com.luckyzyx.luckytool.utils.safeOf

/**
 * 在电池健康度页面展示模块计算的健康度（电池管理/设置进程）。
 *
 * 拦截 BatteryHealthDataPreference 接收 View 的方法，在 after 阶段：
 * 1. 用户填写了自定义百分比时，把容量 TextView 的文案改为该百分比；
 * 2. 开启展示开关时，在容量说明与数值后追加 LuckyTool 本地换算的健康度。
 */
object DisplayModuleCalculatesBatteryHealthData : YukiBaseHooker() {

    /**
     * 装载电池健康度展示 hook：读取模块偏好并在偏好项绑定方法执行后改写文案。
     * 容量数值 TextView 缺失时只记录日志并跳过，不影响宿主原有展示。
     */
    @SuppressLint("SetTextI18n", "DiscouragedApi")
    override fun onHook() {
        // 用户自定义的健康度百分比字符串，"None" 表示未填写
        val customCalcData =
            preferences(ModulePrefs).getString("customize_battery_health_data_percentage", "None")
        // 是否展示模块换算出的健康度
        val showCalcData =
            preferences(ModulePrefs).getBoolean("display_module_calculates_battery_health_data", false)

        //Source BatteryHealthDataPreference
        "com.oplus.powermanager.fuelgaue.BatteryHealthDataPreference".toClass().resolve().apply {
            firstMethod { parameters(View::class) }.hook {
                after {
                    val view = firstArg().get<View>() ?: return@after
                    val context = view.context
                    val contentView = view.findViewById<TextView>(
                        view.resources.getIdentifier(
                            "max_capacity_content",
                            "id", this@DisplayModuleCalculatesBatteryHealthData.packageName
                        )
                    ) ?: return@after
                    // 运行期使用 *OrNull 查找，字段缺失只记录日志并跳过，避免异常逃逸到宿主
                    val dataView = firstFieldOrNull { type = TextView::class }?.of(instance)
                        ?.get<TextView>()
                    if (dataView == null) {
                        YLog.error("DisplayModuleCalculatesBatteryHealthData dataView missing")
                        return@after
                    }
                    if (customCalcData.filterNumber.isNotEmpty()) {
                        dataView.text = "${customCalcData.filterNumber}%"
                    }
                    if (showCalcData) {
                        val health = context.calcLocalHealth(true)
                        val tips = safeOf(" Calc") {
                            module.resources.getString(R.string.display_module_calculates_battery_health_data_tips)
                        }
                        contentView.apply {
                            layoutParams?.width = ViewGroup.LayoutParams.WRAP_CONTENT
                            gravity = Gravity.START
                            // 只在单行文案时追加说明，避免重复换行
                            if(text.lines().size == 1) {
                                text = "$text\n\nLuckyTool$tips"
                            }
                        }
                        dataView.apply {
                            layoutParams?.width = ViewGroup.LayoutParams.WRAP_CONTENT
                            gravity = Gravity.END
                            if(text.lines().size == 1) {
                                text = "$text\n\n${health}%"
                            }
                        }
                    }
                }
            }
        }
    }
}