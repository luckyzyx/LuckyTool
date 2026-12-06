package com.luckyzyx.luckytool.hook.scopes.games

import android.graphics.Canvas
import android.graphics.Rect
import android.view.View
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.hook.utils.drawVolumeBarPercent
import com.luckyzyx.luckytool.utils.ModulePrefs

object GameVolumeBarPercentDisplay : YukiBaseHooker() {

    override fun onHook() {
        var color = preferences(ModulePrefs).getString("custom_volume_bar_percent_color", "#FFFFFFFF")
        dataChannel.wait<String>("custom_volume_bar_percent_color") { color = it }

        //Source GameVolumeSeekBar
        //横屏与游戏内的音量条由游戏助手自己绘制，与 SystemUI 的 OplusVolumeSeekBar 不是同一套实现，
        //所以百分比要在两边各挂一次；这里挂最外层 draw，条体矩形取宿主自己的背景矩形
        "business.module.volume.appearance.widget.GameVolumeSeekBar".toClass().resolve().apply {
            firstMethod {
                name = "draw"
                parameters(Canvas::class)
            }.hook {
                after {
                    val view = instance<View>()
                    val canvas = firstArg().get<Canvas>() ?: return@after
                    val progress = firstMethod { name = "getProgress"; superclass() }
                        .of(instance).invoke<Int>() ?: return@after
                    val max = firstMethod { name = "getMax"; superclass() }.of(instance)
                        .invoke<Int>() ?: return@after
                    val barRect = runCatching {
                        Rect().also {
                            firstMethod { name = "copyBackgroundRect"; parameters(Rect::class) }
                                .of(instance).invoke<Unit>(it)
                        }
                    }.getOrNull()?.takeIf { !it.isEmpty }
                    view.drawVolumeBarPercent(canvas, progress, max, barRect, color)
                }
            }
        }
    }
}