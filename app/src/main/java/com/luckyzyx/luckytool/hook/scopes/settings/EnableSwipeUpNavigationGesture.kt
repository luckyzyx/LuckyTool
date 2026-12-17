package com.luckyzyx.luckytool.hook.scopes.settings

import android.content.Context
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker

/**
 * 强制启用上滑手势导航，运行在设置进程。
 * 拦截导航栏配置工具的手势可用性判断并恒返回 0（可用），让设置里始终显示上滑导航选项。
 */
object EnableSwipeUpNavigationGesture : YukiBaseHooker() {
    /** 安装 hook：定位宿主导航栏配置类并替换手势可用性查询结果 */
    override fun onHook() {
        //Source NavBarSettingsValueUtil
        "com.oplus.settings.feature.navbar.NavBarSettingsValueUtil".toClass().resolve().apply {
            firstMethod {
                name = "getGestureUpModeAvailable"
                parameters(Context::class)
                returnType = Int::class
            }.intercept { 0 } // 0 表示手势导航可用
        }
    }
}