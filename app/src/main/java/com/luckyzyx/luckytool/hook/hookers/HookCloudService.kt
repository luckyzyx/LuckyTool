package com.luckyzyx.luckytool.hook.hookers

import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.hook.scopes.cloudservice.DisableForcedBackupAppList
import com.luckyzyx.luckytool.hook.scopes.cloudservice.RemoveNetworkRestriction
import com.luckyzyx.luckytool.utils.DexkitUtils
import com.luckyzyx.luckytool.utils.ModulePrefs

/**
 * 云服务进程的装载入口。
 * 移除网络限制需要 DexKit 定位混淆类，在桥回调内按开关加载；禁用强制备份应用列表不依赖 DexKit，
 * 在桥外直接按开关加载。
 */
object HookCloudService : YukiBaseHooker() {
    /** 读取模块开关，分别加载 DexKit 定位的网络限制移除与不使用 DexKit 的备份选项 hooker */
    override fun onHook() {
        DexkitUtils.create(appInfo.sourceDir) { dexKitBridge ->
            //移除网络限制
            if (preferences(ModulePrefs).getBoolean("remove_network_limit", false)) {
                loadHooker(RemoveNetworkRestriction(dexKitBridge))
            }
        }

        //禁用强制备份应用列表，避免系统强制备份指定应用
        if (preferences(ModulePrefs).getBoolean("disable_forced_backup_app_list", false)) {
            loadHooker(DisableForcedBackupAppList)
        }
    }
}