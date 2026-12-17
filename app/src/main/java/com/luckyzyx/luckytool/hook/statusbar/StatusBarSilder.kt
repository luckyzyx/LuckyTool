package com.luckyzyx.luckytool.hook.statusbar

import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.hook.scopes.systemui.ControllerCenterSliderTransparency
import com.luckyzyx.luckytool.utils.getOSVersionCode

/**
 * 控制中心滑动条入口：在 SystemUI 进程内加载滑动条透明度 hooker。
 */
object StatusBarSilder : YukiBaseHooker() {
    /** 系统版本在 ColorOS 13 至 16 区间时加载控制中心滑动条透明度 hooker。 */
    override fun onHook() {
        val osCode = getOSVersionCode

        //控制中心滑动条透明度
        if (osCode in 26..33) loadHooker(ControllerCenterSliderTransparency)

    }
}