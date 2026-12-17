package com.luckyzyx.luckytool.hook.scopes.systemui

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker

/**
 * 移除控制中心底部的用户切换入口。
 * 运行在 systemui 进程：拦截 OplusQSFooterImpl 的 showUserSwitcher 判断并恒返回 false，
 * 使控制中心底部不再显示多用户切换按钮。
 */
object RemoveControlCenterUserSwitcher : YukiBaseHooker() {
    /** 拦截用户切换入口的显示判断，恒返回 false 隐藏该入口。 */
    override fun onHook() {
        //Search Log showUserSwitcher
        //Source OplusQSFooterImpl
        "com.oplusos.systemui.qs.OplusQSFooterImpl".toClass().resolve().apply {
            firstMethod {
                name = "showUserSwitcher"
                emptyParameters()
                returnType = Boolean::class
            }.intercept { false }
        }
    }
}