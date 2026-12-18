package com.luckyzyx.luckytool.hook.scopes.android

import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.ModulePrefs

/**
 * 应用更新红点显示模式：更新安装成功后，可按模式把包名加入“未启动列表”以控制红点展示。
 * 运行在 system_server 的包管理进程。
 */
object SetAppUpdateDotDisplayMode : YukiBaseHooker() {

    /** 宿主安装来源对象类名，部分版本以字符串以外的对象传递安装者信息 */
    private const val InstallSource = "com.android.server.pm.InstallSource"
    /** 包管理辅助类名，用于在更新成功后标记应用尚未启动 */
    private const val OplusPMHelper = "com.android.server.pm.OplusOsPackageManagerHelper"

    /** 读取模式并安装 PackageManagerServiceExtImpl.handleSuccessAtEndInHPPI 的后置拦截 */
    override fun onHook() {
        val mode = preferences(ModulePrefs).getString("set_app_update_dot_display_mode", "0")
        if (mode == "0") return

        //Source PackageManagerServiceExtImpl
        "com.android.server.pm.PackageManagerServiceExtImpl".toClass().resolve().apply {
            // 默认市场列表与标记方法都不依赖宿主实例，提前解析成句柄，运行期回调只做安全读取
            val defaultMarketList = firstFieldOrNull {
                name = "DEFAULT_MARKET_LIST";type = List::class
            }
            if (defaultMarketList == null) {
                YLog.error("SetAppUpdateDotDisplayMode DEFAULT_MARKET_LIST missing")
            }
            val addPkgToNotLaunchedList = OplusPMHelper.toClassOrNull()?.resolve()?.firstMethodOrNull {
                name = "addPkgToNotLaunchedList";parameters(String::class)
            }
            if (addPkgToNotLaunchedList == null) {
                YLog.error("SetAppUpdateDotDisplayMode addPkgToNotLaunchedList missing")
            }
            firstMethod {
                name = "handleSuccessAtEndInHPPI"
                parameterCount = 6
            }.hook {
                after {
                    val packName = arg(2).get<String>() ?: ""
                    val installSource = arg(3).get()

                    val isUpdate = arg(4).get<Boolean>() ?: false
                    val marketList = defaultMarketList?.get<List<String>>() ?: java.util.ArrayList()

                    val installerPackageName = installSource as? String
                        ?: installSource?.asResolver()
                            ?.firstFieldOrNull { name = "mInstallerPackageName" }
                            ?.get<String>() ?: ""

                    // 只有更新安装或来自默认应用市场的安装才需要标记为“未启动”
                    if (isUpdate || marketList.contains(installerPackageName)) {
                        if (mode == "1") {
                            if (addPkgToNotLaunchedList == null) {
                                YLog.error("SetAppUpdateDotDisplayMode addPkgToNotLaunchedList missing")
                            } else {
                                addPkgToNotLaunchedList.invoke(packName)
                            }
                        }
                    }
                }
            }
        }
    }
}