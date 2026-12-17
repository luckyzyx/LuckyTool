package com.luckyzyx.luckytool.hook.statusbar

import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.hook.scopes.systemui.StatusBarBatteryInfoNotify
import com.luckyzyx.luckytool.hook.scopes.systemui.StatusBarBatteryView
import com.luckyzyx.luckytool.utils.A12
import com.luckyzyx.luckytool.utils.SDK

/**
 * 状态栏电池功能入口：在 SystemUI 进程内加载电池图标与电池信息通知相关 hooker。
 */
object StatusBarBattery : YukiBaseHooker() {
    /** 加载电池图标 hooker；Android 12 及以上再加载电池信息通知 hooker。 */
    override fun onHook() {
        //电池图标
        loadHooker(StatusBarBatteryView)

        //电池信息通知
        if (SDK >= A12) loadHooker(StatusBarBatteryInfoNotify)
    }
}