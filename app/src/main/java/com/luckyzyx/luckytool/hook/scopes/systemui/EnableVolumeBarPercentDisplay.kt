package com.luckyzyx.luckytool.hook.scopes.systemui

import android.graphics.Canvas
import android.graphics.Rect
import android.view.View
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.hook.utils.drawVolumeBarPercent
import com.luckyzyx.luckytool.utils.ModulePrefs

/**
 * 音量条百分比显示：在 OplusVolumeSeekBar.drawActiveTrack 之后绘制当前音量百分比，
 * 颜色取自设置项并在 dataChannel 更新时刷新；按背景矩形定位文字，取不到时由绘制工具按视图尺寸回退。
 */
object EnableVolumeBarPercentDisplay : YukiBaseHooker() {

    /** 读取百分比文字颜色并 hook 音量条 drawActiveTrack，在宿主绘制激活轨道后叠加百分比 */
    override fun onHook() {
        //百分比文字颜色（#AARRGGBB），dataChannel 回调实时更新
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
                    //运行期按实例取进度与最大值，方法缺失时记录日志并跳过本次文字绘制
                    val getProgress = firstMethodOrNull { name = "getProgress"; superclass() }
                    if (getProgress == null) {
                        YLog.error("EnableVolumeBarPercentDisplay getProgress not found")
                        return@after
                    }
                    val progress = getProgress.of(instance).invoke<Int>() ?: return@after
                    val getMax = firstMethodOrNull { name = "getMax"; superclass() }
                    if (getMax == null) {
                        YLog.error("EnableVolumeBarPercentDisplay getMax not found")
                        return@after
                    }
                    val max = getMax.of(instance).invoke<Int>() ?: return@after
                    //以条体实际矩形定位，取不到时由 drawVolumeBarPercent 退化为按视图尺寸取比例
                    val barRect = runCatching {
                        firstFieldOrNull { name = "mBackgroundRect"; superclass() }
                            ?.of(instance)?.get<Rect>()
                    }.getOrNull()?.takeIf { !it.isEmpty }
                    view.drawVolumeBarPercent(canvas, progress, max, barRect, color)
                }
            }
        }
    }
}