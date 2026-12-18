package com.luckyzyx.luckytool.hook.hookers

import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.hook.scopes.systemui.LockScreenThirdPartyWidgets
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.getOSVersionCode

/**
 * 壁纸/锁屏组件入口：在壁纸相关宿主进程内按开关启用锁屏第三方小组件能力。
 */
object HookWallpapers : YukiBaseHooker() {
    /** 开关开启且系统为 ColorOS 17 及以上时，加载锁屏第三方小组件 hooker。 */
    override fun onHook() {
        val osCode = getOSVersionCode
        if (preferences(ModulePrefs).getBoolean("lock_screen_third_party_widgets", false)) {
            if (osCode >= 37) loadHooker(LockScreenThirdPartyWidgets)
        }
    }
}