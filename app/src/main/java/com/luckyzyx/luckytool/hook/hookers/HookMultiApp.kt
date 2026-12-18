package com.luckyzyx.luckytool.hook.hookers

import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.hook.globals.HookGlobalFeatureConfig
import com.luckyzyx.luckytool.hook.scopes.multiapp.RemoveMultiAppBlacklist
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.getOSVersionCode

/**
 * 应用分身（com.oplus.multiapp）进程的 Hook 装载入口。
 *
 * 先装载全局特性配置覆盖，再在系统版本号达到 31 且开关开启时移除应用分身黑名单限制。
 */
object HookMultiApp : YukiBaseHooker() {

    /** 装载全局特性配置；满足系统版本与开关条件时再装载黑名单移除 hooker。 */
    override fun onHook() {
        loadHooker(HookGlobalFeatureConfig)

        val osCode = getOSVersionCode


        //移除应用分身黑名单
        if (preferences(ModulePrefs).getBoolean("remove_multi_app_blacklist", false)) {
            if (osCode >= 31) loadHooker(RemoveMultiAppBlacklist)
        }
    }
}