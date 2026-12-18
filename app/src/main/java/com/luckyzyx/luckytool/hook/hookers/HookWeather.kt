package com.luckyzyx.luckytool.hook.hookers

import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.hook.scopes.weather.Enable15DayWeatherExpandList
import com.luckyzyx.luckytool.hook.scopes.weather.RestoreRainfallCloudMapPage
import com.luckyzyx.luckytool.hook.scopes.weather.WeatherAdsAndJumpBrowser
import com.luckyzyx.luckytool.hook.utils.getAppVerInfo
import com.luckyzyx.luckytool.utils.DexkitUtils
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.getOSVersionCode

/**
 * 天气功能入口：在天气应用进程内加载去广告与页面恢复等 hooker。
 */
object HookWeather : YukiBaseHooker() {
    /**
     * 读取天气应用版本并在一个 DexKit 桥生命周期内安装广告拦截 hooker，随后按开关加载其余天气页面功能。
     */
    override fun onHook() {
        val osCode = getOSVersionCode
        val appVer = preferences(ModulePrefs).getAppVerInfo(packageName)

        DexkitUtils.create(appInfo.sourceDir) { dexKitBridge ->
            //天气广告与跳转浏览器
            loadHooker(WeatherAdsAndJumpBrowser(appVer, dexKitBridge))
        }

        //启用15日天气展开列表
        if (preferences(ModulePrefs).getBoolean("enable_15_day_weather_expand_list", false)) {
            loadHooker(Enable15DayWeatherExpandList)
        }
        //恢复降雨云图页面
        if (preferences(ModulePrefs).getBoolean("restore_rainfall_cloud_map_page", false)) {
            if (osCode < 34) loadHooker(RestoreRainfallCloudMapPage)
        }
    }
}