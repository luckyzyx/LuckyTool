package com.luckyzyx.luckytool.hook.scopes.android

import android.view.KeyEvent
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.utils.ModulePrefs

/**
 * 减少电源菜单显示延迟：长按电源键时把按压超时判定缩短为 800ms，
 * 让电源菜单更早弹出。运行在 system_server 的窗口策略进程。
 */
object ReducePowerMenuDisplayDelay : YukiBaseHooker() {
    /** 读取开关并监听变更，安装 SingleKeyGestureDetectorExtImpl.modifyPressTimeout 的后置拦截 */
    override fun onHook() {
        var isEnable = preferences(ModulePrefs).getBoolean("reduce_power_menu_display_delay", false)
        dataChannel.wait<Boolean>("reduce_power_menu_display_delay") { isEnable = it }

        //Source PhoneWindowManager -> PowerKeyRule -> super getVeryLongPressTimeoutMs
        "com.android.server.policy.SingleKeyGestureDetectorExtImpl".toClass().resolve().apply {
            firstMethod { name = "modifyPressTimeout" }.hook {
                after {
                    if (!isEnable) return@after
                    val pressType = firstArg().get<Int>() ?: return@after
                    val event = lastArg().get<KeyEvent>() ?: return@after
                    // 仅处理电源键（keyCode 26）的长按类型（pressType 1）
                    if (pressType == 1 && event.keyCode == 26) result = 800L
                }
            }
        }
    }
}