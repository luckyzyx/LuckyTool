package com.luckyzyx.luckytool.ui.compose.scopes.apps

import android.content.Intent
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
import com.luckyzyx.luckytool.ui.compose.components.PrefRowChevron
import com.luckyzyx.luckytool.ui.compose.components.PrefRowInset
import com.luckyzyx.luckytool.ui.compose.PageSpec
import com.luckyzyx.luckytool.utils.A14
import com.luckyzyx.luckytool.utils.AppUtils
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.SDK
import com.luckyzyx.luckytool.utils.checkPackName
import com.luckyzyx.luckytool.utils.checkResolveActivity
import com.luckyzyx.luckytool.utils.getOSVersionCode
import com.topjohnwu.superuser.ShellUtils

/**
 * 游戏中心页：布局、工具、游戏助手与游戏空间各页的开关与应用/白名单列表。
 * 整页仅在装有 com.oplus.games 时出现（见 spec.isVisible）。
 * 游戏助手 / 游戏空间入口由 shell `am start` 启动对应 Activity，能否显示取决于目标 Activity 是否可解析。
 */
object OplusGamesPage {

    /** 游戏中心页配置：宿主包 com.oplus.games，作用域含 com.oplus.cosa，仅已安装 com.oplus.games 时页面可见。 */
    val spec = PageSpec(
        pageKey = "oplus_games",
        prefsName = ModulePrefs,
        packName = "com.oplus.games",
        scopes = arrayOf("com.oplus.games", "com.oplus.cosa"),
        restartEnabled = true,
        isVisible = { checkPackName("com.oplus.games") },
    ) {
        val c = requireNotNull(context) { "PageScreen 未注入 Context" }
        // 复用同一份工具实例读取宿主标签与版本，避免每个入口重复构造
        val appUtils = AppUtils(c)
        // 宿主版本信息：版本号用于判断部分旧卡片是否仍存在
        val appVerInfo = appUtils.getAppVerInfo("com.oplus.games")
        // 主版本号 >= 10 视为新版宿主；读不到版本时按新版处理，隐藏旧版专属开关
        val isNew = (AppUtils(c).getAppVersionName("com.oplus.games")
            ?.substringBefore(".")?.toIntOrNull() ?: 10) >= 10
        // 游戏助手不一定内置开发者页面：没有该 Activity 时，开关与入口整项隐藏
        val hasDeveloperPage = c.checkResolveActivity(
            "com.oplus.games", "business.compact.activity.GameDevelopOptionsActivity"
        )

        // 以 shell 方式启动宿主组件，绕过跨包显式 Intent 的可见性限制；component 形如 包名/Activity 全名
        fun launchShell(component: String) {
            ShellUtils.fastCmd("am start -n $component")
        }

        // 游戏助手页面入口
        group {
            // 游戏助手入口：宿主必须能解析 GameBoxCoverActivity，否则整项不显示
            if (c.checkPackName("com.oplus.games") && c.checkResolveActivity(
                    Intent().setClassName(
                        "com.oplus.games", "business.compact.activity.GameBoxCoverActivity"
                    )
                )
            ) {
                click(
                    title = c.getString(R.string.game_assistant_page),
                    summary = "(${appUtils.getAppLabel("com.oplus.games")})",
                    trailing = { PrefRowChevron() },
                    onClick = {
                        launchShell("com.oplus.games/business.compact.activity.GameBoxCoverActivity")
                    },
                )
            }
            // 游戏空间页面入口
            if (c.checkPackName("com.nearme.gamecenter") && c.checkResolveActivity(
                    Intent().setClassName(
                        "com.nearme.gamecenter",
                        "com.nearme.gamespace.desktopspace.ui.DesktopSpaceMainActivity"
                    )
                )
            ) {
                click(
                    title = c.getString(R.string.game_space_page),
                    summary = "(${appUtils.getAppLabel("com.nearme.gamecenter")})",
                    trailing = { PrefRowChevron() },
                    onClick = {
                        launchShell(
                            "com.nearme.gamecenter/" +
                                "com.nearme.gamespace.desktopspace.ui.DesktopSpaceMainActivity"
                        )
                    },
                )
            }
        }
        // 布局
        group(title = c.getString(R.string.OplusGamesLayout)) {
            switch(
                key = "remove_startup_animation",
                title = c.getString(R.string.remove_startup_animation),
            )
            if (!isNew) {
                switch(
                    key = "remove_welfare_page",
                    title = c.getString(R.string.remove_welfare_page),
                )
            }
            // 9.0 之前的老版宿主带工具推荐卡片，读不到版本信息时不显示该开关
            if (appVerInfo?.versionCode?.let { it < 90000000 } ?: false) {
                switch(
                    key = "remove_tool_recommendation_card",
                    title = c.getString(R.string.remove_tool_recommendation_card),
                )
            }
        }
        // 工具
        group(title = c.getString(R.string.OplusGamesTool)) {
            switch(
                key = "remove_root_check",
                title = c.getString(R.string.remove_root_check),
                summary = c.getString(R.string.remove_root_check_summary),
            )
            switch(
                key = "remove_some_vip_limit",
                title = c.getString(R.string.remove_some_vip_limit),
                summary = c.getString(R.string.remove_some_vip_limit_summary),
            )
            switch(
                key = "enable_developer_page",
                title = c.getString(R.string.enable_developer_page),
                summary = c.getString(R.string.enable_developer_page_summary),
                visible = hasDeveloperPage,
            )
            // 开发者页面入口：PrefState 驱动的可见性用 visible 表达，由行原地展开/收起
            click(
                title = c.getString(R.string.game_assistant_develop_page),
                summary = "(${appUtils.getAppLabel("com.oplus.games")})",
                trailing = { PrefRowChevron() },
                itemKey = "game_assistant_develop_page",
                visible = hasDeveloperPage && state.getBoolean("enable_developer_page"),
                onClick = {
                    launchShell(
                        "com.oplus.games/" +
                            "business.compact.activity.GameDevelopOptionsActivity"
                    )
                },
            )
            custom(
                key = "custom_media_player_support_list",
                title = c.getString(R.string.custom_media_player_support),
            ) {
                val saved by state.stringSetFlow("custom_media_player_support_list")
                    .collectAsStateWithLifecycle()
                var show by remember { mutableStateOf(false) }
                PrefRowInset {
                    PrefRow(
                        title = stringResource(R.string.custom_media_player_support),
                        summary = saved.toString(),
                        onClick = { show = true },
                    )
                }
                DialogHost(visible = show) {
                    AppPickerDialog(
                        title = stringResource(R.string.custom_media_player_support),
                        multiMode = true,
                        enabledList = saved,
                        onDismiss = { show = false },
                        onConfirm = { apps ->
                            state.set(
                                "custom_media_player_support_list",
                                apps.map { it.packageName }.toSet(),
                            )
                        },
                    )
                }
            }
            custom(
                key = "custom_barrage_notification_whitelist_list",
                title = c.getString(R.string.custom_barrage_notification_whitelist),
            ) {
                val saved by state
                    .stringSetFlow("custom_barrage_notification_whitelist_list")
                    .collectAsStateWithLifecycle()
                var show by remember { mutableStateOf(false) }
                PrefRowInset {
                    PrefRow(
                        title = stringResource(R.string.custom_barrage_notification_whitelist),
                        summary = saved.toString(),
                        onClick = { show = true },
                    )
                }
                DialogHost(visible = show) {
                    AppPickerDialog(
                        title = stringResource(R.string.custom_barrage_notification_whitelist),
                        multiMode = true,
                        enabledList = saved,
                        onDismiss = { show = false },
                        onConfirm = { apps ->
                            state.set(
                                "custom_barrage_notification_whitelist_list",
                                apps.map { it.packageName }.toSet(),
                            )
                        },
                    )
                }
            }
            if (getOSVersionCode >= 27) {
                switch(
                    key = "enable_game_run_in_background",
                    title = c.getString(R.string.enable_run_in_background),
                )
            }
            if (!isNew) {
                switch(
                    key = "enable_game_ai_play",
                    title = c.getString(R.string.enable_game_ai_play),
                )
            }
            if (SDK < A14) {
                switch(
                    key = "remove_danmaku_notification_whitelist",
                    title = c.getString(R.string.remove_danmaku_notification_whitelist),
                )
            }
            if (!isNew) {
                switch(
                    key = "remove_game_voice_changer_whitelist",
                    title = c.getString(R.string.remove_game_voice_changer_whitelist),
                )
            }
            switch(
                key = "remove_game_assistant_temperature_detection",
                title = c.getString(R.string.remove_game_assistant_temperature_detection),
                summary = c.getString(R.string.remove_game_assistant_temperature_detection_summary),
            )
            switch(
                key = "enable_support_competition_mode",
                title = c.getString(R.string.enable_support_competition_mode),
            )
            switch(
                key = "remove_competition_mode_sound",
                title = c.getString(R.string.remove_competition_mode_sound),
            )
            switch(
                key = "enable_x_mode_feature",
                title = c.getString(R.string.enable_x_mode_feature),
            )
            switch(
                key = "disable_game_volume_bar_takeover",
                title = c.getString(R.string.disable_game_volume_bar_takeover),
                summary = c.getString(R.string.disable_game_volume_bar_takeover_summary),
            )
            switch(
                key = "enable_game_volume_bar_percent_display",
                title = c.getString(R.string.enable_game_volume_bar_percent_display),
            )
            if (!isNew) {
                switch(
                    key = "enable_gt_mode_feature",
                    title = c.getString(R.string.enable_gt_mode_feature),
                )
                switch(
                    key = "enable_one_plus_characteristic",
                    title = c.getString(R.string.enable_one_plus_characteristic),
                )
                switch(
                    key = "enable_adreno_gpu_controller",
                    title = c.getString(R.string.enable_adreno_gpu_controller),
                )
                switch(
                    key = "enable_increase_fps_limit_feature",
                    title = c.getString(R.string.enable_increase_fps_limit_feature),
                )
                switch(
                    key = "enable_increase_fps_feature",
                    title = c.getString(R.string.enable_increase_fps_feature),
                )
                switch(
                    key = "enable_optimise_power_feature",
                    title = c.getString(R.string.enable_optimise_power_feature),
                )
                switch(
                    key = "enable_super_resolution_feature",
                    title = c.getString(R.string.enable_super_resolution_feature),
                )
            }
        }
    }
}