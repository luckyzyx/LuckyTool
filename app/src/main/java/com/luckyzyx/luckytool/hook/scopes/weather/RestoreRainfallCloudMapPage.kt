package com.luckyzyx.luckytool.hook.scopes.weather

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker

/**
 * 恢复被宿主隐藏的降雨云图页面入口（天气进程）。
 *
 * 天气首页会通过 IndexOperationsManager 判断当前版本是否支持索引操作特性，
 * 返回 false 后宿主不再把降雨云图这一入口纳入页面，从而恢复该页面。
 */
object RestoreRainfallCloudMapPage : YukiBaseHooker() {

    /** 拦截特性支持判定，恒返回 false 以恢复降雨云图页面。 */
    override fun onHook() {
        //Source IndexOperationsManager
        // 低版本天气没有该类，缺失时不影响宿主其余功能
        "com.oplus.weather.indexoperations.IndexOperationsManager".toClassOrNull()?.resolve()
            ?.apply {
                firstMethod { name = "supportIndexOperationsFeature" }.intercept { false }
            }
    }
}