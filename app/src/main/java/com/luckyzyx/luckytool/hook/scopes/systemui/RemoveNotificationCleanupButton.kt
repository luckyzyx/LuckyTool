package com.luckyzyx.luckytool.hook.scopes.systemui

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.VariousClass
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker

/**
 * 移除通知面板的清理（清空全部）按钮。
 * 运行在 systemui 进程：拦截 ClearAllController 的三参 setVisible，在进入前把第 2 个参数与
 * 最后一个参数都置 false，使清理按钮及其容器保持隐藏；限定三参是为了避开同名其他重载。
 */
object RemoveNotificationCleanupButton : YukiBaseHooker() {
    /** 拦截三参 setVisible，进入前关闭清理按钮与容器的可见性参数。 */
    override fun onHook() {
        //Source ClearAllController
        VariousClass(
            "com.oplusos.systemui.notification.ClearAllController", //C12 C13
            "com.oplus.systemui.statusbar.notification.ClearAllController", //C14 C15
            "com.oplus.systemui.notification.clearall.ClearAllController" //C15.0.1
        ).toClass().resolve().apply {
            firstMethod { name = "setVisible";parameterCount = 3 }.hook {
                before {
                    // 第 2 个参数控制清理按钮，最后一个参数控制其容器，两者都关掉避免残留入口
                    arg(1).set(false)
                    lastArg().set(false)
                }
            }
        }
    }
}