package com.luckyzyx.luckytool.hook.hookers

import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.hook.globals.HookGlobalFeatureConfig
import com.luckyzyx.luckytool.hook.scopes.smartsidebar.EnableRunInBackground
import com.luckyzyx.luckytool.hook.scopes.smartsidebar.ForceEnableBuoyAutomaticallyHides
import com.luckyzyx.luckytool.hook.scopes.smartsidebar.HookFeatureOption
import com.luckyzyx.luckytool.hook.utils.getAppVerInfo
import com.luckyzyx.luckytool.utils.A12
import com.luckyzyx.luckytool.utils.A13
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.SDK
import com.luckyzyx.luckytool.utils.getOSVersionCode

/**
 * 智能侧边栏功能入口：在侧边栏宿主进程内按系统版本、应用版本与模块开关分发具体 hooker。
 */
object HookSmartSidebar : YukiBaseHooker() {
    /**
     * 加载侧边栏全局配置，并按条件启用特性表覆盖、浮标自动隐藏与后台挂机功能。
     */
    override fun onHook() {
        loadHooker(HookGlobalFeatureConfig)

        val osCode = getOSVersionCode
        val appVer = preferences(ModulePrefs).getAppVerInfo(packageName)

        // 应用版本 14.0 及以上才具备特性表覆盖所需的配置项
        val v14 = appVer?.versionCode?.let { it >= 14000000 } ?: false

        // 特性表覆盖：仅在 A13 且应用版本满足要求时启用
        if (SDK == A13 && v14) loadHooker(HookFeatureOption)

        // 强制启用浮标自动隐藏：仅 A12 支持
        if (preferences(ModulePrefs).getBoolean("force_enable_buoy_automatically_hides", false)) {
            if (SDK == A12) loadHooker(ForceEnableBuoyAutomaticallyHides)
        }

        // 启用后台挂机：系统版本过低时没有对应的后台保活接口
        if (preferences(ModulePrefs).getBoolean("enable_run_in_background", false)) {
            if (osCode >= 27) loadHooker(EnableRunInBackground)
        }
    }
}