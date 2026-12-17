package com.luckyzyx.luckytool.hook.scopes.systemui

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.VariousClass
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.A14
import com.luckyzyx.luckytool.utils.SDK

/**
 * 显示充电时的充电动画光环。
 *
 * 构造 WiredChargingRippleController 后打开 rippleEnabled 开关；Android 14 以下再让 FeatureFlags 报告已启用。
 */
object ShowChargingRipple : YukiBaseHooker() {

    /** 日志统一前缀 */
    private const val TAG = "ShowChargingRipple"

    /** 拦截充电光环控制器的构造初始化与 Android 14 以下的功能开关查询。 */
    override fun onHook() {
        //Source WiredChargingRippleController -> flag_charging_ripple
        VariousClass(
            "com.android.systemui.statusbar.charging.WiredChargingRippleController", //C13
            "com.android.systemui.charging.WiredChargingRippleController" //C14
        ).toClass().resolve().apply {
            firstConstructor().hook {
                after {
                    // 字段缺失直接跳过，保持宿主默认的开关值
                    val rippleEnabled = firstFieldOrNull { name = "rippleEnabled" }
                        ?: run {
                            YLog.debug("$TAG rippleEnabled not found")
                            return@after
                        }
                    rippleEnabled.of(instance).set(true)
                }
            }

        }
        if (SDK >= A14) return
        //Source FeatureFlags -> flag_charging_ripple
        "com.android.systemui.statusbar.FeatureFlags".toClass().resolve().apply {
            firstMethod { name = "isChargingRippleEnabled" }.intercept { true }
        }
    }
}