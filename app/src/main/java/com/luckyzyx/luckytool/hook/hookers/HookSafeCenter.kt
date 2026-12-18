package com.luckyzyx.luckytool.hook.hookers

import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.hook.globals.HookGlobalFeatureConfig
import com.luckyzyx.luckytool.hook.scopes.safecenter.UnlockStartupLimitOld
import com.luckyzyx.luckytool.utils.A13
import com.luckyzyx.luckytool.utils.DexkitUtils
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.SDK

/**
 * 安全中心 / 手机管家（com.oplus.safecenter、com.coloros.safecenter）进程的 Hook 装载入口。
 *
 * 装载全局特性配置覆盖；Android 13 以下按开关移除自启数量限制。
 */
object HookSafeCenter : YukiBaseHooker() {

    /** 装载全局特性配置，并在 Android 13 以下按开关装载自启数量限制移除 hooker。 */
    override fun onHook() {
        loadHooker(HookGlobalFeatureConfig)

        DexkitUtils.create(appInfo.sourceDir) { dexKitBridge ->
            //移除自启数量限制
            if (SDK < A13 && preferences(ModulePrefs).getBoolean("unlock_startup_limit", false)) {
                loadHooker(UnlockStartupLimitOld(dexKitBridge))
            }
        }
    }
}