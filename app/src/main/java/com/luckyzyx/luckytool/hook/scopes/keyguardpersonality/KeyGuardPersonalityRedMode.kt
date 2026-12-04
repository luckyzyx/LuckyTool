package com.luckyzyx.luckytool.hook.scopes.keyguardpersonality

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.utils.ModulePrefs

object KeyGuardPersonalityRedMode : YukiBaseHooker() {
    override fun onHook() {
        var redMode = preferences(ModulePrefs).getString("lock_screen_clock_redone_mode", "0")
        dataChannel.wait<String>("lock_screen_clock_redone_mode") { redMode = it }

        // ColorOS 17 的时钟状态每次刷新都会把红色 1 开关下发给时钟视图：经典、文字、画廊时钟共用
        // CustomizedTextView.setRedOneEnable，数字时钟覆写了同名方法且不走父类实现，所以两处都要拦。
        // 拦截链默认跳过原实现，改写后的值要交给 proceed 往下走，视图才拿得到开关。
        listOf(
            "com.oplus.keyguard.clock.base.widget.CustomizedTextView",
            "com.oplus.keyguard.clock.digital.widget.MyCustomizedTextView"
        ).forEach { className ->
            className.toClass().resolve().apply {
                firstMethod {
                    name = "setRedOneEnable"
                    parameters(Boolean::class)
                }.intercept {
                    when (redMode) {
                        "1" -> proceed(arrayOf<Any?>(true))
                        "2" -> proceed(arrayOf<Any?>(false))
                        else -> proceed()
                    }
                }
            }
        }
    }
}