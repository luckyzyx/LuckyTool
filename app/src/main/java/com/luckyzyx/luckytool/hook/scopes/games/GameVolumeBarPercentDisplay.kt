package com.luckyzyx.luckytool.hook.scopes.games

import android.graphics.Canvas
import android.graphics.Rect
import android.view.View
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.VariousClass
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.hook.utils.drawVolumeBarPercent
import com.luckyzyx.luckytool.utils.ModulePrefs

/**
 * 在游戏内音量条上绘制百分比文字，运行在 com.oplus.games 进程。
 * 横屏与游戏内的音量条由游戏助手自己绘制，与 SystemUI 里的同名控件不是同一套实现，
 * 这里拦截游戏音量条控件的 draw 在绘制后叠加百分比文本；颜色来自模块设置并支持 dataChannel 实时更新。
 */
object GameVolumeBarPercentDisplay : YukiBaseHooker() {

    /** 读取百分比文字颜色，监听运行时更新，并拦截音量条的 draw 在背景矩形上绘制百分比。 */
    override fun onHook() {
        //颜色在 onHook 时读取一次，随后由 dataChannel 推送更新
        var color = preferences(ModulePrefs).getString("custom_volume_bar_percent_color", "#FFFFFFFF")
        dataChannel.wait<String>("custom_volume_bar_percent_color") { color = it }

        //Source GameVolumeSeekBar
        //横屏与游戏内的音量条由游戏助手自己绘制，与 SystemUI 里的同名控件不是同一套实现，
        //所以百分比要在两边各挂一次；这里挂最外层 draw，条体矩形取宿主自己的背景矩形
        //com.oplus.games 11.2.2 起控件类改名为 OplusVolumeSeekBar，旧版本仍叫 GameVolumeSeekBar，按新到旧取第一个存在的类
        val seekBarClass = VariousClass(
            "business.module.volume.appearance.widget.OplusVolumeSeekBar",
            "business.module.volume.appearance.widget.GameVolumeSeekBar"
        ).toClassOrNull()
        //两个候选类名都不存在时只跳过本功能，避免抛出 ClassNotFoundException 中断整个 HookOplusGames 的装载
        if (seekBarClass == null) {
            YLog.error("GameVolumeBarPercentDisplay -> GameVolumeSeekBar class not found, skip")
            return
        }
        seekBarClass.resolve().apply {
            //绘制回调高频执行，进度/最大值/背景矩形方法只在 onHook 解析一次，回调里 copy() 后绑定当前实例
            val getProgress = firstMethodOrNull { name = "getProgress"; superclass() }
            val getMax = firstMethodOrNull { name = "getMax"; superclass() }
            val copyBackgroundRect = firstMethodOrNull {
                name = "copyBackgroundRect"
                parameters(Rect::class)
            }
            if (getProgress == null || getMax == null) {
                YLog.debug("GameVolumeBarPercentDisplay -> progress/max method missing, skip")
            }
            firstMethodOrNull {
                name = "draw"
                parameters(Canvas::class)
            }?.hook {
                after {
                    val canvas = firstArg().get<Canvas>() ?: return@after
                    val progress = getProgress?.copy()?.of(instance)?.invoke<Int>() ?: return@after
                    val max = getMax?.copy()?.of(instance)?.invoke<Int>() ?: return@after
                    //宿主背景矩形方法可能随版本缺失或抛异常，取不到时按无矩形绘制百分比
                    val barRect = if (copyBackgroundRect == null) {
                        null
                    } else {
                        runCatching {
                            Rect().also {
                                copyBackgroundRect.copy().of(instance).invoke<Unit>(it)
                            }
                        }.getOrNull()?.takeIf { !it.isEmpty }
                    }
                    instance<View>().drawVolumeBarPercent(canvas, progress, max, barRect, color)
                }
            } ?: YLog.debug("GameVolumeBarPercentDisplay -> draw method missing, skip")
        }
    }
}