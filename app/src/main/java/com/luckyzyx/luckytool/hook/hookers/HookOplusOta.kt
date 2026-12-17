package com.luckyzyx.luckytool.hook.hookers

import android.os.SystemProperties
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.hook.globals.HookGlobalSystemProperties
import com.luckyzyx.luckytool.hook.scopes.ota.EnableOpexLocalInstall
import com.luckyzyx.luckytool.hook.scopes.ota.HookNotificationHelper
import com.luckyzyx.luckytool.hook.scopes.ota.HookOTADialogHelper
import com.luckyzyx.luckytool.hook.scopes.ota.RemoveOTALocalUpdateVerity
import com.luckyzyx.luckytool.utils.DexkitUtils
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.getOSVersionCode

/**
 * 系统更新（com.oplus.ota）进程的 Hook 装载入口。
 *
 * 加载系统属性覆盖，随后在 DexKit 回调内装载 OTA 通知与弹窗 hooker，
 * 并按开关、系统版本与 Opex 开关选择性加载本地更新校验移除、Opex 本地安装 hooker。
 */
object HookOplusOta : YukiBaseHooker() {

    /** 装载系统属性覆盖，并在 DexKit 桥回调内按开关与版本条件装载各 OTA 子 hooker。 */
    override fun onHook() {
        loadHooker(HookGlobalSystemProperties)

        val osCode = getOSVersionCode


        // 本地更新失败时宿主使用的文案 key，保留以便对照日志排查
        //local_update_failed_not_match 安装包不匹配
        //local_update_failed_read_exception 读取文件错误
        //local_update_failed_not_exist 文件不存在
        //local_update_low_memory 存储空间不足不能安装

        //local_update_verify_failed 验证失败
        //unzip_file_failed 解压失败

        DexkitUtils.create(appInfo.sourceDir) { dexKitBridge ->
            // 拦截 OTA 通知栏提示
            loadHooker(HookNotificationHelper(dexKitBridge))
            // 拦截 OTA 更新弹窗
            loadHooker(HookOTADialogHelper(dexKitBridge))
            //移除OTA本地更新校验
            if (preferences(ModulePrefs).getBoolean("remove_ota_local_update_verity", false)) {
                loadHooker(RemoveOTALocalUpdateVerity(dexKitBridge))
            }
            //启用Opex本地安装
            if (preferences(ModulePrefs).getBoolean("enable_opex_local_install", false)) {
                // 仅 Opex 合并架构下宿主才走本地安装路径
                val opex = SystemProperties.getBoolean("oplus.opex.merge", false)
                if (osCode >= 30 && opex) loadHooker(EnableOpexLocalInstall(dexKitBridge))
            }
        }

    }
}