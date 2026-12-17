package com.luckyzyx.luckytool.hook.hookers

import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.hook.scopes.quicksearchbox.HookQuickSearchBoxMMKV
import com.luckyzyx.luckytool.hook.scopes.quicksearchbox.RemoveSearchBoxAppRecommendCard
import com.luckyzyx.luckytool.hook.scopes.quicksearchbox.SearchboxDefaultSearchLocalTab
import com.luckyzyx.luckytool.utils.DexkitUtils
import com.luckyzyx.luckytool.utils.ModulePrefs

/**
 * 全局搜索（com.heytap.quicksearchbox）进程的 Hook 装载入口。
 *
 * 在 DexKit 回调内装载 MMKV 相关 hooker 与默认搜索本地 Tab hooker，
 * 另在回调外按开关移除应用推广卡片。
 */
object HookQuickSearchBox : YukiBaseHooker() {

    /** 创建 DexKit 桥装载依赖定位的子 hooker，并在桥回调外装载不依赖 DexKit 的推广卡片移除 hooker。 */
    override fun onHook() {

        DexkitUtils.create(appInfo.sourceDir) { dexKitBridge ->
            // 与开关无关，始终装载
            loadHooker(HookQuickSearchBoxMMKV(dexKitBridge))

            //全局搜索默认搜索本地Tab
            if (preferences(ModulePrefs).getBoolean("searchbox_default_search_local_tab", false)) {
                loadHooker(SearchboxDefaultSearchLocalTab(dexKitBridge))
            }

        }

        //移除应用推广卡片
        // 该 hooker 不依赖 DexKit，放在桥回调外加载
        if (preferences(ModulePrefs).getBoolean("remove_searchbox_app_recommend_card", false)) {
            loadHooker(RemoveSearchBoxAppRecommendCard)
        }
    }
}