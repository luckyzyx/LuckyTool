package com.luckyzyx.luckytool.hook.hookers

import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.hook.scopes.speechassist.ForceEnableAISpeechAssistCall
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.getOSVersionCode

/**
 * 语音助手功能入口：在语音助手宿主进程内按开关加载小布通话能力。
 */
object HookSpeechAssist : YukiBaseHooker() {
    /**
     * 开关开启且系统为 Android 11 及以上时，加载强制启用小布通话的 hooker。
     */
    override fun onHook() {
        val osCode = getOSVersionCode

        // 强制启用小布通话：低版本没有对应能力
        if (preferences(ModulePrefs).getBoolean("force_enable_ai_speechassist_call", false)) {
            if (osCode >= 30) loadHooker(ForceEnableAISpeechAssistCall)
        }
    }
}