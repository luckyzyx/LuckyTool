package com.luckyzyx.luckytool.hook.hookers

import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.hook.scopes.systemui.LockScreenThirdPartyWidgets
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.getOSVersionCode

object HookWallpapers : YukiBaseHooker() {
    override fun onHook() {
        val osCode = getOSVersionCode
        if (preferences(ModulePrefs).getBoolean("lock_screen_third_party_widgets", false)) {
            if (osCode >= 35) loadHooker(LockScreenThirdPartyWidgets)
        }
    }
}
