package com.luckyzyx.luckytool.hook.scopes.systemui

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker

/**
 * 移除开始录屏或投屏时的确认对话框。
 * 运行在 systemui 进程：拦截 MediaProjectionServiceHelper 的
 * hasProjectionPermission(Int, String) 并恒返回 true，直接视为已有授权而跳过确认弹窗。
 */
object RemoveStartRecordingOrCastingDialog : YukiBaseHooker() {
    /** 拦截录屏/投屏权限判断，恒返回 true 跳过确认对话框。 */
    override fun onHook() {
        //Source MediaProjectionServiceHelper
        "com.android.systemui.mediaprojection.MediaProjectionServiceHelper".toClass().resolve()
            .apply {
                firstMethod {
                    // 限定参数签名，避免命中同名重载
                    name = "hasProjectionPermission"
                    parameters(Int::class, String::class)
                    returnType = Boolean::class
                }.intercept { true }
            }
    }
}