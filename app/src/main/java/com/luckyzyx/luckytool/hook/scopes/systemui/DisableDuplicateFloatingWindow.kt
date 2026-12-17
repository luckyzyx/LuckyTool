package com.luckyzyx.luckytool.hook.scopes.systemui

import android.view.View
import androidx.core.view.isVisible
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.getOSVersionCode

/**
 * 禁用剪贴板悬浮预览：拦截剪贴板浮层的 showSinglePreview 回调，
 * 把预览视图隐藏，避免复制内容后弹出重复的悬浮窗。
 */
object DisableDuplicateFloatingWindow : YukiBaseHooker() {
    /** 安装 C13 与 C14+ 两套剪贴板浮层的隐藏 hook */
    override fun onHook() {
        //宿主版本号用于区分 ClipBoardOverlay 新旧实现
        val osCode = getOSVersionCode

        //Source ClipboardOverlayController C13
        "com.android.systemui.clipboardoverlay.ClipboardOverlayController".toClass().resolve()
            .apply {
                val method = firstMethodOrNull { name = "showSinglePreview" }
                if (method == null) {
                    YLog.debug("DisableDuplicateFloatingWindow showSinglePreview not found (ClipboardOverlayController)")
                } else method.hook {
                    after {
                        firstArg().get<View>()?.isVisible = false
                        firstFieldOrNull { name = "mView" }?.of(instance)?.get<View>()
                            ?.let { it.isVisible = false }
                    }
                }
            }

        if (osCode < 30) return

        //Source ClipboardOverlayView C14
        "com.android.systemui.clipboardoverlay.ClipboardOverlayView".toClass().resolve().apply {
            val method = firstMethodOrNull { name = "showSinglePreview" }
            if (method == null) {
                YLog.debug("DisableDuplicateFloatingWindow showSinglePreview not found (ClipboardOverlayView)")
            } else method.hook {
                after {
                    firstArg().get<View>()?.isVisible = false
                    instance<View>().isVisible = false
                }
            }
        }
    }
}