package com.luckyzyx.luckytool.hook.hookers

import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.hook.scopes.market.DefaultExpandUpdateList
import com.luckyzyx.luckytool.hook.scopes.market.RemoveMarketMinePageAppRecommend
import com.luckyzyx.luckytool.hook.scopes.market.RemoveMarketSplashPageAppRecommend
import com.luckyzyx.luckytool.hook.scopes.market.RemoveMarketUpdateDownloadPageAppRecommend
import com.luckyzyx.luckytool.utils.DexkitUtils
import com.luckyzyx.luckytool.utils.ModulePrefs

/**
 * 软件商店（com.heytap.market）进程的 Hook 装载入口。
 *
 * 按模块偏好开关分别装载启动页、更新下载页、我的页面的应用推荐移除 hooker 与默认展开更新列表 hooker；
 * 各子 hooker 都依赖 DexKit 定位宿主类，因此统一在同一个桥回调内创建并加载。
 */
object HookMarket : YukiBaseHooker() {

    /** 创建 DexKit 桥并按开关装载商店页面的各子 hooker；桥只在回调内有效，回调返回后自动关闭。 */
    override fun onHook() {
        DexkitUtils.create(appInfo.sourceDir) { dexKitBridge ->
            //移除商店启动页应用推荐
            if (preferences(ModulePrefs).getBoolean("remove_market_splash_page_app_recommend", false)) {
                loadHooker(RemoveMarketSplashPageAppRecommend(dexKitBridge))
            }
            //移除商店更新下载页面应用推荐
            if (preferences(ModulePrefs).getBoolean("remove_market_update_download_page_app_recommend", false)) {
                loadHooker(RemoveMarketUpdateDownloadPageAppRecommend(dexKitBridge))
            }
            //移除软件商店我的页面应用推荐
            if (preferences(ModulePrefs).getBoolean("remove_market_mine_page_app_recommend", false)) {
                loadHooker(RemoveMarketMinePageAppRecommend(dexKitBridge))
            }
            //默认展开更新列表
            if (preferences(ModulePrefs).getBoolean("default_expand_update_list", false)) {
                loadHooker(DefaultExpandUpdateList(dexKitBridge))
            }
        }
    }
}