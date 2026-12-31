package com.luckyzyx.luckytool.hook.scopes.settings

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.ModulePrefs

/**
 * 强制显示自动息屏的「永久」选项，运行在 Android 13 及以上的设置进程。
 *
 * 设置页的自动息屏菜单由 CustomizeFeatureUtils.isShowNeverTimeout() 决定是否追加值为 86400000 的永久项，
 * 该判断默认读取 App 特性 com.android.settings.show_never_timeout；部分 ColorOS 15/16/17 机型不再下发该特性，
 * 只靠 AppFeatureProvider 覆写仍可能拿不到。模块开关开启时直接拦截该判断返回 true，
 * 并跳过菜单打开时 ExpUstUtils.checkDefaultTimeOutAvailable() 对 86400000 的回退。
 */
object ShowNeverTimeout : YukiBaseHooker() {

    /** 读取模块开关，拦截永不息屏判断并跳过默认超时回退。 */
    override fun onHook() {
        if (!preferences(ModulePrefs).getBoolean("enable_show_never_timeout", false)) return

        //Source CustomizeFeatureUtils
        "com.oplus.settings.utils.CustomizeFeatureUtils".toClassOrNull()?.resolve()?.apply {
            firstMethodOrNull {
                name = "isShowNeverTimeout"
                emptyParameters()
                returnType = Boolean::class
            }?.hook {
                before {
                    result = true
                }
            } ?: YLog.debug("ShowNeverTimeout -> isShowNeverTimeout not found, skip")
        } ?: YLog.debug("ShowNeverTimeout -> CustomizeFeatureUtils not found, skip")

        //Source ExpUstUtils
        "com.oplus.settings.utils.ExpUstUtils".toClassOrNull()?.resolve()?.apply {
            firstMethodOrNull {
                name = "checkDefaultTimeOutAvailable"
                emptyParameters()
                returnType = Void.TYPE
            }?.intercept {
                //开关开启时保留 86400000，不执行按默认超时回写的分支
                null
            } ?: YLog.debug("ShowNeverTimeout -> checkDefaultTimeOutAvailable not found, skip")
        } ?: YLog.debug("ShowNeverTimeout -> ExpUstUtils not found, skip")
    }
}