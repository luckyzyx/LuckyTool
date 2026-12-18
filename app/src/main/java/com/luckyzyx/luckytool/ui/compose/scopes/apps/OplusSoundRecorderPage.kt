package com.luckyzyx.luckytool.ui.compose.scopes.apps

import com.luckyzyx.luckytool.R
import com.luckyzyx.luckytool.ui.compose.PageSpec
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.arraySummaryLine
import com.luckyzyx.luckytool.utils.checkPackName
import com.luckyzyx.luckytool.utils.getOSVersionCode
import com.luckyzyx.luckytool.utils.isZh

/**
 * 录音机页：第三方通话录音与 VoIP 录音白名单的开关。
 * 两个开关都按 checkPackName(...) 结果置 enabled，缺包时置灰。
 */
object OplusSoundRecorderPage {

    /**
     * 页面声明：注册键 oplus_sound_recorder，宿主为 com.coloros.soundrecorder，作用域覆盖录音机与音频相关进程；
     * 仅 OS 30 及以上且安装录音机时展示，DSL 按 OS 版本与中文环境筛选开关。
     */
    val spec = PageSpec(
        pageKey = "oplus_sound_recorder",
        prefsName = ModulePrefs,
        packName = "com.coloros.soundrecorder",
        scopes = arrayOf(
            "com.coloros.soundrecorder",
            "com.oplus.audiomonitor",
            "com.oplus.atlas",
            "com.oplus.audio.effectcenter"
        ),
        isVisible = { getOSVersionCode >= 30 && checkPackName("com.coloros.soundrecorder") },
    ) {
        val c = requireNotNull(context) { "PageScreen 未注入 Context" }
        val osCode = getOSVersionCode
        // 第三方应用通话录音只在 OS 30 的中文环境提供，且依赖音频监控组件
        if (osCode == 30 && isZh(c)) {
            switch(
                key = "enable_record_calls_on_third_party_apps",
                title = c.getString(R.string.enable_record_calls_on_third_party_apps),
                summary = arraySummaryLine(
                    c.getString(R.string.need_restart_system),
                    c.getString(R.string.enable_record_calls_on_third_party_apps_tips),
                    c.getString(R.string.enable_record_calls_on_third_party_apps_tips_2),
                ),
                enabled = c.checkPackName("com.oplus.audiomonitor") && c.checkPackName("com.oplus.atlas"),
            )
        }
        // VoIP 录音白名单扩展只在 OS 31~33 的中文环境提供
        if (osCode in 31..33 && isZh(c)) {
            switch(
                key = "expand_voip_recorder_whitelist",
                title = c.getString(R.string.expand_voip_recorder_whitelist),
                summary = "企业微信,TIM,飞书,抖音",
                enabled = c.checkPackName("com.oplus.audiomonitor"),
            )
        }
    }
}