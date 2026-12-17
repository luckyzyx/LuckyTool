package com.luckyzyx.luckytool.hook.scopes.android

import android.util.ArraySet
import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.ModulePrefs

/** 移除应用卸载按钮黑名单：配置加载完成后清空隐藏卸载按钮的包名列表，让所有应用都能显示卸载入口。 */
object RemoveAppUninstallButtonBlackList : YukiBaseHooker() {
    /** 读取开关并安装 OplusUninstallableConfigManager.loadUninstallableConfig 的后置拦截 */
    override fun onHook() {
        val isEnable = preferences(ModulePrefs).getBoolean("remove_app_uninstall_button_blacklist", false)

        //Source OplusUninstallableConfigManager
        "com.android.server.pm.OplusUninstallableConfigManager".toClass().resolve().apply {
            firstMethod { name = "loadUninstallableConfig" }.hook {
                after {
                    if (!isEnable) return@after
                    // 普通隐藏列表与软隐藏列表分别存放，缺失时只记日志并跳过对应列表
                    val icon = firstFieldOrNull { name = "mHideUninstallIcon" }?.of(instance)?.get()
                    if (icon == null) {
                        YLog.error("RemoveAppUninstallButtonBlackList mHideUninstallIcon missing")
                    } else {
                        icon.asResolver().firstFieldOrNull { name = "mList" }
                            ?.get<ArraySet<String>>()?.clear()
                    }
                    val iconSoft = firstFieldOrNull { name = "mHideUninstallIconSoft" }?.of(instance)?.get()
                    if (iconSoft == null) {
                        YLog.error("RemoveAppUninstallButtonBlackList mHideUninstallIconSoft missing")
                    } else {
                        iconSoft.asResolver().firstFieldOrNull { name = "mList" }
                            ?.get<ArraySet<String>>()?.clear()
                    }
                }
            }
        }
    }
}