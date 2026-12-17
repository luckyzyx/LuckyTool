package com.luckyzyx.luckytool.hook.scopes.android

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.utils.ModulePrefs

/** 移除状态栏顶部悬浮通知：拦截 AlertWindowNotification 的发帖流程，开关开启时不再显示提示。 */
object RemoveStatusBarTopNotification : YukiBaseHooker() {
    /** 读取开关并安装 AlertWindowNotification.onPostNotification 的链式拦截 */
    override fun onHook() {
        val isEnable = preferences(ModulePrefs).getBoolean("remove_statusbar_top_notification", false)

        //Source AlertWindowNotification
        "com.android.server.wm.AlertWindowNotification".toClass().resolve().apply {
            firstMethod { name = "onPostNotification" }.intercept { if (isEnable) null else proceed() }
        }
    }
}