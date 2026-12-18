package com.luckyzyx.luckytool.hook.scopes.uiengine

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker

/**
 * 移除 AOD 通知的区域白名单限制（SystemUI 进程）。
 *
 * AOD 通知行会通过 EGView 的 BaseView 判断自己是否落在可显示区域内，
 * 恒返回 true 后所有通知都按展开区域处理，不再被白名单区域过滤掉。
 */
object RemoveAodNotificationWhitelist : YukiBaseHooker() {

    /** 拦截 BaseView 的区域判定，让 AOD 通知始终被视为可显示。 */
    override fun onHook() {
        //Source NotificationView -> BaseView
        "com.oplus.egview.widget.BaseView".toClass().resolve().apply {
            firstMethod { name = "isExpRegion" }.intercept { true }
        }
    }
}