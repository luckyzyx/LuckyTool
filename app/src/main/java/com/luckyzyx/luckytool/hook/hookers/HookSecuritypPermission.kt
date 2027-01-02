package com.luckyzyx.luckytool.hook.hookers

import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.hook.scopes.securitypermission.AppStartDialogUseOldVersion
import com.luckyzyx.luckytool.hook.scopes.securitypermission.AutoUnlockAppEcmPermissionRestrict
import com.luckyzyx.luckytool.hook.scopes.securitypermission.EnableAlwaysAllowAppStartDialog
import com.luckyzyx.luckytool.hook.scopes.securitypermission.HideAppHideEntry
import com.luckyzyx.luckytool.utils.DexkitUtils
import com.luckyzyx.luckytool.utils.ModulePrefs

/**
 * 权限管理（com.oplus.securitypermission）进程的 Hook 装载入口。
 *
 * 按开关启用始终允许启动应用对话框，使用旧版跳转应用对话框，自动解锁应用权限管理授权限制，
 * 并隐藏权限与隐私面板中的「应用隐藏」入口。
 */
object HookSecuritypPermission : YukiBaseHooker() {

    /** 在 DexKit 桥回调内按开关装载始终允许启动对话框 hooker，随后装载不依赖 DexKit 的 hooker。 */
    override fun onHook() {

        DexkitUtils.create(appInfo.sourceDir) { dexKitBridge ->
            //启用始终允许启动应用对话框
            if (preferences(ModulePrefs).getBoolean("enable_always_allow_app_start_dialog", false)) {
                loadHooker(EnableAlwaysAllowAppStartDialog(dexKitBridge))
            }
        }

        //使用旧版跳转应用对话框
        // 该 hooker 不依赖 DexKit，放在桥回调外加载
        if (preferences(ModulePrefs).getBoolean("app_start_dialog_use_old_version", false)) {
            loadHooker(AppStartDialogUseOldVersion)
        }
        //自动解锁应用权限管理授权限制
        if (preferences(ModulePrefs).getBoolean("auto_unlock_app_ecm_permission_restrict", false)) {
            loadHooker(AutoUnlockAppEcmPermissionRestrict)
        }
        //隐藏权限与隐私中的「应用隐藏」入口
        if (preferences(ModulePrefs).getBoolean("hide_app_hide_entry", false)) {
            loadHooker(HideAppHideEntry)
        }
    }
}