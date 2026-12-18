package com.luckyzyx.luckytool.hook.hookers

import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.hook.scopes.audioeffectcenter.FixRecordCallsOnThirdPartyAppsError
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.getOSVersionCode

/**
 * 音频效果中心进程的装载入口。
 * 仅在开启三方应用通话录音开关且 oplus OS 版本为 30 时加载对应修复 hooker。
 */
object HookAudioEffectCenter : YukiBaseHooker() {
    /** 读取 oplus OS 版本与开关，仅在 osCode 为 30 时加载三方应用通话录音修复 */
    override fun onHook() {
        val osCode = getOSVersionCode

        //启用三方应用通话录音
        if (preferences(ModulePrefs).getBoolean("enable_record_calls_on_third_party_apps", false)) {
            //版本门槛：仅在 osCode 30 加载修复 hook，其他版本不安装
            if (osCode == 30) loadHooker(FixRecordCallsOnThirdPartyAppsError)
        }
    }
}