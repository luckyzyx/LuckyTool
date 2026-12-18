package com.luckyzyx.luckytool.hook.scopes.systemui

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.VariousClass
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.utils.getOSVersionCode

/**
 * 隐藏状态栏的系统提示图标。
 *
 * 入口 hooker 读取系统大版本后装载具体实现；当前各版本共用 [SystemPromptIconV13]。
 */
object RemoveSystemPromptIcon : YukiBaseHooker() {
    /** 读取系统大版本并装载提示图标拦截实现；版本之间目前没有差异，统一走 [SystemPromptIconV13]。 */
    override fun onHook() {
        val osCode = getOSVersionCode
        loadHooker(SystemPromptIconV13)
    }

    /**
     * 状态栏提示图标拦截实现。
     *
     * 阻止 SystemUI 刷新系统提示图标，图标不会被显示出来。
     */
    object SystemPromptIconV13 : YukiBaseHooker() {
        /** 拦截 SystemPromptController.updatePromptIcon，返回 null 跳过原实现，提示图标不再更新显示。 */
        override fun onHook() {
            //Source SystemPromptController
            VariousClass(
                "com.oplusos.systemui.statusbar.policy.SystemPromptController", //C13
                "com.oplus.systemui.statusbar.controller.SystemPromptController" //C14
            ).toClass().resolve().apply {
                firstMethod { name = "updatePromptIcon" }.intercept { null }
            }
        }
    }
}