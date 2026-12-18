package com.luckyzyx.luckytool.hook.scopes.uiengine

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.utils.A14
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.SDK

/**
 * 切换 AOD 通知图标的样式（SystemUI 进程）。
 *
 * 拦截 EGView 的机型形态判定，按偏好把宿主判断强制成标准形态或平板形态，
 * 从而让 AOD 通知图标使用对应的一套布局；未设置时走宿主原实现。
 */
object SetAodNotificationIconStyle : YukiBaseHooker() {

    /** 读取样式偏好并拦截 ProductFlavorOption 的机型判定方法。 */
    override fun onHook() {
        val mode = preferences(ModulePrefs).getString("set_aod_notification_icon_style", "0")
        // 0 表示不启用，直接跳过，避免无谓地 hook 宿主类
        if (mode == "0") return

        //Source ProductFlavorOption
        "com.oplus.egview.util.ProductFlavorOption".toClass().resolve().apply {
            // Android 14 起宿主把方法名从 isFlavorTwoDevice 改成了 isFlavorTwoDeviceExp
            firstMethod {
                name = if (SDK >= A14) "isFlavorTwoDeviceExp" else "isFlavorTwoDevice"
            }.intercept {
                when (mode) {
                    // 强制按两屏机型处理，使用对应图标样式
                    "1" -> true
                    // 强制按非两屏机型处理
                    "2" -> false
                    // 未知配置保留宿主判断
                    else -> proceed()
                }
            }
        }
    }
}