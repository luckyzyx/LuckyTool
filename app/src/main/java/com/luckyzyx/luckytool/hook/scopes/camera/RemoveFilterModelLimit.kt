package com.luckyzyx.luckytool.hook.scopes.camera

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker

/**
 * 解除相机滤镜的机型序列号限制。
 *
 * 拦截滤镜列表的机型判断方法，使其恒返回 true，让所有机型都能显示完整滤镜列表。
 */
object RemoveFilterModelLimit : YukiBaseHooker() {

    /** 定位机型判断方法并固定返回 true */
    override fun onHook() {
        //Source SystemUtil
        "com.oplus.ocs.camera.ipusdk.processunit.filter.list.SystemUtil".toClass().resolve().apply {
            firstMethod { name = "isMarketNameContainSeriesNum" }.intercept { true }
        }
    }
}