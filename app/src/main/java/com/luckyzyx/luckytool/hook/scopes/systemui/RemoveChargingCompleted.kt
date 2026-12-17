package com.luckyzyx.luckytool.hook.scopes.systemui

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.VariousClass
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker

/**
 * 去除充电完成提示弹窗。
 * 运行在 systemui 进程：拦截 OplusPowerNotificationWarnings.showChargeErrorDialog，参数 type 为 7
 * （充电完成）时把结果置空跳过弹窗；其它 type 保持宿主原行为。
 */
object RemoveChargingCompleted : YukiBaseHooker() {
    /** 按版本类名依次尝试定位宿主类，并拦截充电完成对应的弹窗入口。 */
    override fun onHook() {
        //Source OplusPowerNotificationWarnings
        VariousClass(
            "com.coloros.systemui.notification.power.ColorosPowerNotificationWarnings", //A11
            "com.oplusos.systemui.notification.power.OplusPowerNotificationWarnings",
            "com.oplus.systemui.statusbar.notification.power.OplusPowerNotificationWarnings" //C14
        ).toClass().resolve().apply {
            // 参数 type=7 表示充电完成提示，置空结果跳过弹窗；其余类型原样放行
            firstMethod { name = "showChargeErrorDialog";parameterCount = 1 }.hook {
                before {
                    if ((firstArg().get<Int>() ?: 0) == 7) result = null
                }
            }
        }
    }
}