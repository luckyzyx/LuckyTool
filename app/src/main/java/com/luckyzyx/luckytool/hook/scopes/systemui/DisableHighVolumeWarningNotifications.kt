package com.luckyzyx.luckytool.hook.scopes.systemui

import android.content.Context
import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.VariousClass
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog

/**
 * 禁用高音量警告通知：在 OplusPowerUI.start 结束后反注册音量广播接收器，
 * 使宿主不再弹出高音量提示通知。
 */
object DisableHighVolumeWarningNotifications : YukiBaseHooker() {
    /** 定位 VolumeReceiver 类并 hook OplusPowerUI.start，结束后注销该接收器 */
    override fun onHook() {
        //宿主音量广播接收器类，按版本取不同包名，用于按类型查找实例字段
        val volumeReceiver = VariousClass(
            "com.oplusos.systemui.notification.receiver.VolumeReceiver", //C12 C13
            "com.oplus.systemui.statusbar.receiver.VolumeReceiver" //C14 C15
        ).toClass()

        //Source OplusPowerUI
        VariousClass(
            "com.oplusos.systemui.notification.power.OplusPowerUI", //C12 C13
            "com.oplus.systemui.statusbar.notification.power.OplusPowerUI" //C14 C15
        ).toClass().resolve().apply {
            firstMethod { name = "start" }.hook {
                after {
                    //运行期按实例取 Context 与 VolumeReceiver，字段/方法缺失时安全跳过
                    val contextField = firstFieldOrNull { type = Context::class }
                        ?: firstFieldOrNull { type = Context::class; superclass() }
                    val context = contextField?.of(instance)?.get<Context>() ?: run {
                        YLog.error("DisableHighVolumeWarningNotifications context field not found")
                        return@after
                    }
                    val receiverField = firstFieldOrNull { type = volumeReceiver }
                        ?: firstFieldOrNull { name { it.contains("VolumeReceiver", true) } }
                    val mVolumeReceiver = receiverField?.of(instance)?.get<Any>() ?: run {
                        YLog.error("DisableHighVolumeWarningNotifications VolumeReceiver field not found")
                        return@after
                    }
                    val unregister = mVolumeReceiver.asResolver().firstMethodOrNull {
                        name = "unregister"; superclass()
                    }
                    if (unregister == null) {
                        YLog.error("DisableHighVolumeWarningNotifications unregister method not found")
                        return@after
                    }
                    unregister.invoke(context)
                }
            }
        }
    }
}