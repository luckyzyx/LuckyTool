package com.luckyzyx.luckytool.ui.compose.scopes.apps

import com.luckyzyx.luckytool.R
import com.luckyzyx.luckytool.ui.compose.PageSpec
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.getOSVersionCode

/**
 * 语音助手页：强制开启 AI 语音助手通话的开关，只有 osCode >= 30 才渲染。
 */
object OplusSpeechAssistPage {

    /** 页面声明：注册键 oplus_speech_assist，宿主与作用域为 com.heytap.speechassist，DSL 在 OS 30 及以上渲染通话 AI 语音助手开关。 */
    val spec = PageSpec(
        pageKey = "oplus_speech_assist",
        prefsName = ModulePrefs,
        packName = "com.heytap.speechassist",
        scopes = arrayOf("com.heytap.speechassist"),
    ) {
        val c = requireNotNull(context) { "PageScreen 未注入 Context" }
        // 通话 AI 语音助手开关只在 OS 30 及以上提供
        if (getOSVersionCode >= 30) {
            switch(
                key = "force_enable_ai_speechassist_call",
                title = c.getString(R.string.force_enable_ai_speechassist_call),
            )
        }
    }
}