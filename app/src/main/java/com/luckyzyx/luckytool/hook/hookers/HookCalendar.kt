package com.luckyzyx.luckytool.hook.hookers

import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.hook.scopes.calendar.RemoveAlmanacPageInformationFlow
import com.luckyzyx.luckytool.hook.scopes.calendar.RemoveHolidayPageInformationFlow
import com.luckyzyx.luckytool.hook.scopes.calendar.RemoveHoroscopePageInformationFlow
import com.luckyzyx.luckytool.utils.DexkitUtils
import com.luckyzyx.luckytool.utils.ModulePrefs

/**
 * 日历进程的装载入口。
 * 节假日信息流不依赖 DexKit，直接按开关加载；黄历与星座信息流需要按混淆结果定位宿主，
 * 统一在一个 DexKit 桥回调内按开关加载。
 */
object HookCalendar : YukiBaseHooker() {
    /** 按模块偏好依次加载节假日、黄历、星座页面信息流移除 hooker */
    override fun onHook() {

        //移除节假日页面信息流
        if (preferences(ModulePrefs).getBoolean("remove_holiday_page_information_flow", false)) {
            loadHooker(RemoveHolidayPageInformationFlow)
        }

        DexkitUtils.create(appInfo.sourceDir) { dexKitBridge ->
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