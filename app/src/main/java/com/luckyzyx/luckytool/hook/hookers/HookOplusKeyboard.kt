package com.luckyzyx.luckytool.hook.hookers

import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.hook.scopes.opluskeyboard.ForceEnableOplusKeyboardBlur
import com.luckyzyx.luckytool.utils.DexkitUtils
import com.luckyzyx.luckytool.utils.ModulePrefs

/**
 * 输入法（com.oplus.keyboard）进程的 Hook 装载入口。
 *
 * 在 DexKit 回调内按开关装载强制启用液态玻璃模糊的 hooker。
 */
object HookOplusKeyboard : YukiBaseHooker() {

    /** 创建 DexKit 桥，开关开启时装载液态玻璃模糊强制启用 hooker；桥只在回调内有效。 */
    override fun onHook() {
        DexkitUtils.create(appInfo.sourceDir) { dexKitBridge ->

            //强制启用液态玻璃模糊
            if (preferences(ModulePrefs).getBoolean("force_enable_oplus_keyboard_blur", false)) {
                loadHooker(ForceEnableOplusKeyboardBlur(dexKitBridge))
            }

        }
    }
}