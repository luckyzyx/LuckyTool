package com.luckyzyx.luckytool.hook.scopes.otherapp

import android.app.Activity
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.ModulePrefs

/**
 * 解锁 Alpha Backup Pro 的 hooker 对象。
 *
 * 开关开启时，在 Pro 版 HomeActivity 的 onCreate 之前向启动 Intent 写入
 * licenseState=valid_licence，让应用以已授权状态启动。
 */
object HookAlphaBackupPro : YukiBaseHooker() {

    /**
     * 读取「去除许可证校验」开关；开启时挂钩 HomeActivity.onCreate，
     * 在 before 回调里改写 Intent 附加项。找不到 onCreate 时只记录日志。
     */
    override fun onHook() {
        //是否解锁 Pro（跳过许可证校验），默认关闭
        val isPro = preferences(ModulePrefs).getBoolean("remove_check_license", false)
        if (!isPro) return
        //Source HomeActivity
        "com.ruet_cse_1503050.ragib.appbackup.pro.activities.HomeActivity".toClass().resolve().apply {
            firstMethodOrNull { name = "onCreate" }?.hook {
                before {
                    // 取实例失败或写 Intent 失败都只记日志，不中断启动流程
                    runCatching {
                        instance<Activity>().intent.putExtra("licenseState", "valid_licence")
                    }.onFailure {
                        YLog.error("HookAlphaBackupPro: set licenseState failed", it)
                    }
                }
            } ?: YLog.error("HookAlphaBackupPro: HomeActivity.onCreate not found")
        }
    }
}