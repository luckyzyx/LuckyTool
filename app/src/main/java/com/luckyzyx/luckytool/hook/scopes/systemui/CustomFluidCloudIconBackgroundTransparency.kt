package com.luckyzyx.luckytool.hook.scopes.systemui

import android.graphics.drawable.Drawable
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.ModulePrefs

/** 流体云图标背景透明度：拦截 CapsuleViewBg.onDraw，按设置值改写 customDrawable 的 alpha */
object CustomFluidCloudIconBackgroundTransparency : YukiBaseHooker() {
    /** 读取透明度设置并监听 dataChannel 更新，再 hook 胶囊背景绘制前回调 */
    override fun onHook() {
        //当前透明度设置值（0~10 对应 0~255，-1 表示不改），dataChannel 回调实时更新
        var customAlpha =
            preferences(ModulePrefs).getInt("custom_fluid_cloud_icon_background_transparency", -1)
        dataChannel.wait<Int>("custom_fluid_cloud_icon_background_transparency") {
            customAlpha = it
        }

        //Source CapsuleViewBg
        "com.oplus.systemui.plugins.seedling.capsule.CapsuleViewBg".toClass().resolve().apply {
            firstMethod { name = "onDraw" }.hook {
                before {
                    //未设置时保持原绘制透明度
                    if (customAlpha < 0) return@before
                    val drawable = firstFieldOrNull { name = "customDrawable" }
                        ?.of(instance)?.get<Drawable>()
                    if (drawable == null) {
                        YLog.error("CustomFluidCloudIconBackgroundTransparency customDrawable field not found")
                        return@before
                    }
                    drawable.alpha = 255 / 10 * customAlpha
                }
            }
        }
    }
}