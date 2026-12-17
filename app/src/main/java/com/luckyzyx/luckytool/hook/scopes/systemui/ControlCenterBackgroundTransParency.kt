package com.luckyzyx.luckytool.hook.scopes.systemui

import android.view.View
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.safeOfNull

/**
 * 控制中心背景遮罩透明度：拦截 ScrimController.updateScrimColor，
 * 把 scrim_behind / scrim_notifications 的 alpha 限制在设置值以内，scrim_in_front 保持原样。
 */
object ControlCenterBackgroundTransParency : YukiBaseHooker() {
    /** 读取透明度设置并监听 dataChannel 更新，再 hook 遮罩着色方法 */
    override fun onHook() {
        //当前透明度设置值（0~10 对应 0~1，-1 表示不改），dataChannel 回调实时更新
        var customAlpha =
            preferences(ModulePrefs).getInt("custom_control_center_background_transparency", -1)
        dataChannel.wait<Int>("custom_control_center_background_transparency") {
            customAlpha = it
        }

        //Source ScrimController
        "com.android.systemui.statusbar.phone.ScrimController".toClass().resolve().apply {
            firstMethod { name = "updateScrimColor" }.hook {
                before {
                    //未设置或关闭时完全走原实现
                    if (customAlpha < 0) return@before
                    val value = customAlpha / 10.0F
                    val view = firstArg().get<View>() ?: return@before
                    val alpha = arg(1).get<Float>() ?: return@before
                    val name = safeOfNull { view.resources.getResourceEntryName(view.id) }
                        ?: return@before
                    when (name) {
                        //最前层遮罩不处理，保持系统原始行为
                        "scrim_in_front" -> {}
                        //只压低比设置值更不透明的遮罩，避免把已有更淡的遮罩反向调浓
                        "scrim_behind" -> if (alpha > value) arg(1).set(value)
                        "scrim_notifications" -> if (alpha > value) arg(1).set(value)
                    }
                }
            }
        }
    }
}