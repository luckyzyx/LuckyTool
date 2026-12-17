package com.luckyzyx.luckytool.hook.scopes.systemui

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.VariousClass
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog

/**
 * 打开状态栏时震动。
 *
 * 宿主用 mVibrateOnOpening 控制下拉面板时是否震动；这里在面板控制器构造、命令回调构造和状态栏启动时
 * 把该字段置为 true。找不到字段的宿主版本直接跳过对应 hook。
 */
object VibrateWhenOpeningTheStatusBar : YukiBaseHooker() {

    /** 日志统一前缀 */
    private const val TAG = "VibrateWhenOpeningTheStatusBar"

    /** 在多个持有 mVibrateOnOpening 的宿主类上打开震动开关。 */
    override fun onHook() {
        //Source PanelViewController -> config_vibrateOnIconAnimation
        VariousClass(
            "com.android.systemui.statusbar.phone.PanelViewController", //C13
            "com.android.systemui.shade.NotificationPanelViewController" //C14
        ).toClass().resolve().apply {
            // 先在 onHook 里解析字段，字段缺失时整个构造 hook 都不装，避免运行期回调里抛错
            val vibrateOnOpening = firstFieldOrNull { name = "mVibrateOnOpening" }
            if (vibrateOnOpening != null) {
                firstConstructor().hook {
                    after {
                        vibrateOnOpening.copy().of(instance).set(true)
                    }
                }
            } else YLog.debug("$TAG mVibrateOnOpening not found in PanelViewController")
        }

        //Source StatusBarCommandQueueCallbacks -> config_vibrateOnIconAnimation
        VariousClass(
            "com.android.systemui.statusbar.phone.StatusBarCommandQueueCallbacks", //C13
            "com.android.systemui.statusbar.phone.CentralSurfacesCommandQueueCallbacks" //C14
        ).toClass().resolve().apply {
            firstFieldOrNull { name = "mVibrateOnOpening" }?.let {
                firstConstructor().hook {
                    after {
                        it.copy().of(instance).set(true)
                    }
                }
            } ?: YLog.debug("$TAG mVibrateOnOpening not found in command queue callbacks")
        }

        //Source PanelViewController -> config_vibrateOnIconAnimation
        "com.android.systemui.statusbar.phone.StatusBar".toClassOrNull()?.resolve()?.apply {
            firstFieldOrNull { name = "mVibrateOnOpening" }?.let {
                firstMethod { name = "start" }.hook {
                    after {
                        it.copy().of(instance).set(true)
                    }
                }
            } ?: YLog.debug("$TAG mVibrateOnOpening not found in StatusBar")
        }
    }
}