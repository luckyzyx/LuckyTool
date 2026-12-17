package com.luckyzyx.luckytool.hook.scopes.android

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.utils.ModulePrefs

/** 取消系统截图的组合键长按等待：开关开启后截图快捷键判定延迟固定返回 0，按下即触发截图。 */
object RemoveSystemScreenshotDelay : YukiBaseHooker() {
    /** 读取开关并安装 PhoneWindowManager.getScreenshotChordLongPressDelay 的链式拦截 */
    override fun onHook() {
        val isEnable = preferences(ModulePrefs).getBoolean("remove_system_screenshot_delay", false)

        //Source PhoneWindowManager
        "com.android.server.policy.PhoneWindowManager".toClass().resolve().apply {
            firstMethod {
                name = "getScreenshotChordLongPressDelay"
                returnType = Long::class
            }.intercept { if (isEnable) 0L else proceed() }
        }
    }
}