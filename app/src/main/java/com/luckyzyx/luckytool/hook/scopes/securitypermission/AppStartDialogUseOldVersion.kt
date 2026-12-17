package com.luckyzyx.luckytool.hook.scopes.securitypermission

import android.app.Activity
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker

/**
 * 让应用启动确认弹窗使用旧版界面。
 * 在宿主安全权限进程内拦截确认弹窗 Activity 的 onCreate，向 Intent 写入版本参数 0。
 */
object AppStartDialogUseOldVersion : YukiBaseHooker() {

    /**
     * 定位启动确认弹窗 Activity，在 onCreate 执行前写入旧版弹窗标记。
     */
    override fun onHook() {
        //Source AppStartConfirmDialogActivity
        "com.oplusos.securitypermission.permission.ui.AppStartConfirmDialogActivity".toClass()
            .resolve().apply {
                firstMethod { name = "onCreate" }.hook {
                    before {
                        // 实例类型不符时跳过，避免强制转换崩溃；版本额外值 0 表示使用旧版确认弹窗
                        val activity = instance as? Activity ?: return@before
                        activity.intent?.putExtra("activity_start_confirm_version", 0)
                    }
                }
            }
    }
}