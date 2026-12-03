package com.luckyzyx.luckytool.hook.hookers

import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.hook.scopes.calendar.RemoveAlmanacPageInformationFlow
import com.luckyzyx.luckytool.hook.scopes.calendar.RemoveHolidayPageInformationFlow
import com.luckyzyx.luckytool.hook.scopes.calendar.RemoveHoroscopePageInformationFlow
import com.luckyzyx.luckytool.utils.DexkitUtils
import com.luckyzyx.luckytool.utils.ModulePrefs

object HookCalendar : YukiBaseHooker() {
    override fun onHook() {

        DexkitUtils.create(appInfo.sourceDir) { dexKitBridge ->

            //移除节假日页面信息流
            if (preferences(ModulePrefs).getBoolean("remove_holiday_page_information_flow", false)) {
                loadHooker(RemoveHolidayPageInformationFlow)
            }
            //移除黄历页面信息流
            if (preferences(ModulePrefs).getBoolean("remove_almanac_page_information_flow", false)) {
                loadHooker(RemoveAlmanacPageInformationFlow(dexKitBridge))
            }
            //移除星座页面信息流
            if (preferences(ModulePrefs).getBoolean("remove_horoscope_page_information_flow", false)) {
                loadHooker(RemoveHoroscopePageInformationFlow(dexKitBridge))
            }
        }
    }
}