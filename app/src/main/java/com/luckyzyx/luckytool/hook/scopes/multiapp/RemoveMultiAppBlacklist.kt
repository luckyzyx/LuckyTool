package com.luckyzyx.luckytool.hook.scopes.multiapp

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker

/**
 * 多应用（应用双开）黑名单加载的 hooker。
 *
 * MultiAppBlackListUpdateHelper.loadMultiappBlackListConfig 负责把宿主维护的「不允许双开」黑名单
 * 加载进内存；拦截成直接返回 null 后黑名单不会被填充，可双开的应用列表也就不受宿主黑名单限制。
 */
object RemoveMultiAppBlacklist : YukiBaseHooker() {

    /**
     * 定位多应用黑名单更新助手类，并拦截其黑名单配置加载方法，使该方法跳过原实现直接返回 null。
     */
    override fun onHook() {
        //Source MultiAppBlackListUpdateHelper
        "com.oplus.multiapp.utils.MultiAppBlackListUpdateHelper".toClass().resolve().apply {
            firstMethod { name = "loadMultiappBlackListConfig" }.intercept {
                //跳过原实现并返回 null：黑名单不加载，宿主不会再按黑名单屏蔽应用
                null
            }
        }
    }
}