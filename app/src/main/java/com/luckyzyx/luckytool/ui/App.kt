package com.luckyzyx.luckytool.ui

import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.annotation.ExperimentalCoilApi
import coil3.network.CacheStrategy
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import com.drake.net.NetConfig
import com.highcapable.yukihookapi.hook.xposed.application.ModuleApplication
import com.itos.coui.material3.CouiMaterial3Style
import com.itos.coui.theme.Coui
import com.luckyzyx.luckytool.ui.service.XposedServiceBridge
import com.luckyzyx.luckytool.ui.shell.ShellSettingsController
import com.luckyzyx.luckytool.ui.theme.UiMode
import com.luckyzyx.luckytool.utils.NetProxy
import com.luckyzyx.luckytool.utils.PredictiveBackUtils
import okhttp3.Call

/**
 * 模块进程的 Application 入口：初始化 COUI 默认样式和 Xposed 激活检测桥、同步预测性返回手势开关，
 * 在 Net 初始化完成后覆盖出网代理配置，并把 Coil 图片请求接到同一个 OkHttp 客户端上。
 */
class App : ModuleApplication() {

    private companion object {
        /** Application 在主线程创建，同一进程内重建实例时沿用已注册的样式。 */
        var couiInitialized = false
    }

    /** 进程创建时完成一次性初始化，顺序依赖见各步注释。 */
    override fun onCreate() {
        super.onCreate()

        // 仅注册一次 M3 适配策略。切换外观和取色只改变 Compose 主题作用域。
        if (UiMode.Coui.isAvailable && !couiInitialized) {
            Coui.initialize(defaultStyle = CouiMaterial3Style())
            couiInitialized = true
        }

        // 激活检测走 XposedServiceBridge（订阅 YukiHook 的框架 service 观察）：
        // XposedServiceHelper 只有一个监听槽，YukiHook 的 LibXposedService 在 super.onCreate()
        // 里已经占过一次，这里再注册会把它顶掉，所以只订阅 observeFrameworkService、不注册监听
        XposedServiceBridge.init()
        // 预测性返回手势：启动时尝试把偏好同步到 ApplicationInfo。
        PredictiveBackUtils.apply(this, ShellSettingsController.get(this).predictiveBack)
        // 出网代理：Net 由 androidx-startup 在 ContentProvider 阶段初始化，早于这里，
        // 所以此刻覆盖 NetConfig.okHttpClient 不会被随后的初始化顶掉
        NetProxy.apply(this)
        configureImageLoader()
    }

    /**
     * 配置 Coil 全局图片加载器：贡献者头像等图片请求复用同一个 OkHttp 客户端，
     * 设置页的手动代理同样生效。Coil 会缓存 NetworkClient，这里用转发工厂让每次 newCall
     * 都从 NetConfig 取当前客户端，因此修改代理设置后无需重建 ImageLoader；
     * 单例在应用启动阶段安全登记，首次图片请求时才创建。
     */
    @OptIn(ExperimentalCoilApi::class)
    private fun configureImageLoader() {
        val relayCallFactory = Call.Factory { request -> NetConfig.okHttpClient.newCall(request) }
        SingletonImageLoader.setSafe { context ->
            ImageLoader.Builder(context)
                .components {
                    add(
                        OkHttpNetworkFetcherFactory(
                            callFactory = { relayCallFactory },
                            cacheStrategy = { CacheStrategy.DEFAULT },
                        ),
                    )
                }
                .build()
        }
    }
}