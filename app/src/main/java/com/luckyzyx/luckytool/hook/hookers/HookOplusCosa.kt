package com.luckyzyx.luckytool.hook.hookers

import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.hook.globals.HookGlobalFeatureConfig
import com.luckyzyx.luckytool.utils.getOSVersionCode

/**
 * 游戏优化服务（com.oplus.cosa）进程的 Hook 装载入口。
 *
 * 装载全局特性配置覆盖；旁路供电支持的 hook 目前处于注释停用状态。
 */
object HookOplusCosa : YukiBaseHooker() {

    /** 装载全局特性配置；旁路供电支持 hook 当前未启用。 */
    override fun onHook() {
        loadHooker(HookGlobalFeatureConfig)

        // 预留给按系统版本启用的旁路供电支持 hook，当前未启用
        val osCode = getOSVersionCode


        //启用旁路供电支持
//        if (preferences(ModulePrefs).getBoolean("enable_game_bypass_charging_support", false)) {
//            if (osCode >= 33) loadHooker(EnableGameBypassChargingSupport)
//        }
    }
}