package com.luckyzyx.luckytool.hook.hookers

import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.hook.scopes.audiomonitor.HookVoipRecorderService
import com.luckyzyx.luckytool.hook.scopes.audiomonitor.VoipRecorderWhitelist
import com.luckyzyx.luckytool.utils.DexkitUtils
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.getOSVersionCode

/**
 * 通话录音相关 hook 的装载入口。
 * 开启三方应用通话录音时在 osCode 30 上加载录音服务 hook；随后创建 DexKit 桥，在开启白名单扩展且
 * osCode 31 及以上时加载白名单 hooker。
 */
object HookAudioMonitor : YukiBaseHooker() {
    /** 按开关与 oplus OS 版本分别加载录音服务 hook 与 DexKit 定位的白名单 hooker */
    override fun onHook() {
        val osCode = getOSVersionCode

        //启用三方应用通话录音
        if (preferences(ModulePrefs).getBoolean("enable_record_calls_on_third_party_apps", false)) {
            //版本门槛：仅在 osCode 30 加载录音服务 hook
            if (osCode == 30) loadHooker(HookVoipRecorderService)
        }

        DexkitUtils.create(appInfo.sourceDir) { dexKitBridge ->
            //扩展第三方通话录音白名单；桥只在回调内有效，由 VoipRecorderWhitelist 完成查询
            if (preferences(ModulePrefs).getBoolean("expand_voip_recorder_whitelist", false)) {
                //版本门槛：仅 osCode 31 及以上加载白名单 hooker
                if (osCode >= 31) loadHooker(VoipRecorderWhitelist(dexKitBridge))
            }
        }
    }
}