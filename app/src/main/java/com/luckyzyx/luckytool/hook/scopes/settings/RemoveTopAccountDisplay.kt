package com.luckyzyx.luckytool.hook.scopes.settings

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.utils.A13
import com.luckyzyx.luckytool.utils.SDK

/**
 * 移除设置顶部的账号显示，运行在设置进程。
 * 拦截账号入口控制器的可用性判断：Android 13 起宿主改用 checkAvailable，返回 false；
 * 更早版本拦截 getAvailabilityStatus 并返回 3（不可用）。
 */
object RemoveTopAccountDisplay : YukiBaseHooker() {
    /** 安装 hook：按系统版本选择要拦截的账号可用性方法 */
    override fun onHook() {
        //Source UserPreferenceController
        "com.oplus.settings.feature.homepage.user.UserPreferenceController".toClass().resolve()
            .apply {
                firstMethod {
                    // Android 13 起宿主把可用性判断改名为 checkAvailable
                    name = if (SDK >= A13) "checkAvailable"
                    else "getAvailabilityStatus"
                }.intercept {
                    // 新版本用 false 表示隐藏，旧版本用 3 表示不可用
                    if (SDK >= A13) false else 3
                }
            }
    }
}