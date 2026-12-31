package com.luckyzyx.luckytool.hook.scopes.systemui

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.VariousClass
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.getOSVersionCode

/**
 * 移除状态栏底部与控制中心的网络监测警告提示。
 * 运行在 systemui 进程：按系统版本选择实现，并监听配置项 remove_control_center_networkwarn：
 * "0" 不处理，全部放行原实现；
 * "1" 拦下网络警告弹窗与底部文案点击；
 * "2" 在 "1" 的基础上再隐藏底部文案本身。
 * OS37 及以上走 OplusQSSecurityViewInteractor / OplusQSBottomViewController，
 * OS34~36 走 OplusQSSecurityController，更低版本走 OplusQSSecurityText。
 */
object RemoveStatusBarBottomNetworkWarn : YukiBaseHooker() {
    /** 按系统版本加载对应的网络警告处理 hooker。 */
    override fun onHook() {
        val osCode = getOSVersionCode
        when {
            osCode >= 37 -> loadHooker(StatusBarBottomNetworkWarnC17)
            osCode >= 34 -> loadHooker(StatusBarBottomNetworkWarn)
            else -> loadHooker(StatusBarBottomNetworkWarnOld)
        }
    }

    /**
     * OS34~36：拦截 OplusQSSecurityController 的网络警告弹窗与刷新处理。
     * showDeviceMonitoringDialog 在模式 1/2 返回 null 跳过；handleRefreshState 仅在模式 2 跳过。
     */
    object StatusBarBottomNetworkWarn : YukiBaseHooker() {
        /** 监听配置并安装弹窗、刷新两处拦截；未命中配置时用 proceed() 走原实现。 */
        override fun onHook() {
            // 配置可能被设置页热更新，dataChannel 回调会改写该变量
            var removeMode = preferences(ModulePrefs).getString("remove_control_center_networkwarn", "0")
            dataChannel.wait<String>("remove_control_center_networkwarn") { removeMode = it }

            //Source OplusQSSecurityController
            "com.oplus.systemui.qs.policy.OplusQSSecurityController".toClass().resolve().apply {
                firstMethod { name = "showDeviceMonitoringDialog" }.intercept { if (removeMode == "1" || removeMode == "2") null else proceed() }
                firstMethod { name = "handleRefreshState" }.intercept { if (removeMode == "2") null else proceed() }
            }
        }
    }

    /**
     * OS37 及以上：通过新的交互器与底部控制器隐藏网络警告。
     * C17 中 showSecurityDialog 是弹窗唯一入口（底部文案点击与开机广播都会走到）；
     * collectSecurityVisible 只负责写入底部文案可见性，置空后视图保持布局默认的 GONE。
     */
    object StatusBarBottomNetworkWarnC17 : YukiBaseHooker() {
        /** 监听配置并安装弹窗入口与底部文案可见性两处拦截。 */
        override fun onHook() {
            var removeMode = preferences(ModulePrefs).getString("remove_control_center_networkwarn", "0")
            dataChannel.wait<String>("remove_control_center_networkwarn") { removeMode = it }

            //Source OplusQSSecurityViewInteractor
            //弹窗唯一入口：底部文案点击与开机广播都会走它，拦下后不再构建设备监控对话框
            val interactorClass = "com.oplus.systemui.qs.policy.OplusQSSecurityViewInteractor".toClassOrNull()
            if (interactorClass == null) {
                YLog.debug("RemoveStatusBarBottomNetworkWarnC17: OplusQSSecurityViewInteractor not found, skip")
            } else {
                interactorClass.resolve().apply {
                    firstMethodOrNull { name = "showSecurityDialog" }?.intercept {
                        if (removeMode == "1" || removeMode == "2") null else proceed()
                    }
                }
            }
            //Source OplusQSBottomViewController
            //底部文案的可见性只由这个收集器写入，拦下后 qs_footer_security 一直是布局里的 GONE
            val bottomControllerClass = "com.oplus.systemui.qs.OplusQSBottomViewController".toClassOrNull()
            if (bottomControllerClass == null) {
                YLog.debug("RemoveStatusBarBottomNetworkWarnC17: OplusQSBottomViewController not found, skip")
            } else {
                bottomControllerClass.resolve().apply {
                    firstMethodOrNull { name = "collectSecurityVisible" }?.intercept {
                        if (removeMode == "2") null else proceed()
                    }
                }
            }
        }
    }

    /**
     * OS34 以下：拦截底部网络警告文案的点击与刷新状态。
     * handleClick 在模式 1/2 返回 null 拦下弹窗；handleRefreshState 仅在模式 2 跳过。
     */
    object StatusBarBottomNetworkWarnOld : YukiBaseHooker() {
        /** 监听配置并安装点击、刷新两处拦截；未命中配置时用 proceed() 走原实现。 */
        override fun onHook() {
            var removeMode = preferences(ModulePrefs).getString("remove_control_center_networkwarn", "0")
            dataChannel.wait<String>("remove_control_center_networkwarn") { removeMode = it }

            //Source OplusQSSecurityText
            VariousClass(
                "com.oplusos.systemui.qs.widget.OplusQSSecurityText", //C13
                "com.oplus.systemui.qs.widget.OplusQSSecurityText" //C14
            ).toClass().resolve().apply {
                firstMethod { name = "handleClick" }.intercept { if (removeMode == "1" || removeMode == "2") null else proceed() }
                firstMethod { name = "handleRefreshState" }.intercept { if (removeMode == "2") null else proceed() }
            }
        }
    }
}