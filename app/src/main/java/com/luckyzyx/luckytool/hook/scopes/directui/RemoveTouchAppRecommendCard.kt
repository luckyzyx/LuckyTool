package com.luckyzyx.luckytool.hook.scopes.directui

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker

object RemoveTouchAppRecommendCard : YukiBaseHooker() {
    override fun onHook() {
        //Source DirectUIMainViewMode -> AppBean
        "com.coloros.directui.repository.datasource.AppBean".toClass().resolve().apply {
            firstMethod { name = "toCardUIInfo" }.hook {
                intercept()
            }
        }
    }
}