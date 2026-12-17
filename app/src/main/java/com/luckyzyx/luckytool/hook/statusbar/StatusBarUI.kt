package com.luckyzyx.luckytool.hook.statusbar

import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.hook.scopes.systemui.DoubleClickLockScreen
import com.luckyzyx.luckytool.hook.scopes.systemui.VibrateWhenOpeningTheStatusBar
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.getOSVersionCode

/**
 * 状态栏整体交互功能的 hook 入口，运行在 SystemUI 进程。
 * 按模块设置项加载双击锁屏、下拉状态栏振动等子 hooker。
 */
object StatusBarUI : YukiBaseHooker() {

    /** 读取状态栏相关设置并按宿主版本加载已启用的子 hooker，未开启的项保持宿主默认行为。 */
    override fun onHook() {
        val osCode = getOSVersionCode

        //双击状态栏锁屏
        if (preferences(ModulePrefs).getBoolean("statusbar_double_click_lock_screen", false)) {
            loadHooker(DoubleClickLockScreen)
        }
        //打开状态栏时振动：宿主 osCode 26 起提供下拉状态栏的振动回调
        if (preferences(ModulePrefs).getBoolean("vibrate_when_opening_the_statusbar", false)) {
            if (osCode >= 26) loadHooker(VibrateWhenOpeningTheStatusBar)
        }
    }
}