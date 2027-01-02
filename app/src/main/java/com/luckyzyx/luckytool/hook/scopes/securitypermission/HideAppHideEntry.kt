package com.luckyzyx.luckytool.hook.scopes.securitypermission

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker

/**
 * 隐藏「设置 → 权限与隐私 → 应用隐藏」入口，运行在权限管理（com.oplus.securitypermission）进程。
 *
 * 拦截 AppHiddenPreferenceController 的可用性判定并返回 false，使该卡片返回 UNSUPPORTED_ON_DEVICE(3)
 * 从隐私面板移除，网格布局自动重排且不留空白。
 */
object HideAppHideEntry : YukiBaseHooker() {

    /** 权限与隐私面板中「应用隐藏」卡片对应的控制器类名 */
    private const val APP_HIDDEN_PREFERENCE_CONTROLLER =
        "com.oplusos.securitypermission.privacy.controller.AppHiddenPreferenceController"

    /** 定位应用隐藏控制器并同时拦截静态与实例可用性检查方法。 */
    override fun onHook() {
        hookAppHiddenController()
    }

    /**
     * 拦截 AppHiddenPreferenceController 的可用性查询，固定返回 false 以隐藏卡片。
     * 同时拦截静态 isPreferenceAvailable 与实例 checkPreferenceAvailable，避免外部静态调用绕过。
     */
    private fun hookAppHiddenController() {
        //Source AppHiddenPreferenceController (C16)
        APP_HIDDEN_PREFERENCE_CONTROLLER.toClass().resolve().apply {
            firstMethod {
                name = "isPreferenceAvailable"
                emptyParameters()
                returnType = Boolean::class
            }.intercept { false }
            firstMethod {
                name = "checkPreferenceAvailable"
                emptyParameters()
                returnType = Boolean::class
            }.intercept { false }
        }
    }
}