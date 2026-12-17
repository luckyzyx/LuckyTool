package com.luckyzyx.luckytool.hook.scopes.systemui

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.VariousClass
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog

/**
 * 移除状态栏高性能模式（GT 模式）图标。
 * 运行在 systemui 进程：在 PhoneStatusBarPolicyEx 的 updateHighPerformanceIcon 执行前，
 * 把实例字段 highPerformanceMode 置为 false，使图标刷新时按未开启处理而不再显示。
 */
object RemoveHighPerformanceModeIcon : YukiBaseHooker() {
    /** 拦截高性能图标刷新方法，进入前把 highPerformanceMode 置为 false 隐藏图标。 */
    override fun onHook() {
        //Source PhoneStatusBarPolicyEx
        VariousClass(
            "com.oplusos.systemui.statusbar.phone.PhoneStatusBarPolicyEx",
            "com.oplus.systemui.statusbar.phone.OplusPhoneStatusBarPolicyExImpl" //C14
        ).toClass().resolve().apply {
            // 通过无参方法定位具体版本的图标刷新入口
            firstMethod {
                name = "updateHighPerformanceIcon"
                emptyParameters()
            }.hook {
                before {
                    // 只改字段值不跳过原方法，让宿主按未开启状态自行刷新图标；字段缺失时记日志并保留原行为
                    val field = firstFieldOrNull { name = "highPerformanceMode" }
                    if (field == null) {
                        YLog.error("RemoveHighPerformanceModeIcon: highPerformanceMode not found")
                    } else field.of(instance).set(false)
                }
            }
        }
    }
}