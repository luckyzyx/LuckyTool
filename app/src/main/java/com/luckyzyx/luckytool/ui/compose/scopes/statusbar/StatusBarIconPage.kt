package com.luckyzyx.luckytool.ui.compose.scopes.statusbar

import com.luckyzyx.luckytool.R
import com.luckyzyx.luckytool.ui.compose.PageSpec
import com.luckyzyx.luckytool.utils.A13
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.SDK
import com.luckyzyx.luckytool.utils.getOSVersionCode

/**
 * 状态栏图标页：Wi-Fi、移动数据、蓝牙与其他状态栏图标的显示开关，以及图标排序子页入口
 * （写入 com.android.systemui）。
 * 每项都显式声明键、默认值与条件可见性（osCode = getOSVersionCode 判 OS 版本、
 * SDK = Android API 级别）；标了 notify 的项写值后经 sendPrefsValue("com.android.systemui") 通知宿主。
 */
object StatusBarIconPage {

    /** 页面配置：页面键、偏好文件、SystemUI 作用域及重启入口。 */
    val spec = PageSpec(
        pageKey = "statusbar_icon",
        prefsName = ModulePrefs,
        packName = "com.android.systemui",
        scopes = arrayOf("com.android.systemui"),
        restartEnabled = true,
    ) {
        val c = requireNotNull(context) { "PageScreen 未注入 Context" }
        val osCode = getOSVersionCode
        // 图标位置排序：拖拽列表有 50 项，单独成页（开关与列表都在该页），这里只留入口行
        group(title = c.getString(R.string.statusbar_icon_order)) {
            page(
                title = c.getString(R.string.statusbar_icon_order),
                target = StatusBarIconOrderPage.PAGE_KEY,
                summary = c.getString(R.string.statusbar_icon_order_enable_summary),
            )
        }
        // WIFI
        group(title = c.getString(R.string.StatusBarWIFIIcon)) {
            switch(
                key = "remove_wifi_data_inout",
                title = c.getString(R.string.remove_wifi_data_inout),
            )
            if (osCode >= 34) {
// ColorOS 15.0.0 起支持强制显示 Wi-Fi 标准标识
                switch(
                    key = "force_display_wifi_standard",
                    title = c.getString(R.string.force_display_wifi_standard),
                    summary = c.getString(R.string.force_display_wifi_standard_summary),
                )
            }
        }
        // 移动数据
        group(title = c.getString(R.string.StatusBarMobileDataIcon)) {
            switch(
                key = "remove_mobile_data_inout",
                title = c.getString(R.string.remove_mobile_data_inout),
            )
            switch(
                key = "remove_mobile_data_type",
                title = c.getString(R.string.remove_mobile_data_type),
            )
            switch(
                key = "hide_non_network_card_icon",
                title = c.getString(R.string.hide_non_network_card_icon),
                notify = true,
            )
            if (osCode < 34) {
                // 仅旧版系统使用 2x2 信号标签的隐藏项
                switch(
                    key = "hide_inactive_signal_labels_gen2x2",
                    title = c.getString(R.string.hide_inactive_signal_labels_gen2x2),
                )
            }
            switch(
                key = "hide_nosim_noservice",
                title = c.getString(R.string.hide_nosim_noservice),
                notify = true,
            )
        }
        // 蓝牙
        group(title = c.getString(R.string.StatusBarBluetoothIcon)) {
            switch(
                key = "hide_icon_when_bluetooth_not_connected",
                title = c.getString(R.string.hide_icon_when_bluetooth_not_connected),
                notify = true,
            )
            if (state.getBoolean("hide_icon_when_bluetooth_not_connected", false)) {
                // 仅开启未连接隐藏蓝牙图标后，才提供忽略可穿戴设备的例外开关
                switch(
                    key = "hide_bluetooth_icon_ignore_wearables",
                    title = c.getString(R.string.hide_bluetooth_icon_ignore_wearables),
                    summary = c.getString(R.string.hide_bluetooth_icon_ignore_wearables_summary),
                    notify = true,
                )
            }
        }
        // 其他
        group(title = c.getString(R.string.StatusBarOtherIcon)) {
            switch(
                key = "remove_high_performance_mode_icon",
                title = c.getString(R.string.remove_high_performance_mode_icon),
            )
            switch(
                key = "remove_statusbar_securepayment_icon",
                title = c.getString(R.string.remove_statusbar_securepayment_icon),
            )
            switch(
                key = "remove_green_dot_privacy_prompt",
                title = c.getString(R.string.remove_green_dot_privacy_prompt),
            )
            switch(
                key = "remove_system_prompt_icon",
                title = c.getString(R.string.remove_system_prompt_icon),
                summary = c.getString(R.string.remove_system_prompt_icon_summary),
            )
            // 仅 osCode in 30..33 的系统版本提供该图标背景透明度调节
            if (osCode in 30..33) {
                slider(
                    key = "custom_fluid_cloud_icon_background_transparency",
                    title = c.getString(R.string.custom_fluid_cloud_icon_background_transparency),
                    valueRange = -1..10,
                    default = -1,
                    notify = true,
                )
            }
            // 图标状态
            if (SDK <= A13) {
                // Android 13 及以下才提供小图标垂直居中开关
                group(title = c.getString(R.string.StatusBarSmallIconStatus)) {
                    switch(
                        key = "status_bar_icon_vertical_center",
                        title = c.getString(R.string.status_bar_icon_vertical_center),
                    )
                }
            }
        }
    }
}