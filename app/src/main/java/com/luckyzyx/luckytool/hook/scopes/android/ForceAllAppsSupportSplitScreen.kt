package com.luckyzyx.luckytool.hook.scopes.android

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.hookAll
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.ModulePrefs

/**
 * 强制所有应用支持分屏。
 * 运行在 system_server 的分屏管理服务中：开关开启时，厂商分屏策略判定与禁用列表检查均被改写为支持分屏，
 * 同时保留安全中心界面与隐藏包的特殊限制；开关关闭时各拦截点均放行原实现。
 */
object ForceAllAppsSupportSplitScreen : YukiBaseHooker() {

    /** 读取开关并监听配置变化，拦截分屏策略的多个判定入口。 */
    override fun onHook() {
        var isEnable =
            preferences(ModulePrefs).getBoolean("force_all_apps_support_split_screen", false)
        dataChannel.wait<Boolean>("force_all_apps_support_split_screen") { isEnable = it }

        //Source OplusSplitScreenManagerService
        "com.android.server.wm.OplusSplitScreenManagerService".toClass().resolve().apply {
            method {
                name = "supportsSplitScreenByVendorPolicy"
                parameters { it[0] == classOf<String>() && it[1] == classOf<String>() }
                parameterCount { it in 3..4 }
            }.hookAll {
                before {
                    if (!isEnable) return@before
                    val packageName = firstArg().get<String>() ?: ""
                    val activityName = arg(1).get<String>() ?: ""
//                    val candidate = arg(2).get<Boolean>() ?: false

                    //取不到包名时无法做策略判定，沿用宿主结果
                    if (packageName.isBlank()) return@before

                    //安全中心界面保持宿主限制，依赖缺失时同样回退宿主判定
                    val isSafeSenterUI = firstMethodOrNull {
                        name = "isSafeSenterUI"
                        parameterCount = 1
                    }?.of(instance)?.invoke<Boolean>(activityName) ?: run {
                        YLog.error("ForceAllAppsSupportSplitScreen: isSafeSenterUI not found, fallback")
                        return@before
                    }
                    if (isSafeSenterUI) return@before

                    //四参重载多带 userId，此时还要排除被隐藏的包；二参重载不做该检查
                    if (method.parameterCount == 4) {
                        val userId = lastArg().get<Int>() ?: 0
                        val isHidenPackage = firstMethodOrNull {
                            name = "isHidenPackage"
                            parameterCount = 2
                        }?.of(instance)?.invoke<Boolean>(packageName, userId) ?: run {
                            YLog.error("ForceAllAppsSupportSplitScreen: isHidenPackage not found, fallback")
                            return@before
                        }
                        if (isHidenPackage) return@before
                    }

                    //已排除特殊场景，强制判定为支持分屏
                    result = true
                }
            }
            //开关开启时禁用列表检查恒为 false，支持分屏窗口模式查询恒为 true
            firstMethod { name = "isInForbidActivityList" }.intercept { if (isEnable) false else proceed() }
            firstMethod { name = "supportsSplitScreenWindowingMode" }.intercept { if (isEnable) true else proceed() }
        }
    }
}