package com.luckyzyx.luckytool.hook.statusbar

import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.hook.scopes.systemui.AllowLongPressNotificationModifiable
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.getOSVersionCode

/**
 * 通知限制功能入口：在 SystemUI 进程内按条件放宽通知长按修改限制。
 */
object StatusBarNotifiyLimit : YukiBaseHooker() {
    /** 开关开启且系统版本不高于 Android 11 时，加载允许长按通知修改的 hooker。 */
    override fun onHook() {
        val osCode = getOSVersionCode

        //允许长按通知可修改
        if (preferences(ModulePrefs).getBoolean("allow_long_press_notification_modifiable", false)) {
            if (osCode <= 30) loadHooker(AllowLongPressNotificationModifiable)
        }
    }
}