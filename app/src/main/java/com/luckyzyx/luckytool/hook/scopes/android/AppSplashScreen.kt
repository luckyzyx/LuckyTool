package com.luckyzyx.luckytool.hook.scopes.android

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.utils.ModulePrefs

/**
 * 禁用应用启动时的启动画面（Splash Screen）。
 * 运行在 system_server 的窗口管理流程中：开关开启时拦截启动窗口的创建入口并跳过，
 * 应用启动后直接显示内容窗口；关闭时走原实现。
 */
object AppSplashScreen : YukiBaseHooker() {

    /** 读取开关并拦截启动窗口的展示方法，开启时返回空结果跳过创建。 */
    override fun onHook() {
        val isEnable = preferences(ModulePrefs).getBoolean("disable_splash_screen", false)

        //Source StartingSurfaceController
        "com.android.server.wm.StartingSurfaceController".toClass().resolve().apply {
            firstMethod {
                name = "showStartingWindow"
                parameterCount = 5
            }.intercept {
                //开启时返回 null 跳过启动窗口创建，关闭时继续原实现
                if (isEnable) null else proceed()
            }
        }
    }
}