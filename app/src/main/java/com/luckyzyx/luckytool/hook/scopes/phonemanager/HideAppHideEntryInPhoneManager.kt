package com.luckyzyx.luckytool.hook.scopes.phonemanager

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker

/**
 * 隐藏「手机管家 → 工具箱 → 应用隐藏」入口，运行在手机管家（com.coloros.phonemanager）进程。
 *
 * 拦截工具箱隐私分类下的 AppHideItem.isEnable 并返回 false，使该工具项不再注册到工具箱列表。
 */
object HideAppHideEntryInPhoneManager : YukiBaseHooker() {

    /** 手机管家工具箱中「应用隐藏」条目类名 */
    private const val APP_HIDE_ITEM = "com.oplus.phonemanager.toolbox.model.privacy.AppHideItem"

    /** 定位应用隐藏工具项并拦截其启用判定。 */
    override fun onHook() {
        hookAppHideToolItem()
    }

    /** 拦截 AppHideItem.isEnable，固定返回 false 以从工具箱中移除该入口。 */
    private fun hookAppHideToolItem() {
        //Source AppHideItem (C16)
        APP_HIDE_ITEM.toClass().resolve().apply {
            firstMethod {
                name = "isEnable"
                emptyParameters()
                returnType = Boolean::class
            }.intercept { false }
        }
    }
}