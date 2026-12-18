package com.luckyzyx.luckytool.hook.hookers

import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.hook.scopes.systemui.FingerPrintIconAnim

/**
 * 指纹功能入口：在 SystemUI 进程内加载指纹图标动画相关 hooker。
 */
object HookSystemUIFingerPrint : YukiBaseHooker() {
    /** 加载指纹图标动画 hooker，调整指纹识别图标的表现。 */
    override fun onHook() {
        //指纹图标
        loadHooker(FingerPrintIconAnim)
    }
}