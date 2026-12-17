package com.luckyzyx.luckytool.hook.scopes.android

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.utils.ModulePrefs

/**
 * 应用被强行停止后保留其通知。
 * 运行在 system_server 的通知管理流程中：开关开启时，宿主在强制停止场景判断是否保留通知的入口
 * 被改为返回 true，通知不再随应用停止被清除；开关关闭时放行原实现。
 */
object EnableKeepNotificationWhenAppStop : YukiBaseHooker() {

    /** 读取开关并拦截强制停止时的通知保留判定，命中强制停止原因码时保留通知。 */
    override fun onHook() {
        var isEnable =
            preferences(ModulePrefs).getBoolean("enable_keep_notification_when_app_stop", false)
        dataChannel.wait<Boolean>("enable_keep_notification_when_app_stop") { isEnable = it }

        //Source NotificationManagerService -> cancelAllNotificationsInt
        //Source OplusNotificationManagerServiceExtImpl -> shouldKeepNotifcationWhenForceStop
        //Source OplusNotificationCommonPolicy -> shouldKeepNotifcationWhenForceStop
        "com.android.server.notification.OplusNotificationManagerServiceExtImpl".toClass().resolve()
            .apply {
                firstMethod { name = "shouldKeepNotifcationWhenForceStop" }.hook {
                    before {
                        if (!isEnable) return@before
                        val reason = lastArg().get<Int>() ?: 0
                        //10020/10021 为强制停止相关原因码，命中时要求宿主保留通知
                        if (reason == 10020 || reason == 10021) result = true
                    }
                }
            }
    }
}