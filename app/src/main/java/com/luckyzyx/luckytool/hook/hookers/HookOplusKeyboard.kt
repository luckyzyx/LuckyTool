package com.luckyzyx.luckytool.hook.hookers

import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.hook.scopes.opluskeyboard.ForceEnableOplusKeyboardBlur
import com.luckyzyx.luckytool.utils.DexkitUtils
import com.luckyzyx.luckytool.utils.ModulePrefs

object HookOplusKeyboard : YukiBaseHooker() {
    override fun onHook() {
        DexkitUtils.create(appInfo.sourceDir) { dexKitBridge ->

            //强制启用液态玻璃模糊
            if (preferences(ModulePrefs).getBoolean("force_enable_oplus_keyboard_blur", false)) {
                loadHooker(ForceEnableOplusKeyboardBlur(dexKitBridge))
            }

        }
    }
}