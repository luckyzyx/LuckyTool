package com.luckyzyx.luckytool.hook.scopes.systemui

import android.content.Context
import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog

/**
 * 全景息屏显示时隐藏状态栏，运行在 SystemUI 进程。
 * 拦截 KeyguardStatusBarViewExImpl.hookDozingState：当宿主进入 doze 且 AodData
 * 判定为全景 AOD 时返回 false，停止在息屏界面显示状态栏；依赖缺失时放行原实现。
 */
object HidePanoramicAodStatusBar : YukiBaseHooker() {

    /** 解析 AodData 类并在 KeyguardStatusBarViewExImpl 上挂载 doze 状态判断 hook。 */
    override fun onHook() {
        //Source AodData
        // 在 onHook 阶段解析一次类，运行期回调不再做抛错式 resolve
        val aodData = "com.oplus.systemui.aod.aodclock.constant.AodData".toClass().resolve()

        //Source KeyguardStatusBarViewExImpl
        "com.oplus.systemui.statusbar.phone.KeyguardStatusBarViewExImpl".toClass().resolve().apply {
            firstMethod {
                name = "hookDozingState"
                parameters(Boolean::class)
                returnType = Boolean::class
            }.hook {
                before {
                    val context = firstFieldOrNull { type = Context::class }?.of(instance)
                        ?.get<Context>() ?: run {
                        YLog.debug("HidePanoramicAodStatusBar -> 未找到 Context，放行原实现")
                        return@before
                    }
                    val aodDataInstance = aodData.firstMethodOrNull {
                        name = "getInstance"
                        parameters(Context::class)
                    }?.invoke(context) ?: run {
                        YLog.debug("HidePanoramicAodStatusBar -> 未找到 AodData.getInstance，放行原实现")
                        return@before
                    }
                    val isPanoramicAod = aodDataInstance.asResolver().firstMethodOrNull {
                        name = "isPanoramicAod"
                    }?.invoke<Boolean>() ?: run {
                        YLog.debug("HidePanoramicAodStatusBar -> 未找到 isPanoramicAod，放行原实现")
                        return@before
                    }
                    // 只有宿主传入 dozing=true 且确实处于全景 AOD 时才强制返回 false 隐藏状态栏
                    if (arg(0).get<Boolean>() ?: false && isPanoramicAod) result = false
                }
            }
        }
    }
}