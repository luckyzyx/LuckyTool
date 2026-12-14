package com.luckyzyx.luckytool.hook.scopes.systemui

import android.graphics.Canvas
import android.graphics.Rect
import android.view.View
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.hook.utils.drawVolumeBarPercent
import com.luckyzyx.luckytool.utils.ModulePrefs

object EnableVolumeBarPercentDisplay : YukiBaseHooker() {

    override fun onHook() {
        var color = preferences(ModulePrefs).getString("custom_volume_bar_percent_color", "#FFFFFFFF")
        dataChannel.wait<String>("custom_volume_bar_percent_color") { color = it }

        //Source OplusVolumeSeekBar
        //挂子类自己的 drawActiveTrack：draw 在父类 COUIVerticalSeekBar 上且为 final，
        //而 drawActiveTrack 只由音量条重写，不会把百分比画到控制中心的 OplusQsVerticalSeekBar 上
        "com.oplus.systemui.volume.OplusVolumeSeekBar".toClass().resolve().apply {
            firstMethod {
                name = "drawActiveTrack"
                parameters(Canvas::class)
            }.hook {
                after {
                    val view = instance<View>()
                    val canvas = firstArg().get<Canvas>() ?: return@after
                    val progress = firstMethod { name = "getProgress"; superclass() }
                        .of(instance).invoke<Int>() ?: return@after
                    val max = firstMethod { name = "getMax"; superclass() }.of(instance)
                        .invoke<Int>() ?: return@after
                    //以条体实际矩形定位，取不到时由 drawVolumeBarPercent 退化为按视图尺寸取比例
                    val barRect = runCatching {
                        firstField { name = "mBackgroundRect"; superclass() }.of(instance).get<Rect>()
                    }.getOrNull()?.takeIf { !it.isEmpty }
                    view.drawVolumeBarPercent(canvas, progress, max, barRect, color)
                }
            }
        }
    }
}