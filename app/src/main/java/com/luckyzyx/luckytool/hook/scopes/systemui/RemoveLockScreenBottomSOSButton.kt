package com.luckyzyx.luckytool.hook.scopes.systemui

import android.view.View
import androidx.core.view.isVisible
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.VariousClass
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog

/**
 * 移除锁屏底部的紧急呼叫（SOS）按钮。
 * 运行在 systemui 进程：按宿主版本依次尝试三组入口，命中其一即可隐藏按钮：
 * 1. disableShowEmergencyButton 拦截返回 true，直接禁用按钮显示；
 * 2. shouldUpdateEmergencyCallButton 执行前隐藏 mEmergencyButton 视图并跳过原更新逻辑；
 * 3. updateEmergencyCallButton 执行前把最后一个布尔参数置为 false。
 */
object RemoveLockScreenBottomSOSButton : YukiBaseHooker() {
    /** 安装紧急按钮隐藏钩子，按宿主提供的方法选择对应入口。 */
    override fun onHook() {
        //Source OplusEmergencyButtonControllExImpl
        VariousClass(
            "com.oplus.systemui.keyguard.OplusEmergencyButtonControllExImpl", //C13
            "com.oplus.keyguard.OplusEmergencyButtonExImpl" //C14 C15
        ).toClass().resolve().apply {
            // 优先走禁显判断；旧版本没有该方法时退到视图更新入口，再退到按钮刷新入口
            firstMethodOrNull { name = "disableShowEmergencyButton" }?.intercept { true } ?: firstMethodOrNull { name = "shouldUpdateEmergencyCallButton" }?.hook {
                before {
                    // 隐藏按钮视图后跳过原更新逻辑；字段缺失只记日志，不抛异常
                    val button = firstFieldOrNull { name = "mEmergencyButton" }?.of(instance)?.get<View>()
                    if (button == null) {
                        YLog.error("RemoveLockScreenBottomSOSButton: mEmergencyButton not found")
                    } else button.isVisible = false
                    result = true
                }
            } ?: firstMethodOrNull { name = "updateEmergencyCallButton" }?.hook {
                before {
                    // 最后一个参数是是否显示紧急按钮的开关，置 false 隐藏入口
                    lastArg().set(false)
                }
            } ?: YLog.error("RemoveLockScreenBottomSOSButton: no matched method, skip")
        }
    }
}