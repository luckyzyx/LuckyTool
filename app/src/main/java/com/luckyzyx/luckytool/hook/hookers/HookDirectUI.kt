package com.luckyzyx.luckytool.hook.hookers

import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.hook.scopes.directui.RemoveTouchAppRecommendCard
import com.luckyzyx.luckytool.utils.ModulePrefs

/**
 * 桌面推荐卡片相关进程的装载入口。
 * 开启移除应用推广卡片开关时加载 RemoveTouchAppRecommendCard。
 */
object HookDirectUI : YukiBaseHooker() {
    /** 读取开关并按需加载应用推广卡片移除 hooker */
    override fun onHook() {
        //移除应用推广卡片
        if (preferences(ModulePrefs).getBoolean("remove_touch_app_recommend_card", false)) {
            loadHooker(RemoveTouchAppRecommendCard)
        }
    }
}