package com.luckyzyx.luckytool.hook.hookers

import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.hook.scopes.ridermode.RiderModeAppListWhitelist
import com.luckyzyx.luckytool.utils.DexkitUtils
import com.luckyzyx.luckytool.utils.ModulePrefs

/**
 * 高能户外模式（com.oplus.riderMode）进程的 Hook 装载入口。
 *
 * 在 DexKit 回调内按开关装载 App 列表白名单移除 hooker。
 */
object HookRiderMode : YukiBaseHooker() {

    /** 创建 DexKit 桥，开关开启时装载 App 列表白名单移除 hooker；桥只在回调内有效。 */
    override fun onHook() {
        DexkitUtils.create(appInfo.sourceDir) { dexKitBridge ->
            //移除高能户外模式App列表白名单
            if (preferences(ModulePrefs).getBoolean("remove_rider_mode_whitelist", false)) {
                loadHooker(RiderModeAppListWhitelist(dexKitBridge))
            }
        }
    }
}