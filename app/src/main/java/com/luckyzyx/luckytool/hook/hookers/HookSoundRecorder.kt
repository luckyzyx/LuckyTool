package com.luckyzyx.luckytool.hook.hookers

import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.hook.globals.HookGlobalSystemProperties
import com.luckyzyx.luckytool.hook.scopes.soundrecorder.HookBaseUtil
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.getOSVersionCode

/**
 * 录音机功能入口：在录音机宿主进程内加载系统属性覆盖，并按需启用三方应用通话录音。
 */
object HookSoundRecorder : YukiBaseHooker() {
    /**
     * 加载录音机全局系统属性 hooker；开关开启且系统为 Android 11 时接入三方应用通话录音。
     */
    override fun onHook() {
        loadHooker(HookGlobalSystemProperties)

        val osCode = getOSVersionCode

        // 启用三方应用通话录音：仅 Android 11 的系统接口可用
        if (preferences(ModulePrefs).getBoolean("enable_record_calls_on_third_party_apps", false)) {
            if (osCode == 30) loadHooker(HookBaseUtil)
        }
    }
}