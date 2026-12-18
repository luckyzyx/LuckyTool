package com.luckyzyx.luckytool.hook.hookers

import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.hook.scopes.themestore.UnlockThemeStoreVip
import com.luckyzyx.luckytool.utils.ModulePrefs

/**
 * 主题商店功能入口：在主题商店宿主进程内按模块开关加载 VIP 解锁 hooker。
 */
object HookThemeStore : YukiBaseHooker() {
    /** 开关开启时加载主题商店 VIP 解锁 hooker。 */
    override fun onHook() {
        //解锁主题商店VIP
        if (preferences(ModulePrefs).getBoolean("unlock_themestore_vip", false)) {
            loadHooker(UnlockThemeStoreVip)
        }
    }
}