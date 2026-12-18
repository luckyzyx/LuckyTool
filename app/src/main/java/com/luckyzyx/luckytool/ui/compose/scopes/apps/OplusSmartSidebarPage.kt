package com.luckyzyx.luckytool.ui.compose.scopes.apps

import com.luckyzyx.luckytool.R
import com.luckyzyx.luckytool.ui.compose.PageSpec
import com.luckyzyx.luckytool.utils.A12
import com.luckyzyx.luckytool.utils.A13
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.SDK
import com.luckyzyx.luckytool.utils.checkPackName
import com.luckyzyx.luckytool.utils.getOSVersionCode

/**
 * 智能侧边栏页：浮窗自动隐藏、中转站、最近文件、后台运行与应用数量上限的开关。
 * 整页要求 SDK >= Android 12 且装有 com.coloros.smartsidebar（见 spec.isVisible）。
 */
object OplusSmartSidebarPage {

    /**
     * 页面声明：注册键 oplus_smart_sidebar，宿主与作用域为 com.coloros.smartsidebar；
     * 仅 Android 12 及以上且安装该应用时展示，DSL 再按 SDK 与 OS 版本筛选开关。
     */
    val spec = PageSpec(
        pageKey = "oplus_smart_sidebar",
        prefsName = ModulePrefs,
        packName = "com.coloros.smartsidebar",
        scopes = arrayOf("com.coloros.smartsidebar"),
        isVisible = { SDK >= A12 && checkPackName("com.coloros.smartsidebar") },
    ) {
        val c = requireNotNull(context) { "PageScreen 未注入 Context" }
        val osCode = getOSVersionCode
        // 浮窗自动隐藏只在 Android 12 提供
        if (SDK == A12) {
            switch(
                key = "force_enable_buoy_automatically_hides",
                title = c.getString(R.string.force_enable_buoy_automatically_hides),
            )
        }
        // 中转站与最近文件解锁只在 Android 13 提供
        if (SDK == A13) {
            switch(
                key = "unlock_transfer_dock",
                title = c.getString(R.string.unlock_transfer_dock),
            )
            switch(
                key = "unlock_recent_files",
                title = c.getString(R.string.unlock_recent_files),
            )
        }
        // 后台运行与工具选择只在 OS 27 及以上提供
        if (osCode >= 27) {
            switch(
                key = "enable_run_in_background",
                title = c.getString(R.string.enable_run_in_background),
                summary = if (osCode >= 37) c.getString(R.string.enable_run_in_background_summary) else null,
            )
            // 后台挂机是借侧边栏里已有工具的位置实现的，借哪个由用户挑；没开后台挂机时这一项用不到，不显示。
            // 候选都取自工具表里无条件登记的工具；最近文件 / 微信扫一扫 / 截屏 / 录屏 没有覆写点击或可用性判断，
            // 由 EnableRunInBackground 在父类那一层补齐
            if (state.getBoolean("enable_run_in_background", false)) {
                list(
                    key = "run_in_background_tool",
                    title = c.getString(R.string.run_in_background_tool),
                    entries = arrayOf(
                        c.getString(R.string.run_in_background_tool_recent_files),
                        c.getString(R.string.run_in_background_tool_clean_storage),
                        c.getString(R.string.run_in_background_tool_wechat_scan),
                        c.getString(R.string.run_in_background_tool_screen_shot),
                        c.getString(R.string.run_in_background_tool_screen_record),
                        c.getString(R.string.run_in_background_tool_sound_record),
                    ),
                    entryValues = arrayOf(
                        "RecentFilesTool",
                        "CleanStorageTool",
                        "WechatScanTool",
                        "ScreenShotTool",
                        "ScreenRecordTool",
                        "SoundRecordTool",
                    ),
                    default = "CleanStorageTool",
                    summary = c.getString(R.string.run_in_background_tool_summary),
                )
            }
        }
    }
}