package com.luckyzyx.luckytool.hook.scopes.calendar

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker

object RemoveHolidayPageInformationFlow : YukiBaseHooker() {
    override fun onHook() {
        //Source SpecialHolidayWebViewDetailViewModel > V13.9.16
        "com.coloros.calendar.app.specialholiday.SpecialHolidayWebViewDetailViewModel".toClassOrNull()
            ?.resolve()?.apply {
                firstMethod { name = "buildHolidayH5UrlInner" }.hook {
                    after {
                        val res = result<String>() ?: return@after
                        result = formatCalendarUrl(res)
                    }
                }
            }
    }

    private fun formatCalendarUrl(url: String): String {
        if (url.isBlank()) return url
        var cacheUrl = url
        if (cacheUrl.contains("&showAd=1")) cacheUrl = cacheUrl.replace(
            "&showAd=1", ""
        )
        return cacheUrl
    }
}