package com.luckyzyx.luckytool.hook.scopes.systemui

import android.view.OplusWindowManager
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.VariousClass
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog

/**
 * 人脸解锁通知触发后补充唤醒屏幕，运行在系统界面进程。
 * 拦截 WakeupScreenHelper.powerOnScreen 的原实现，在其执行完成后调用
 * OplusWindowManager.requestKeyguard 触发电源键唤醒流程。
 */
object AutoWakeUpFaceUnlockNotification : YukiBaseHooker() {
    /** 安装 hook：在 powerOnScreen 执行完成后请求唤醒屏幕 */
    override fun onHook() {
        //Source WakeupScreenHelper
        VariousClass(
            "com.oplusos.systemui.notification.helper.WakeupScreenHelper", //C12.1
            "com.oplus.systemui.statusbar.notification.helper.WakeupScreenHelper", //C13
            "com.oplus.systemui.notification.interruption.wakeup.WakeupScreenHelper" //C14 C15
        ).toClass().resolve().apply {
            firstMethod { name = "powerOnScreen" }.hook {
                after {
                    // 请求唤醒失败不应影响宿主通知流程，仅记录日志
                    runCatching {
                        OplusWindowManager().requestKeyguard("android.policy:POWER")
                    }.onFailure {
                        YLog.error("AutoWakeUpFaceUnlockNotification 请求唤醒屏幕失败", it)
                    }
                }
            }
        }
    }
}