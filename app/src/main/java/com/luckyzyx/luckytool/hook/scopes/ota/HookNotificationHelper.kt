package com.luckyzyx.luckytool.hook.scopes.ota

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import com.luckyzyx.luckytool.utils.ModulePrefs
import org.luckypray.dexkit.DexKitBridge

/**
 * 去除 OTA 安装成功通知的 hooker。
 *
 * 开关开启时拦截通知助手 NotificationHelper 中无参的 notifyInstallSuccess，
 * 让链式拦截直接返回 null 跳过原通知，从而不弹出安装成功提醒。
 */
class HookNotificationHelper(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

    /**
     * 读取「去除安装成功通知」开关，并用 DexKit 定位 NotificationHelper 类；
     * 仅在开关开启时继续查找并拦截 notifyInstallSuccess，定位失败时保持宿主原行为。
     */
    override fun onHook() {
        //是否去除安装成功通知，默认关闭
        val notifySuccess =
            preferences(ModulePrefs).getBoolean("remove_ota_notify_install_success", false)

        //Source NotificationHelper
        val notificationHelper = dexKitBridge.findClass {
            matcher {
//                addFieldForType(Context::class.java)
//                addFieldForType(Notification.Builder::class.java)
//                addFieldForType(NotificationManager::class.java)
                usingStrings(
                    "NotificationHelper",
                    "ota_notify_new_channel_id",
                    "ota_notify_new_channel_default_id"
                )
            }
        }.apply {
            checkDataList("NotificationHelper")
        }

        if (!notifySuccess) return

        // 通知成功方法无参数，按空参 + 方法体内字符串定位
        val notifyMethod = notificationHelper.findMethod {
            matcher {
                paramCount(0)
                usingStrings("notifyInstallSuccess")
            }
        }.apply {
            checkDataList("notifyInstallSuccess")
        }.singleOrNull() ?: return

        notifyMethod.className.toClass().resolve().apply {
            firstMethodOrNull {
                name = notifyMethod.methodName
                emptyParameters()
            }?.intercept { null }
                ?: YLog.error("HookNotificationHelper: notifyInstallSuccess not found")
        }
    }
}