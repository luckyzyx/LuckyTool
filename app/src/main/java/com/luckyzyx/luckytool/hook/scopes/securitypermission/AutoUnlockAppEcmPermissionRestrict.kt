package com.luckyzyx.luckytool.hook.scopes.securitypermission

import android.app.Activity
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.EcmUtils

/**
 * 打开应用权限页时自动解除该应用的受限设置（ECM / AppOps 限制）。
 * 在宿主安全权限进程内拦截 PermissionGroupsActivity 的 onCreate，通过 EcmUtils 清理目标包的限制状态。
 */
object AutoUnlockAppEcmPermissionRestrict : YukiBaseHooker() {

    /**
     * 定位权限组 Activity，在 onCreate 前从 Intent 取出目标包名并尝试解除受限设置。
     */
    override fun onHook() {
        //Source PermissionGroupsActivity
        "com.oplusos.securitypermission.permission.PermissionGroupsActivity".toClass().resolve()
            .apply {
                firstMethod { name = "onCreate" }.hook {
                    before {
                        // 实例类型不符或 Intent / 包名缺失时直接跳过，不干扰页面启动
                        val activity = instance as? Activity ?: return@before
                        val intent = activity.intent ?: return@before
                        val packName = intent.getStringExtra("packageName")
                            ?: intent.getStringExtra("mPackageName")
                            ?: return@before
                        // EcmUtils 内部为抛错式反射定位，包一层兜底避免异常逃逸到宿主
                        runCatching { EcmUtils(activity).autoUnlockRestrictedSettings(packName) }
                            .onFailure {
                                YLog.error(
                                    "AutoUnlockAppEcmPermissionRestrict -> 解除受限设置失败",
                                    it
                                )
                            }
                    }
                }
            }
    }
}