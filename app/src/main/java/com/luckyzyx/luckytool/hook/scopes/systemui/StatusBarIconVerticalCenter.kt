package com.luckyzyx.luckytool.hook.scopes.systemui

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.VariousClass
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker

/**
 * 状态栏图标垂直居中。
 *
 * 让宿主计算出的挖孔上/下边距（getHoleTop / getHoleBottom）恒返回 0，
 * 图标按完整高度居中，不会被挖孔区域顶偏。
 */
object StatusBarIconVerticalCenter : YukiBaseHooker() {
    /** 拦截 PhoneStatusBarView 扩展（旧 BasePhoneStatusBarViewExt / 新 PhoneStatusBarViewExImpl）的挖孔边距取值。 */
    override fun onHook() {
        //Source PhoneStatusBarViewExImpl updateContentsPadding
        VariousClass(
            "com.oplusos.systemui.ext.BasePhoneStatusBarViewExt",
            "com.oplus.systemui.statusbar.phone.PhoneStatusBarViewExImpl"
        ).toClass().resolve().apply {
            firstMethod { name = "getHoleTop" }.intercept { 0 }
            firstMethod { name = "getHoleBottom" }.intercept { 0 }
        }
    }
}