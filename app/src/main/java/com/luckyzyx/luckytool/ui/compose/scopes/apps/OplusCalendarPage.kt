package com.luckyzyx.luckytool.ui.compose.scopes.apps

import com.luckyzyx.luckytool.R
import com.luckyzyx.luckytool.ui.compose.PageSpec
import com.luckyzyx.luckytool.utils.ModulePrefs

/**
 * 日历页：去掉节日、黄历、星座页信息流的开关。
 */
object OplusCalendarPage {

    /** 日历页配置：宿主包 com.coloros.calendar 及单包作用域，声明节日、黄历、星座三个信息流开关。 */
    val spec = PageSpec(
        pageKey = "oplus_calendar",
        prefsName = ModulePrefs,
        packName = "com.coloros.calendar",
        scopes = arrayOf("com.coloros.calendar"),
        restartEnabled = true,
    ) {
        val c = requireNotNull(context) { "PageScreen 未注入 Context" }
        switch(
            key = "remove_holiday_page_information_flow",
            title = c.getString(R.string.remove_holiday_page_information_flow),
        )
        switch(
            key = "remove_almanac_page_information_flow",
            title = c.getString(R.string.remove_almanac_page_information_flow),
        )
        switch(
            key = "remove_horoscope_page_information_flow",
            title = c.getString(R.string.remove_horoscope_page_information_flow),
        )
    }
}