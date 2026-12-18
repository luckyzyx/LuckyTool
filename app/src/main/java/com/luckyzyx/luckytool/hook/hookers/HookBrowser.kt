package com.luckyzyx.luckytool.hook.hookers

import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.hook.scopes.browser.RemoveAdsAtDownloadPageBottom
import com.luckyzyx.luckytool.hook.scopes.browser.RemoveAdsFromDownloadDialog
import com.luckyzyx.luckytool.hook.scopes.browser.RemoveBrowserSearchBarAppPromotion
import com.luckyzyx.luckytool.hook.scopes.browser.RemoveBrowserWindowLimitNumber
import com.luckyzyx.luckytool.utils.DexkitUtils
import com.luckyzyx.luckytool.utils.ModulePrefs

/**
 * 浏览器进程的装载入口。
 * 在同一个 DexKit 桥回调内按模块开关加载下载对话框广告、下载页底部广告、窗口数量限制
 * 与搜索框 App 推广移除等子 hooker。
 */
object HookBrowser : YukiBaseHooker() {
    /** 创建 DexKit 桥并按各功能开关依次加载浏览器相关 hooker；桥回调返回前子 hooker 需完成定位 */
    override fun onHook() {
        DexkitUtils.create(appInfo.sourceDir) { dexKitBridge ->
            //移除下载对话框广告
            if (preferences(ModulePrefs).getBoolean("remove_ads_from_download_dialog", false)) {
                loadHooker(RemoveAdsFromDownloadDialog(dexKitBridge))
            }
            //移除下载页面底部广告
            if (preferences(ModulePrefs).getBoolean("remove_ads_at_download_page_bottom", false)) {
                loadHooker(RemoveAdsAtDownloadPageBottom(dexKitBridge))
            }
            //移除浏览器窗口数量限制
            if (preferences(ModulePrefs).getBoolean("remove_browser_window_limit_number", false)) {
                loadHooker(RemoveBrowserWindowLimitNumber(dexKitBridge))
            }
            //移除浏览器搜索框App推广
            if (preferences(ModulePrefs).getBoolean("remove_browser_search_bar_app_promotion", false)) {
                loadHooker(RemoveBrowserSearchBarAppPromotion(dexKitBridge))
            }
        }
//        //移除天气页面广告
//        if (preferences(ModulePrefs).getBoolean("remove_ads_from_weather_page", false)) {
//            loadHooker(RemoveAdsFromWeatherPage)
//        }
    }
}