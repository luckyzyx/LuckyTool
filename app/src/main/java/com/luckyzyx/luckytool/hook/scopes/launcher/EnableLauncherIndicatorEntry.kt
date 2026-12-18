package com.luckyzyx.luckytool.hook.scopes.launcher

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker

/**
 * 启用桌面指示条入口菜单：拦截 `IndicatorEntry$Companion.isSupportIndicatorEntryMenu`，
 * 让宿主始终判定支持指示条入口菜单。运行在桌面宿主进程。
 */
object EnableLauncherIndicatorEntry : YukiBaseHooker() {
    /** 定位 `IndicatorEntry$Companion` 并拦截其支持性判定，固定返回 true */
    override fun onHook() {
        //Source IndicatorEntry Companion
        "com.android.launcher3.search.IndicatorEntry\$Companion".toClass().resolve().apply {
            firstMethod { name = "isSupportIndicatorEntryMenu" }.intercept { true }
        }
    }
}