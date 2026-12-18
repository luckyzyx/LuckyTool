package com.luckyzyx.luckytool.ui.compose.scopes.statusbar

import com.luckyzyx.luckytool.R
import com.luckyzyx.luckytool.ui.compose.PageSpec
import com.luckyzyx.luckytool.utils.A13
import com.luckyzyx.luckytool.utils.A14
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.SDK
import com.luckyzyx.luckytool.utils.arraySummaryLine
import com.luckyzyx.luckytool.utils.getOSVersionCode

/**
 * 状态栏磁贴页：控制中心磁贴的显示、样式、布局与长按事件（写入 com.android.systemui）。
 * 每项都显式声明键、默认值与条件可见性（SDK = Android API 级别）；标了 notify 的项写值后经
 * sendPrefsValue("com.android.systemui") 通知宿主，部分项在 onChange 里联动改写其他键。
 */
object StatusBarTilesPage {

    /** 页面配置：页面键、偏好文件、SystemUI 作用域及重启入口。 */
    val spec = PageSpec(
        pageKey = "statusbar_tiles",
        prefsName = ModulePrefs,
        packName = "com.android.systemui",
        scopes = arrayOf("com.android.systemui"),
        restartEnabled = true,
    ) {
        val c = requireNotNull(context) { "PageScreen 未注入 Context" }
        val osCode = getOSVersionCode
        // 自定义 NFC 延时关闭
        switch(
            key = "enable_nfc_delay_shutdown",
            title = c.getString(R.string.enable_nfc_delay_shutdown),
            notify = true,
        )
        // 开启延时关闭后才允许填写自定义时长
        if (state.getBoolean("enable_nfc_delay_shutdown")) {
            editText(
                key = "custom_nfc_delay_shutdown_time",
                title = c.getString(R.string.custom_nfc_delay_shutdown_time),
                dialogMessage = """
                 1s / 1S -> 1秒 / 1 Second
                 1m / 1M -> 1分钟 / 1 Minute
                 1h / 1H -> 1小时 / 1 Hour
                """.trimIndent(),
                default = "10M",
                notify = true,
            )
        }
        // 静音或振动
        switch(
            key = "force_display_of_ringing_status_toggle_tiles",
            title = c.getString(R.string.force_display_of_ringing_status_toggle_tiles),
        )
        // 设备控制器
        switch(
            key = "force_display_of_device_controls_tiles",
            title = c.getString(R.string.force_display_of_device_controls_tiles),
        )
        // 特殊磁贴
        if (SDK >= A13) {
            // Android 13 起提供以下特殊磁贴显示与间距配置
            group(title = c.getString(R.string.SpecialTiles)) {
                list(
                    key = "set_media_player_display_mode",
                    title = c.getString(R.string.set_media_player_display_mode),
                    entries = c.resources.getStringArray(R.array.set_media_player_display_mode_entries),
                    entryValues = arrayOf("0", "1", "2", "3"),
                    default = "0",
                    summary = c.getString(R.string.current_mode) + ": %s",
                    notify = true,
                )
                // 媒体播放器显示模式非 0 时才展示相关磁贴选项
                if (state.getString("set_media_player_display_mode", "0") != "0") {
                    if (SDK >= A14) {
// 仅 Android 14 及以上提供磁贴自动展开开关
                        switch(
                            key = "auto_expand_tile_rows_horizontal",
                            title = c.getString(R.string.auto_expand_tile_rows_horizontal),
                            summary = arraySummaryLine(
                                c.getString(R.string.auto_expand_tile_rows_horizontal_summary),
                                c.getString(R.string.auto_expand_tile_rows_horizontal_summary_2),
                            ),
                            notify = true,
                            onChange = { v ->
                                if (v) {
                                    // 自动展开依赖特殊磁贴间距与经典控制中心布局，联动打开对应键
                                    state.set("control_center_custom_gaps_for_special_tile", true)
                                    state.set("control_center_tile_enable", true)
                                }
                            },
                        )
                    }
                    if (state.getString("set_media_player_display_mode", "0") == "1") {
                        // 仅模式 1 提供强制显示媒体切换按钮
                        switch(
                            key = "force_enable_media_toggle_button",
                            title = c.getString(R.string.force_enable_media_toggle_button),
                        )
                    }
                    if (osCode >= 27) {
// ColorOS 13.1 起可单独调整特殊磁贴间距
                        switch(
                            key = "control_center_custom_gaps_for_special_tile",
                            title = c.getString(R.string.control_center_custom_gaps_for_special_tile),
                            summary = if (state.getBoolean("auto_expand_tile_rows_horizontal")) {
                                c.getString(R.string.control_center_custom_gaps_for_special_tile_summary)
                            } else {
                                null
                            },
                            notify = true,
                            onChange = { v ->
                                // 关闭自定义间距时同步关闭自动展开，避免留下无效组合
                                if (!v) state.set("auto_expand_tile_rows_horizontal", false)
                            },
                        )
                        if (state.getBoolean("control_center_custom_gaps_for_special_tile")) {
                            // 开启自定义间距后才显示上下间距滑条
                            slider(
                                key = "control_center_special_tile_top_gap",
                                title = c.getString(R.string.control_center_special_tile_top_gap),
                                valueRange = 0..20,
                                default = 10,
                                notify = true,
                            )
                            slider(
                                key = "control_center_special_tile_bottom_gap",
                                title = c.getString(R.string.control_center_special_tile_bottom_gap),
                                valueRange = 0..20,
                                default = 0,
                                notify = true,
                            )
                            if (osCode >= 30) {
// ColorOS 14.0 起提供水平亮度条顶部间距开关
                                switch(
                                    key = "decrease_horizontal_brightness_bar_top_gap",
                                    title = c.getString(R.string.decrease_horizontal_brightness_bar_top_gap),
                                )
                            }
                        }
                    }
                }
            }
        }
        if (SDK >= A13) {
            // 磁贴长按事件
            group(title = c.getString(R.string.TileLongClickEvent)) {
                switch(
                    key = "restore_some_tile_long_press_event",
                    title = c.getString(R.string.restore_some_tile_long_press_event),
                    summary = c.getString(R.string.restore_some_tile_long_press_event_summary),
                )
            }
        }
        // 磁贴样式相关
        if (osCode in 27..33) {
            group(title = c.getString(R.string.TileStyleRelated)) {
                slider(
                    key = "custom_tile_background_transparency",
                    title = c.getString(R.string.custom_tile_background_transparency),
                    valueRange = -1..10,
                    default = -1,
                )
            }
        }
        // 磁贴布局相关
        group(title = c.getString(R.string.TileLayoutRelated)) {
            if (osCode >= 26) {
                switch(
                    key = "fix_tile_align_both_sides",
                    title = c.getString(R.string.fix_tile_align_both_sides),
                    summary = c.getString(R.string.fix_tile_align_both_sides_summary),
                )
            }
            if (SDK >= A13) {
                switch(
                    key = "restore_page_layout_row_count_for_edit_tiles",
                    title = c.getString(R.string.restore_page_layout_row_count_for_edit_tiles),
                )
            }
            if (osCode < 37) {
                switch(
                    key = "remove_control_center_tile_count_limit",
                    title = c.getString(R.string.remove_control_center_tile_count_limit),
                )
            }
            switch(
                key = "control_center_tile_enable",
                title = c.getString(R.string.control_center_tile_enable),
                summary = c.getString(R.string.classic_control_center_mode_only),
                onChange = { v ->
                    // 关闭经典磁贴布局时同步关闭自动展开，避免残留冲突配置
                    if (!v) state.set("auto_expand_tile_rows_horizontal", false)
                },
            )
            // 仅经典控制中心磁贴布局启用后展示行列数配置
            if (state.getBoolean("control_center_tile_enable")) {
                if (SDK < A13) {
                    // Android 13 之前使用旧版行列键
                    slider(
                        key = "tile_unexpanded_columns_vertical",
                        title = c.getString(R.string.tile_unexpanded_columns_vertical),
                        valueRange = 1..6,
                        default = 6,
                    )
                    slider(
                        key = "tile_unexpanded_columns_horizontal",
                        title = c.getString(R.string.tile_unexpanded_columns_horizontal),
                        valueRange = 1..8,
                        default = 6,
                    )
                    slider(
                        key = "tile_expanded_columns_vertical",
                        title = c.getString(R.string.tile_expanded_columns_vertical),
                        valueRange = 1..7,
                        default = 4,
                    )
                    slider(
                        key = "tile_expanded_columns_horizontal",
                        title = c.getString(R.string.tile_expanded_columns_horizontal),
                        valueRange = 1..9,
                        default = 6,
                    )
                }
                if (SDK >= A13) {
                    // Android 13 起改用带 c13 后缀的布局键
                    slider(
                        key = "tile_unexpanded_columns_vertical_c13",
                        title = c.getString(R.string.tile_unexpanded_columns_vertical),
                        valueRange = 1..6,
                        default = 5,
                    )
                    slider(
                        key = "tile_expanded_rows_vertical_c13",
                        title = c.getString(R.string.tile_expanded_rows_vertical),
                        valueRange = 1..6,
                        default = 3,
                    )
                    slider(
                        key = "tile_expanded_columns_vertical_c13",
                        title = c.getString(R.string.tile_expanded_columns_vertical),
                        valueRange = 1..7,
                        default = 4,
                    )
                    slider(
                        key = "tile_columns_horizontal_c13",
                        title = c.getString(R.string.tile_columns_horizontal_c13),
                        valueRange = 1..6,
                        //与宿主 R.integer.quick_settings_num_columns 的默认值保持一致
                        default = 4,
                    )
                }
            }
        }
    }
}