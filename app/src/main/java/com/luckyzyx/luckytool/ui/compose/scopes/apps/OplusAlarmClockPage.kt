package com.luckyzyx.luckytool.ui.compose.scopes.apps

import com.luckyzyx.luckytool.R
import com.luckyzyx.luckytool.ui.compose.PageSpec
import com.luckyzyx.luckytool.utils.ModulePrefs

/**
 * 闹钟页：配置时钟组件「红 1」模式的取值（三档 0/1/2，默认 0），改后即时通知宿主进程。
 */
object OplusAlarmClockPage {

    /** 闹钟页配置：宿主包 com.coloros.alarmclock 及单包作用域，声明时钟组件「红 1」模式列表项。 */
    val spec = PageSpec(
        pageKey = "oplus_alarm_clock",
        prefsName = ModulePrefs,
        packName = "com.coloros.alarmclock",
        scopes = arrayOf("com.coloros.alarmclock"),
        restartEnabled = true,
    ) {
        val c = requireNotNull(context) { "PageScreen 未注入 Context" }
        list(
            key = "alarmclock_widget_redone_mode",
            title = c.getString(R.string.alarmclock_widget_redone_mode),
            entries = c.resources.getStringArray(
                R.array.statusbar_control_center_clock_red_one_mode_entries
            ),
            entryValues = arrayOf("0", "1", "2"),
            default = "0",
            summary = c.getString(R.string.current_mode) + ": %s",
            notify = true,
        )
    }
}