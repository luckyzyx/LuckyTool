package com.luckyzyx.luckytool.hook.scopes.android

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.VariousClass
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.utils.ModulePrefs

/**
 * 移除 ADB 安装确认弹窗。
 * 运行在 system_server 的包安装拦截链路中：开关开启时拦截宿主对 ADB 安装的拦截判定并直接放行，
 * 关闭时走原实现，保持系统默认的确认流程。
 */
object ADBInstallConfirm : YukiBaseHooker() {

    /** 读取开关并拦截 ADB 安装阶段的拦截判定，开关开启时跳过原实现。 */
    override fun onHook() {
        val isEnable = preferences(ModulePrefs).getBoolean("remove_adb_install_confirm", false)

        //Source OplusPackageInstallInterceptManager
        VariousClass(
            "com.android.server.pm.ColorPackageInstallInterceptManager", //A11
            "com.android.server.pm.OplusPackageInstallInterceptManager"
        ).toClass().resolve().apply {
            firstMethod { name = "allowInterceptAdbInstallInInstallStage" }.intercept {
                //开启时返回 false 跳过宿主的拦截处理，关闭时继续原实现
                if (isEnable) false else proceed()
            }
        }
    }
}