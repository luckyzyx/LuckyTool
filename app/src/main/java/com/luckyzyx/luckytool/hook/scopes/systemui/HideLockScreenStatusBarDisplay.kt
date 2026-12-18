package com.luckyzyx.luckytool.hook.scopes.systemui

import android.view.View
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.VariousClass
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker

/**
 * 隐藏锁屏状态栏，运行在 SystemUI 进程。
 * 拦截 KeyguardStatusBarView.setVisibility，把宿主传入的可见性参数统一改成 INVISIBLE，
 * 使锁屏界面不显示状态栏内容。
 */
object HideLockScreenStatusBarDisplay : YukiBaseHooker() {

    /** 定位 KeyguardStatusBarView 并拦截 setVisibility 的参数。 */
    override fun onHook() {
        //Source KeyguardStatusBarView
        VariousClass(
            "com.android.systemui.statusbar.phone.KeyguardStatusBarView",  //C12.1 C13.1
            "com.android.systemui.statusbar.phone.KeyguardStatusBarView"  //C14
        ).toClass().resolve().apply {
            firstMethod { name = "setVisibility" }.hook {
                before {
                    // 不改原实现，只把目标可见性改成 INVISIBLE，让状态栏始终隐藏
                    firstArg().set(View.INVISIBLE)
                }
            }
        }
    }
}