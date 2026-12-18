package com.luckyzyx.luckytool.hook.scopes.directui

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker

/**
 * 移除桌面「常驻应用推荐」卡片。
 *
 * 拦截 AppBean 的卡片数据转换方法，使推荐卡片拿不到可展示的数据。
 */
object RemoveTouchAppRecommendCard : YukiBaseHooker() {

    /** 定位 AppBean 并把 toCardUIInfo 固定返回 null，推荐卡片因此不再展示 */
    override fun onHook() {
        //Source DirectUIMainViewMode -> AppBean
        "com.coloros.directui.repository.datasource.AppBean".toClass().resolve().apply {
            //返回 null 即跳过卡片内容构建，宿主不会添加该推荐卡片
            firstMethod { name = "toCardUIInfo" }.intercept { null }
        }
    }
}