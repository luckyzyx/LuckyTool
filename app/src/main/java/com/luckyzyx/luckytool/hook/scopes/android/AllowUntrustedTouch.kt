package com.luckyzyx.luckytool.hook.scopes.android

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.utils.A14
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.SDK

/**
 * 允许不受信任的触摸事件。
 * 运行在 system_server：开关开启时把不受信任来源的窗口视为可信、跳过触摸拦截提示与拦截模式，
 * 使悬浮窗等来源的触摸可以正常生效；关闭时各拦截点均放行原实现。
 */
object AllowUntrustedTouch : YukiBaseHooker() {

    /** 读取开关并依次拦截输入服务、窗口扩展与旧版输入管理器的可信判定。 */
    override fun onHook() {
        val isEnable = preferences(ModulePrefs).getBoolean("allow_untrusted_touch", false)

        //Source UntrustedTouchController
        "com.android.server.input.UntrustedTouchController".toClass().resolve().apply {
            //开启时把任意来源应用判为受信任，并跳过不安全触摸的提示弹窗
            firstMethod { name = "isOplusTrustedApp" }.intercept { if (isEnable) true else proceed() }
            firstMethod { name = "showTipsDialog" }.intercept { if (isEnable) null else proceed() }
        }
        //Source WindowStateExtImpl
        "com.android.server.wm.WindowStateExtImpl".toClass().resolve().apply {
            //开启时把窗口判定为受信任，避免窗口级的不受信任触摸拦截
            firstMethod { name = "isOplusTrustedWindow" }.intercept { if (isEnable) true else proceed() }
        }
        //Android 14 起输入管理器不再提供该拦截模式查询，跳过旧接口
        if (SDK >= A14) return
        //Source InputManager
        "android.hardware.input.InputManager".toClass().resolve().apply {
            //开启时返回 BLOCK_UNTRUSTED_TOUCHES_DISABLED（0），关闭时放行原实现
            firstMethod { name = "getBlockUntrustedTouchesMode" }.intercept { if (isEnable) 0 else proceed() }
        }
    }
}