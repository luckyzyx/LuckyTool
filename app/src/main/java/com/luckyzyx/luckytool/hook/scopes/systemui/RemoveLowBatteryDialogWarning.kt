package com.luckyzyx.luckytool.hook.scopes.systemui

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.VariousClass
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker

/**
 * 移除低电量警告对话框与提示。
 * 运行在 systemui 进程：对 OplusPowerNotificationWarnings 的三处入口按需拦截：
 * createSavePowerDialog / createSuperSavePowerDialog 返回 null 跳过省电对话框创建，
 * showLowBatteryWarning 返回 false 跳过低电量警告显示。
 */
object RemoveLowBatteryDialogWarning : YukiBaseHooker() {
    /** 分别拦截两个省电对话框创建方法与低电量提示方法；方法缺失时保持宿主原逻辑。 */
    override fun onHook() {
        //Source OplusPowerNotificationWarnings
        VariousClass(
            "com.oplusos.systemui.notification.power.OplusPowerNotificationWarnings", //C13
            "com.oplus.systemui.statusbar.notification.power.OplusPowerNotificationWarnings" //C14
        ).toClass().resolve().apply {
            // 三个入口用 OrNull 分别容错，某个版本缺少其中一项时不影响其余拦截
            firstMethodOrNull { name = "createSavePowerDialog" }?.intercept { null }
            firstMethodOrNull { name = "createSuperSavePowerDialog" }?.intercept { null }
            firstMethodOrNull { name = "showLowBatteryWarning" }?.intercept { false }
        }
    }
}