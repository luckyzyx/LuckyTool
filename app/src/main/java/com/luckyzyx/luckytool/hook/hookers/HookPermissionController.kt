package com.luckyzyx.luckytool.hook.hookers

import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.hook.globals.HookGlobalFeatureConfig
import com.luckyzyx.luckytool.hook.scopes.permissioncontroller.RemoveStoragePermissionExceptionDialog
import com.luckyzyx.luckytool.utils.DexkitUtils
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.getOSVersionCode

/**
 * 权限控制器（com.android.permissioncontroller）进程的 Hook 装载入口。
 *
 * 装载全局特性配置覆盖；系统版本号低于 37 且开关开启时移除存储权限异常对话框。
 */
object HookPermissionController : YukiBaseHooker() {

    /** 装载全局特性配置，并在 DexKit 桥回调内按版本与开关条件装载存储权限异常对话框移除 hooker。 */
    override fun onHook() {
        val osCode = getOSVersionCode

        loadHooker(HookGlobalFeatureConfig)

        DexkitUtils.create(appInfo.sourceDir) { dexKitBridge ->

            // 高版本宿主已不需要该对话框移除，仅在 osCode < 37 时按开关装载
            val storageDialog =
                preferences(ModulePrefs).getBoolean("remove_storage_permission_exception_dialog", false)
            if (osCode < 37 && storageDialog) {
                loadHooker(RemoveStoragePermissionExceptionDialog(dexKitBridge))
            }

        }
    }
}