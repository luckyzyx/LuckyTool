package com.luckyzyx.luckytool.hook.scopes.android

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.utils.ModulePrefs

/**
 * 强制允许安装 32 位应用。
 * 运行在 system_server 的包管理流程中：开关开启时让宿主的 32 位安装检查始终通过，
 * 使仅提供 32 位 so 的应用也能正常安装；开关关闭时 hook 不安装，保持系统原限制。
 */
object ForceEnable32BitSupport : YukiBaseHooker() {

    /** 读取开关，开启时拦截 32 位安装检查并返回允许。 */
    override fun onHook() {
        val isEnable = preferences(ModulePrefs).getBoolean("force_enable_32_bit_support", false)
        //关闭时不安装 hook，保留系统对 32 位应用的限制
        if (!isEnable) return

        //Source OplusPackageManagerHelper
        "com.android.server.pm.OplusPackageManagerHelper".toClass().resolve().apply {
            firstMethod { name = "allowInstall32BitApp" }.intercept { true }
        }
    }
}