package com.luckyzyx.luckytool.ui.compose.scopes.apps

import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.luckyzyx.luckytool.R
import com.luckyzyx.luckytool.ui.compose.components.AppPickerDialog
import com.luckyzyx.luckytool.ui.compose.components.DialogHost
import com.luckyzyx.luckytool.ui.compose.components.PrefRow
import com.luckyzyx.luckytool.ui.compose.components.PrefRowInset
import com.luckyzyx.luckytool.ui.compose.PageSpec
import com.luckyzyx.luckytool.utils.A13
import com.luckyzyx.luckytool.utils.A17
import com.luckyzyx.luckytool.utils.FileUtils
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.SDK
import com.luckyzyx.luckytool.utils.arraySummaryLine
import com.luckyzyx.luckytool.utils.checkPackName
import com.luckyzyx.luckytool.utils.getOSVersionCode
import com.luckyzyx.luckytool.utils.sendPrefsValue

/**
 * 手势页：手电筒快捷控制、隔空手势、全面屏手势、自定义侧滑条图标与自定义快捷键的开关与取值。
 * open 菜单（IntentUtils.jumpGesture）不在本页呈现。
 * 注意：action_button_* 系列由宿主侧 dataChannel 监听，故用 onChange + sendPrefsValue 显式推送新值，而不是依赖 notify。
 */
object OplusGesturePage {

    /** 手势页配置：显示名与图标取 com.oplus.gesture，但通知目标与首个作用域是 com.android.systemui，仅已安装 com.oplus.gesture 时可见。 */
    val spec = PageSpec(
        pageKey = "oplus_gesture",
        prefsName = ModulePrefs,
        packName = "com.android.systemui",
        displayPackName = "com.oplus.gesture",
        scopes = arrayOf("com.android.systemui", "com.oplus.gesture"),
        restartEnabled = true,
        isVisible = { checkPackName("com.oplus.gesture") },
    ) {
        val c = requireNotNull(context) { "PageScreen 未注入 Context" }

        // 手电筒快捷控制
        if (getOSVersionCode >= 27) {
            switch(
                key = "enable_power_key_turn_off_flashlight",
                title = c.getString(R.string.enable_power_key_turn_off_flashlight),
                summary = arraySummaryLine(
                    c.getString(R.string.enable_power_key_turn_off_flashlight_summary),
                    c.getString(R.string.need_restart_system),
                ),
                // 旧开关原本同时启用电源键关闭手电筒，新键未写入时沿用旧键
                default = state.getBoolean("enable_volume_key_control_flashlight", false),
            )
            switch(
                key = "enable_volume_key_control_flashlight",
                title = c.getString(R.string.enable_volume_key_control_flashlight),
                summary = arraySummaryLine(
                    c.getString(R.string.enable_volume_key_control_flashlight_summary),
                    c.getString(R.string.need_restart_system),
                ),
                beforeApply = { newValue, apply ->
                    // 旧开关原本同时控制两个功能：改旧键前先把新电源键开关按当前生效值落盘，
                    // 避免旧键变化连带改变尚未写入的新键的回落值
                    val powerKey = "enable_power_key_turn_off_flashlight"
                    state.set(
                        powerKey,
                        state.getBoolean(
                            powerKey,
                            state.getBoolean("enable_volume_key_control_flashlight", false),
                        ),
                    )
                    apply(newValue)
                },
            )
        }
        // 隔空手势
        if (SDK >= A13) {
            group(title = c.getString(R.string.AonGesture)) {
                switch(
                    key = "force_enable_aon_gestures",
                    title = c.getString(R.string.force_enable_aon_gestures),
                    summary = c.getString(R.string.force_enable_aon_gestures_summary),
                    enabled = c.checkPackName("com.oplus.gesture") && c.checkPackName("com.aiunit.aon"),
                )
                custom(
                    key = "custom_aon_gesture_scroll_page_whitelist_list",
                    title = c.getString(R.string.custom_aon_gesture_scroll_page_whitelist),
                ) {
                    val saved by state
                        .stringSetFlow("custom_aon_gesture_scroll_page_whitelist_list")
                        .collectAsStateWithLifecycle()
                    var show by remember { mutableStateOf(false) }
                    PrefRowInset {
                        PrefRow(
                            title = stringResource(R.string.custom_aon_gesture_scroll_page_whitelist),
                            summary = arraySummaryLine(
                                stringResource(R.string.custom_aon_gesture_whitelist_tips),
                                saved.toString(),
                            ),
                            onClick = { show = true },
                            enabled = c.checkPackName("com.aiunit.aon"),
                        )
                    }
                    DialogHost(visible = show) {
                        AppPickerDialog(
                            title = stringResource(R.string.custom_aon_gesture_scroll_page_whitelist),
                            multiMode = true,
                            enabledList = saved,
                            onDismiss = { show = false },
                            onConfirm = { apps ->
                                state.set(
                                    "custom_aon_gesture_scroll_page_whitelist_list",
                                    apps.map { it.packageName }.toSet(),
                                )
                            },
                        )
                    }
                }
            }
        }
        // 全面屏手势
        group(title = c.getString(R.string.FullScreenGestureRelated)) {
            switch(
                key = "remove_side_slider",
                title = c.getString(R.string.remove_side_slider),
            )
            switch(
                key = "remove_side_slider_black_background",
                title = c.getString(R.string.remove_side_slider_black_background),
            )
            switch(
                key = "remove_rotate_screen_button",
                title = c.getString(R.string.remove_rotate_screen_button),
            )
            slider(
                key = "custom_rotate_screen_button_size",
                title = c.getString(R.string.custom_rotate_screen_button_size),
                valueRange = 50..100,
                default = 100,
                summary = c.getString(R.string.need_restart_scope),
                valueLabel = { "$it%" },
            )
            if (getOSVersionCode in 35..36) {
                switch(
                    key = "remove_back_gesture_confirmation_limit",
                    title = c.getString(R.string.remove_back_gesture_confirmation_limit),
                )
            }
            // 预测性返回由 SystemUI 的 Shell 控制器处理，只在 Android 17 及以上提供
            if (SDK >= A17) {
                switch(
                    key = "fix_predictive_back",
                    title = c.getString(R.string.fix_predictive_back),
                    summary = c.getString(R.string.fix_predictive_back_summary),
                )
            }
        }
        // 自定义侧滑条图标
        group(title = c.getString(R.string.CustomSideSliderIcon)) {
            switch(
                key = "replace_side_slider_icon_switch",
                title = c.getString(R.string.replace_side_slider_icon_switch),
                summary = c.getString(R.string.replace_side_slider_icon_switch_summary),
            )
            if (state.getBoolean("replace_side_slider_icon_switch")) {
                custom(
                    key = "replace_side_slider_icon_on_left",
                    title = c.getString(R.string.replace_side_slider_icon_on_left),
                ) {
                    val path by state.stringFlow("replace_side_slider_icon_on_left")
                        .collectAsStateWithLifecycle()
                    val activity = LocalActivity.current
                    val pickMedia = rememberLauncherForActivityResult(
                        ActivityResultContracts.GetContent()
                    ) { uri ->
                        if (uri != null && activity != null) {
                            val cacheFile = FileUtils.getMSMCacheFile(activity, uri)
                            state.set(
                                "replace_side_slider_icon_on_left", cacheFile?.path.orEmpty()
                            )
                        }
                    }
                    PrefRowInset {
                        PrefRow(
                            title = stringResource(R.string.replace_side_slider_icon_on_left),
                            summary = path.ifBlank { "Null" },
                            onClick = { pickMedia.launch("image/*") },
                        )
                    }
                }
                custom(
                    key = "replace_side_slider_icon_on_right",
                    title = c.getString(R.string.replace_side_slider_icon_on_right),
                ) {
                    val path by state.stringFlow("replace_side_slider_icon_on_right")
                        .collectAsStateWithLifecycle()
                    val activity = LocalActivity.current
                    val pickMedia = rememberLauncherForActivityResult(
                        ActivityResultContracts.GetContent()
                    ) { uri ->
                        if (uri != null && activity != null) {
                            val cacheFile = FileUtils.getMSMCacheFile(activity, uri)
                            state.set(
                                "replace_side_slider_icon_on_right", cacheFile?.path.orEmpty()
                            )
                        }
                    }
                    PrefRowInset {
                        PrefRow(
                            title = stringResource(R.string.replace_side_slider_icon_on_right),
                            summary = path.ifBlank { "Null" },
                            onClick = { pickMedia.launch("image/*") },
                        )
                    }
                }
            }
        }
        // 自定义快捷键
        group(title = c.getString(R.string.CustomActionButton)) {
            switch(
                key = "action_button_nothing_enable",
                title = c.getString(R.string.action_button_nothing_enable),
                // 宿主侧 dataChannel.wait 监听该键，显式推新值才能即时生效
                onChange = { newValue ->
                    c.sendPrefsValue("system", "action_button_nothing_enable", newValue)
                },
            )
            switch(
                key = "action_button_ring_cycle_enable",
                title = c.getString(R.string.action_button_ring_cycle_enable),
                onChange = { newValue ->
                    c.sendPrefsValue("system", "action_button_ring_cycle_enable", newValue)
                },
            )
            // 响铃循环模式只在开启自定义响铃切换后提供
            if (state.getBoolean("action_button_ring_cycle_enable")) {
                list(
                    key = "action_button_ring_cycle_mode",
                    title = c.getString(R.string.action_button_ring_cycle_mode),
                    entries = c.resources.getStringArray(R.array.action_button_ring_cycle_mode_entries),
                    entryValues = arrayOf("ring_vibrate_silent", "ring_vibrate", "ring_silent"),
                    default = "ring_vibrate_silent",
                    summary = c.getString(R.string.current_mode) + ": %s",
                    onChange = { newValue ->
                        c.sendPrefsValue("system", "action_button_ring_cycle_mode", newValue)
                    },
                )
            }
        }
    }
}