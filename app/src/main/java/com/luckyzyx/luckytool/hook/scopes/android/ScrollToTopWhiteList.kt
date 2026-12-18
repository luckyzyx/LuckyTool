package com.luckyzyx.luckytool.hook.scopes.android

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.ModulePrefs

/**
 * 状态栏点击回顶白名单控制：模式 1 让所有应用都不回顶，模式 2 让所有应用都回顶，
 * 其他值保持宿主白名单判定。运行在 system_server。
 */
object ScrollToTopWhiteList : YukiBaseHooker() {
    /** 读取模式并安装 OplusScrollToTopRusHelper.isInWhiteList 的前置拦截 */
    override fun onHook() {
        val mode = preferences(ModulePrefs).getString("set_click_statusbar_scroll_to_top_mode", "0")

        //Source OplusScrollToTopRusHelper -> OplusScrollToTopSystemManager
        "com.android.server.OplusScrollToTopRusHelper".toClass().resolve().apply {
            firstMethodOrNull { name = "isInWhiteList" }?.hook {
                before {
                    // mode 0 不改写 result，保留宿主原来的白名单查询结果
                    when (mode) {
                        "1" -> result = false
                        "2" -> result = true
                    }
                }
            } ?: YLog.error("ScrollToTopWhiteList isInWhiteList missing")
        }
    }
}