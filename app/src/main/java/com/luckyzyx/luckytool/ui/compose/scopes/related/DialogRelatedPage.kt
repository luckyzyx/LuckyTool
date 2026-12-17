package com.luckyzyx.luckytool.ui.compose.scopes.related

import com.luckyzyx.luckytool.R
import com.luckyzyx.luckytool.ui.compose.PageSpec
import com.luckyzyx.luckytool.utils.A13
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.SDK
import com.luckyzyx.luckytool.utils.getOSVersionCode

/**
 * 悬浮窗/对话框页：重复悬浮窗、低电量、USB 连接、无障碍等系统对话框的屏蔽开关
 * （写入 com.android.systemui 与 com.oplus.exsystemservice，部分条目按 getOSVersionCode 门控）。
 */
object DialogRelatedPage {

    /**
     * 页面声明：注册键 dialog_related，宿主为 com.android.systemui，作用域覆盖 systemui、exsystemservice 与 subsys；
     * 开启重启作用域菜单，DSL 按 OS 版本与 Android SDK 筛选屏蔽类开关。
     */
    val spec = PageSpec(
        pageKey = "dialog_related",
        prefsName = ModulePrefs,
        packName = "com.android.systemui",
        scopes = arrayOf("com.android.systemui", "com.oplus.exsystemservice", "com.oplus.subsys"),
        restartEnabled = true,
    ) {
        val c = requireNotNull(context) { "PageScreen 未注入 Context" }
        // 重复悬浮窗屏蔽只在 OS 26 及以上提供
        if (getOSVersionCode >= 26) {
            switch(
                key = "disable_duplicate_floating_window",
                title = c.getString(R.string.disable_duplicate_floating_window),
                summary = c.getString(R.string.disable_duplicate_floating_window_summary),
            )
        }
        switch(
            key = "remove_low_battery_dialog_warning",
            title = c.getString(R.string.remove_low_battery_dialog_warning),
            summary = c.getString(R.string.remove_low_battery_dialog_warning_summary),
        )
        switch(
            key = "remove_usb_connect_dialog",
            title = c.getString(R.string.remove_usb_connect_dialog),
            summary = c.getString(R.string.remove_usb_connect_dialog_summary),
        )
        // 访问设备日志对话框屏蔽只在 Android 13 及以上提供
        if (SDK >= A13) {
            switch(
                key = "remove_access_device_log_dialog",
                title = c.getString(R.string.remove_access_device_log_dialog),
            )
        }
        switch(
            key = "remove_start_recording_or_casting_dialog",
            title = c.getString(R.string.remove_start_recording_or_casting_dialog),
        )
        switch(
            key = "remove_anti_root_dialog",
            title = c.getString(R.string.remove_anti_root_dialog),
            summary = c.getString(R.string.remove_anti_root_dialog_summary),
        )
        switch(
            key = "force_show_toast_icon",
            title = c.getString(R.string.force_show_toast_icon),
        )
        switch(
            key = "disable_vpn_monitor_dialog",
            title = c.getString(R.string.disable_vpn_monitor_dialog),
            summary = c.getString(R.string.need_restart_scope),
        )
        // 无障碍警告对话框屏蔽只在 OS 38 及以上提供
        if (getOSVersionCode >= 38) {
            switch(
                key = "disable_accessibility_warning_dialog",
                title = c.getString(R.string.disable_accessibility_warning_dialog),
                summary = "BottomSheet + Dialog",
            )
        }
    }
}