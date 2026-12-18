package com.luckyzyx.luckytool.hook.scopes.systemui

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker

/**
 * 移除 AOD 音乐播放的宿主白名单限制。
 * 运行在 systemui 进程：宿主只有通过媒体支持特性判断才允许在 AOD 展示音乐信息，
 * 这里把两个支持判断都拦截为恒 true，使非白名单应用也能在 AOD 显示音乐卡片。
 */
object RemoveAodMusicWhitelist : YukiBaseHooker() {
    /** 拦截 AOD 媒体支持判断的两个入口，恒返回 true 放行全部媒体应用。 */
    override fun onHook() {
        //Source AodMediaDataListener
        "com.oplusos.systemui.aod.mediapanel.AodMediaDataListener\$Companion".toClass().resolve().apply {
            // 特性开关判断：恒为 true 表示支持 AOD 媒体
            firstMethod { name = "isAodMediaSupport" }.intercept { true }
            // 无特性开关时的兜底判断同样放行
            firstMethod { name = "isAodMediaSupportWithoutFeature" }.intercept { true }
        }
    }
}