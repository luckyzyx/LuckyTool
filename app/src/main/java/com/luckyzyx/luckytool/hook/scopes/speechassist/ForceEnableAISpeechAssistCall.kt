package com.luckyzyx.luckytool.hook.scopes.speechassist

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker

/**
 * 强制开启 AI 通话语音助手的支持开关，运行在语音助手进程。
 * 拦截 AiCallCommonBean 的两个支持判断方法并恒返回 true，使 AI 通话相关入口可用。
 */
object ForceEnableAISpeechAssistCall : YukiBaseHooker() {
    /** 安装 hook：拦截 getSupportAiCall 与 getSupportAiCallV2 */
    override fun onHook() {
        //Source AiCallCommonBean
        "com.heytap.speechassist.aicall.setting.config.AiCallCommonBean".toClass().resolve().apply {
            firstMethod { name = "getSupportAiCall" }.intercept { true }
            firstMethod { name = "getSupportAiCallV2" }.intercept { true }
        }
    }
}