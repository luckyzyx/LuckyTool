package com.luckyzyx.luckytool.hook.scopes.systemui

import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.VariousClass
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog

/**
 * 允许长按通知后修改通知设置，运行在系统界面进程。
 * 拦截通知设置面板控制器中解析应用可修改性的方法，在宿主读取前把 isAppModifiable 字段置为 true；
 * 字段定位失败时记录日志并保持宿主原判断。
 */
object AllowLongPressNotificationModifiable : YukiBaseHooker() {
    /** 安装 hook：按版本候选定位通知设置控制器并拦截 resolve*Mode 系列方法 */
    override fun onHook() {
        //Source NotificationSettingsModel
        val scope = VariousClass(
            "com.oplusos.systemui.notification.settingspanel.NotificationSettingsModel", //C13
            "com.oplusos.systemui.notification.settingspanel.controller.NotificationController", //C13.1
            "com.oplus.systemui.statusbar.notification.settingspanel.controller.NotificationController" //C14
        ).toClassOrNull()?.resolve()
        if (scope == null) {
            YLog.debug("AllowLongPressNotificationModifiable 未找到宿主控制器类，跳过")
            return
        }
        scope.apply {
            firstMethod {
                name { it.startsWith("resolve") && it.contains("Mode") }
                parameterCount = 1
            }.hook {
                before {
                    // 运行期优先取实例字段，取不到再按调用参数对象取；都缺失时放行宿主原判断
                    val field = firstFieldOrNull { name = "isAppModifiable" }?.of(instance)
                        ?: firstArg().get()?.asResolver()?.firstFieldOrNull { name = "isAppModifiable" }
                    if (field == null) {
                        YLog.error("AllowLongPressNotificationModifiable 未找到 isAppModifiable 字段")
                        return@before
                    }
                    field.set(true)
                }
            }
        }
    }
}