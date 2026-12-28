package com.luckyzyx.luckytool.ui.compose.scopes.statusbar

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.core.graphics.toColorInt
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.luckyzyx.luckytool.R
import com.luckyzyx.luckytool.ui.compose.PageSpec
import com.luckyzyx.luckytool.ui.compose.components.ColorPickerDialog
import com.luckyzyx.luckytool.ui.compose.components.DialogHost
import com.luckyzyx.luckytool.ui.compose.components.PrefColorPreview
import com.luckyzyx.luckytool.ui.compose.components.PrefRow
import com.luckyzyx.luckytool.ui.compose.components.PrefRowInset
import com.luckyzyx.luckytool.utils.A13
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.SDK
import com.luckyzyx.luckytool.utils.arraySummaryLine
import com.luckyzyx.luckytool.utils.getOSVersionCode
import com.luckyzyx.luckytool.utils.isZh

/**
 * 控制中心页：SystemUI 控制中心的时钟 / 网速 / 进度条等开关与取值。
 * 每项都显式声明键、默认值与条件可见性（osCode = getOSVersionCode 判 OS 版本、
 * SDK = Android API 级别），写值后经 sendPrefsValue("com.android.systemui") 通知宿主。
 * 进度百分比颜色这一项用 custom 渲染：点击弹 Compose ui/components/ColorPickerDialog，
 * 以 #AARRGGBB 十六进制字符串存储（默认 "#FFFFFFFF" 即不透明白），选色后经 sendValue 通知 SystemUI。
 */
object StatusBarControlCenterPage {

    /** 控制中心进度百分比文字颜色在偏好中的键，值为 #AARRGGBB 字符串 */
    private const val PROGRESS_COLOR_KEY = "custom_control_center_progress_percent_color"

    /** 页面配置：页面键、偏好文件、SystemUI 作用域及重启入口。 */
    val spec = PageSpec(
        pageKey = "statusbar_control_center",
        prefsName = ModulePrefs,
        packName = "com.android.systemui",
        scopes = arrayOf("com.android.systemui"),
        restartEnabled = true,
    ) {
        val c = requireNotNull(context) { "PageScreen 未注入 Context" }
        val osCode = getOSVersionCode
        // 时钟相关
        group(title = c.getString(R.string.ControlCenter_Clock_Related)) {
            if (osCode >= 34) {
                switch(
                    key = "remove_control_center_clock_view",
                    title = c.getString(R.string.remove_control_center_clock_view),
                )
            }
            switch(
                key = "control_center_clock_show_second",
                title = c.getString(R.string.control_center_clock_show_second),
            )
            list(
                key = "statusbar_control_center_clock_red_one_mode",
                title = c.getString(R.string.statusbar_control_center_clock_red_one_mode),
                entries = c.resources.getStringArray(R.array.statusbar_control_center_clock_red_one_mode_entries),
                entryValues = arrayOf("0", "1", "2"),
                default = "0",
                summary = c.getString(R.string.current_mode) + ": %s",
                notify = true,
            )
            if (SDK >= A13) {
                // Android 13 起提供时钟冒号样式配置
                list(
                    key = "statusbar_control_center_clock_colon_style",
                    title = c.getString(R.string.statusbar_control_center_clock_colon_style),
                    entries = c.resources.getStringArray(R.array.statusbar_control_center_clock_colon_style_entries),
                    entryValues = arrayOf("0", "1", "2"),
                    default = "0",
                    summary = c.getString(R.string.current_mode) + ": %s",
                    notify = true,
                )
            }
            switch(
                key = "remove_control_center_date_comma",
                title = c.getString(R.string.remove_control_center_date_comma),
                notify = true,
            )
            if (isZh(c)) {
                // 中文区域设置下才展示农历与日期滚动相关选项
                switch(
                    key = "statusbar_control_center_date_show_lunar",
                    title = c.getString(R.string.statusbar_control_center_date_show_lunar),
                    notify = true,
                )
            }
            if (SDK >= A13 && isZh(c)) {
                // 中文且 Android 13 起可关闭日期文字滚动
                switch(
                    key = "statusbar_control_center_date_disable_text_scroll",
                    title = c.getString(R.string.statusbar_control_center_date_disable_text_scroll),
                    notify = true,
                )
            }
            if (SDK >= A13 && isZh(c) && state.getBoolean(
                    "statusbar_control_center_date_show_lunar",
                    false
                )
            ) {
                // 开启农历显示后才提供水平排列修正模式
                list(
                    key = "statusbar_control_center_date_set_display_mode_horizontal",
                    title = c.getString(R.string.statusbar_control_center_date_set_display_mode_horizontal),
                    entries = c.resources.getStringArray(R.array.statusbar_control_center_date_fix_lunar_horizontal_entries),
                    entryValues = arrayOf("0", "1", "2"),
                    default = "0",
                    summary = c.getString(R.string.current_mode) + ": %s",
                    notify = true,
                )
            }
            if (osCode >= 38) {
                switch(
                    key = "remove_control_center_carriers",
                    title = c.getString(R.string.remove_control_center_carriers),
                )
            }
        }
        // 通知中心
        group(title = c.getString(R.string.ControlCenterNotificationCenter)) {
            if (osCode >= 40) {
                switch(
                    key = "center_notification_center_header_datetime",
                    title = c.getString(R.string.center_notification_center_header_datetime),
                )
            }
            if (osCode >= 23) {
                switch(
                    key = "enable_notification_side_spacing",
                    title = c.getString(R.string.enable_notification_side_spacing),
                )
            }
            if (state.getBoolean("enable_notification_side_spacing", false)) {
                // 开启通知侧边间距后才显示垂直与水平间距滑条
                if (osCode >= 23) {
                    slider(
                        key = "custom_notification_side_spacing_vertical",
                        title = c.getString(R.string.custom_notification_side_spacing_vertical),
                        valueRange = -30..30,
                        default = 0,
                        notify = true,
                    )
                    slider(
                        key = "custom__notification_side_spacing_horizontal",
                        title = c.getString(R.string.custom__notification_side_spacing_horizontal),
                        valueRange = -30..30,
                        default = 0,
                        notify = true,
                    )
                }
            }
            if (osCode < 30) {
                switch(
                    key = "enable_notification_importance_classification",
                    title = c.getString(R.string.enable_notification_importance_classification),
                )
            }
            if (osCode in 30..33) {
                // 仅该版本区间提供通知背景透明度与背景模糊开关
                slider(
                    key = "custom_notification_background_transparency",
                    title = c.getString(R.string.custom_notification_background_transparency),
                    valueRange = -1..10,
                    default = -1,
                    summary = c.getString(R.string.force_enable_systemui_blur_feature_tips),
                    notify = true,
                )
                switch(
                    key = "enable_notification_background_blur_effect",
                    title = c.getString(R.string.enable_notification_background_blur_effect),
                    summary = arraySummaryLine(
                        c.getString(R.string.force_enable_systemui_blur_feature_tips),
                        c.getString(R.string.force_enable_systemui_blur_feature_tips_2)
                    ),
                    notify = true,
                )
            }
            switch(
                key = "remove_notification_cleanup_button",
                title = c.getString(R.string.remove_notification_cleanup_button),
            )
            // 滑动条相关
            if (osCode in 26..33) {
                group(title = c.getString(R.string.ControlCenter_Silder_Related)) {
                    slider(
                        key = "custom_control_center_silder_transparency",
                        title = c.getString(R.string.custom_control_center_silder_transparency),
                        valueRange = -1..10,
                        default = -1,
                    )
                }
            }
        }
        // UI相关
        group(title = c.getString(R.string.ControlCenter_UI_Related)) {
            if (osCode >= 31) {
                list(
                    key = "set_control_center_volume_seekbar_mode",
                    title = c.getString(R.string.set_control_center_volume_seekbar_mode),
                    entries = c.resources.getStringArray(R.array.set_control_center_volume_seekbar_mode_entries),
                    entryValues = arrayOf("0", "1", "2"),
                    default = "0",
                    summary = c.getString(R.string.current_mode) + ": %s",
                )
            }
            switch(
                key = "enable_control_center_progress_percent_display",
                title = c.getString(R.string.enable_control_center_progress_percent_display),
            )
            if (state.getBoolean("enable_control_center_progress_percent_display", false)) {
                // 百分比显示开启后才允许配置文字颜色
                custom(
                    key = PROGRESS_COLOR_KEY,
                    title = c.getString(R.string.custom_control_center_progress_percent_color),
                ) {
                    val hex by state.stringFlow(PROGRESS_COLOR_KEY, "#FFFFFFFF")
                        .collectAsStateWithLifecycle()
                    val color = remember(hex) {
                        try {
                            Color(hex.toColorInt())
                        } catch (_: Throwable) {
                            // 历史颜色值解析失败时用透明色兜底，避免组合崩溃
                            Color.Transparent
                        }
                    }
                    var showPicker by remember { mutableStateOf(false) }
                    PrefRowInset {
                        PrefRow(
                            title = stringResource(R.string.custom_control_center_progress_percent_color),
                            summary = stringResource(R.string.current_color, hex),
                            trailing = {
                                PrefColorPreview(color = color)
                            },
                            onClick = { showPicker = true },
                        )
                    }
                    DialogHost(visible = showPicker) {
                        ColorPickerDialog(
                            initialHex = hex,
                            onDismiss = { showPicker = false },
                            onColorSelected = { _, newHex ->
                                state.set(PROGRESS_COLOR_KEY, newHex)
                                sendValue(PROGRESS_COLOR_KEY, newHex)
                                showPicker = false
                            },
                        )
                    }
                }
            }
            if (osCode >= 34) {
                switch(
                    key = "remove_control_center_edit_button",
                    title = c.getString(R.string.remove_control_center_edit_button),
                    summary = c.getString(R.string.separate_control_center_mode_only),
                )
            }
            if (osCode in 34..39) {
                switch(
                    key = "remove_control_center_more_button",
                    title = c.getString(R.string.remove_control_center_more_button),
                    summary = c.getString(R.string.separate_control_center_mode_only),
                )
            }
            if (osCode >= 38) {
                switch(
                    key = "remove_control_center_settings_button",
                    title = c.getString(R.string.remove_control_center_settings_button),
                    summary = c.getString(R.string.separate_control_center_mode_only),
                )
            }
            list(
                key = "set_auto_brightness_button_mode",
                title = c.getString(R.string.set_auto_brightness_button_mode),
                entries = c.resources.getStringArray(R.array.statusbar_control_center_auto_brightness_mode_entries),
                entryValues = arrayOf("0", "1", "2"),
                default = "0",
                summary = c.getString(R.string.current_mode) + ": %s",
            )
            if (SDK < A13) {
                // 旧版系统提供移除多用户切换按钮的开关
                switch(
                    key = "remove_control_center_user_switcher",
                    title = c.getString(R.string.remove_control_center_user_switcher),
                )
            }
            if (SDK >= A13) {
                // Android 13 起改为移除“我的设备”入口
                switch(
                    key = "remove_control_center_mydevice",
                    title = c.getString(R.string.remove_control_center_mydevice),
                )
            }
            list(
                key = "set_control_center_search_button_mode",
                title = c.getString(R.string.set_control_center_search_button_mode),
                entries = c.resources.getStringArray(R.array.set_control_center_search_button_mode_entries),
                entryValues = arrayOf("0", "1", "2"),
                default = "0",
                summary = c.getString(R.string.current_mode) + ": %s",
                notify = true,
            )
            list(
                key = "remove_control_center_networkwarn",
                title = c.getString(R.string.remove_control_center_networkwarn),
                entries = c.resources.getStringArray(R.array.statusbar_control_center_networkwarn_entries),
                entryValues = arrayOf("0", "1", "2"),
                default = "0",
                summary = arraySummaryLine(
                    c.getString(R.string.current_mode) + ": %s",
                    c.getString(R.string.remove_control_center_networkwarn_summary)
                ),
                notify = true,
            )
            if (osCode < 34) {
                slider(
                    key = "custom_control_center_background_transparency",
                    title = c.getString(R.string.custom_control_center_background_transparency),
                    valueRange = -1..10,
                    default = -1,
                    summary = c.getString(R.string.force_enable_systemui_blur_feature_tips),
                    notify = true,
                )
            }
        }
    }
}