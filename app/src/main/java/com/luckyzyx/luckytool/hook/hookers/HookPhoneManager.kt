package com.luckyzyx.luckytool.hook.hookers

import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.hook.globals.HookGlobalFeatureConfig
import com.luckyzyx.luckytool.hook.scopes.phonemanager.HideAppHideEntryInPhoneManager
import com.luckyzyx.luckytool.hook.scopes.phonemanager.RemoveCountdownAddVirusAppWhitelist
import com.luckyzyx.luckytool.hook.scopes.phonemanager.RemoveVirusRiskNotificationInPhoneManager
import com.luckyzyx.luckytool.utils.DexkitUtils
import com.luckyzyx.luckytool.utils.ModulePrefs

/**
 * 手机管家（com.coloros.phonemanager）进程的 Hook 装载入口。
 *
 * 装载全局特性配置覆盖，在 DexKit 回调内按开关移除病毒风险通知与添加白名单倒计时，
 * 并按开关隐藏工具箱中的「应用隐藏」入口。
 */
object HookPhoneManager : YukiBaseHooker() {

    /** 装载全局特性配置，在 DexKit 回调内按开关装载通知/倒计时移除 hooker，并按开关隐藏工具箱应用隐藏入口。 */
    override fun onHook() {
        loadHooker(HookGlobalFeatureConfig)

        DexkitUtils.create(appInfo.sourceDir) { dexKitBridge ->
            //移除手机管家发现病毒风险通知
            val removeVirusKey = "remove_virus_risk_notification_in_phone_manager"
            if (preferences(ModulePrefs).getBoolean(removeVirusKey, false)) {
                loadHooker(RemoveVirusRiskNotificationInPhoneManager(dexKitBridge))
            }
            //移除手机管家病毒App添加白名单倒计时
            val removeCountdownKey = "remove_countdown_add_virus_app_whitelist"
            if (preferences(ModulePrefs).getBoolean(removeCountdownKey, false)) {
                loadHooker(RemoveCountdownAddVirusAppWhitelist(dexKitBridge))
            }

        }

        //隐藏工具箱中的「应用隐藏」入口（不依赖 DexKit，放在桥回调外加载）
        if (preferences(ModulePrefs).getBoolean("hide_app_hide_entry", false)) {
            loadHooker(HideAppHideEntryInPhoneManager)
        }
    }
}