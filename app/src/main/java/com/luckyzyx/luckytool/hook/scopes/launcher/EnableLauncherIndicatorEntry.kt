package com.luckyzyx.luckytool.hook.scopes.launcher

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker

object EnableLauncherIndicatorEntry : YukiBaseHooker() {
    override fun onHook() {
        //Source IndicatorEntry Companion
        "com.android.launcher3.search.IndicatorEntry\$Companion".toClass().resolve().apply {
            firstMethod { name = "isSupportIndicatorEntryMenu" }.intercept { true }
        }
    }
}