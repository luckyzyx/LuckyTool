package com.luckyzyx.luckytool.hook.scopes.android

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker

/**
 * 关闭恶意应用启动拦截。
 * 运行在 system_server 的应用启动流程中：宿主检查恶意拦截标记的方法被拦截后返回 null，
 * 表示不命中恶意应用判定，启动流程不再被拦截；开关由 hooker 的加载与否决定，无额外配置。
 */
object DisableMaliciousAppIntercept : YukiBaseHooker() {

    /** 拦截启动确认管理器中的恶意拦截检查，始终返回 null 跳过拦截。 */
    override fun onHook() {
        //Source OplusAppStartConfirmManager
        "com.android.server.wm.OplusAppStartConfirmManager".toClass().resolve().apply {
            firstMethod { name = "checkMaliciousIntercept" }.intercept { null }
        }
    }
}