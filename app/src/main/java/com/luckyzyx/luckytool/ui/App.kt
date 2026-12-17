package com.luckyzyx.luckytool.ui

import com.highcapable.yukihookapi.hook.xposed.application.ModuleApplication
import com.luckyzyx.luckytool.ui.service.XposedServiceBridge
import com.luckyzyx.luckytool.ui.shell.ShellSettingsController
import com.luckyzyx.luckytool.utils.NetProxy
import com.luckyzyx.luckytool.utils.PredictiveBackUtils

/**
 * 模块进程的 Application 入口：在进程启动时初始化 Xposed 激活检测桥、同步预测性返回手势开关，
 * 并在 Net 初始化完成后覆盖出网代理配置。
 */
class App : ModuleApplication() {

    /** 进程创建回调：按顺序完成三项与界面无关的初始化，顺序依赖见各步注释。 */
    override fun onCreate() {
        super.onCreate()

        // 激活检测走 XposedServiceBridge（订阅 YukiHook 的框架 service 观察）：
        // XposedServiceHelper 只有一个监听槽，YukiHook 的 LibXposedService 在 super.onCreate()
        // 里已经占过一次，这里再注册会把它顶掉，所以只订阅 observeFrameworkService、不注册监听
        XposedServiceBridge.init()
        // 预测性返回手势：启动时尝试把偏好同步到 ApplicationInfo。
        PredictiveBackUtils.apply(this, ShellSettingsController.get(this).predictiveBack)
        // 出网代理：Net 由 androidx-startup 在 ContentProvider 阶段初始化，早于这里，
        // 所以此刻覆盖 NetConfig.okHttpClient 不会被随后的初始化顶掉
        NetProxy.apply(this)
    }

}