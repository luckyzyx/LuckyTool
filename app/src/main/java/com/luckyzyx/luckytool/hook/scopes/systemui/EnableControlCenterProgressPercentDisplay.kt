package com.luckyzyx.luckytool.hook.scopes.systemui

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.text.TextPaint
import android.view.View
import androidx.core.graphics.toColorInt
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.dp

/**
 * 控制中心进度百分比显示：在 OplusQsVerticalSeekBar.onDraw 之后，
 * 按当前进度与最大值计算百分比并绘制在滑块上部，颜色取设置项并在 dataChannel 更新时刷新。
 */
object EnableControlCenterProgressPercentDisplay : YukiBaseHooker() {
    /** 读取百分比文字颜色并 hook 垂直滑块绘制方法，在宿主绘制完成后叠加百分比文字 */
    override fun onHook() {
        //百分比文字颜色（#AARRGGBB），dataChannel 回调实时更新
        var color = preferences(ModulePrefs).getString(
            "custom_control_center_progress_percent_color", "#FFFFFFFF"
        )
        dataChannel.wait<String>("custom_control_center_progress_percent_color") { color = it }

        //Source OplusQsVerticalSeekBar
        "com.oplus.systemui.qs.base.seek.OplusQsVerticalSeekBar".toClass().resolve().apply {
            firstMethod {
                name = "onDraw"
                parameters(Canvas::class)
            }.hook {
                after {
                    val view = instance<View>()
                    val canvas = firstArg().get<Canvas>() ?: return@after
                    //运行期按实例取进度与尺寸，方法缺失时记日志并跳过本次绘制
                    val getProgress = firstMethodOrNull { name = "getProgress"; superclass() }
                    if (getProgress == null) {
                        YLog.error("EnableControlCenterProgressPercentDisplay getProgress not found")
                        return@after
                    }
                    val progress = getProgress.of(instance).invoke<Int>() ?: return@after
                    val getMax = firstMethodOrNull { name = "getMax"; superclass() }
                    if (getMax == null) {
                        YLog.error("EnableControlCenterProgressPercentDisplay getMax not found")
                        return@after
                    }
                    val max = getMax.of(instance).invoke<Int>() ?: return@after
                    if (max <= 0) return@after
                    val getWidth = firstMethodOrNull { name = "getWidth"; superclass() }
                    if (getWidth == null) {
                        YLog.error("EnableControlCenterProgressPercentDisplay getWidth not found")
                        return@after
                    }
                    val width = getWidth.of(instance).invoke<Int>() ?: return@after
                    val getHeight = firstMethodOrNull { name = "getHeight"; superclass() }
                    if (getHeight == null) {
                        YLog.error("EnableControlCenterProgressPercentDisplay getHeight not found")
                        return@after
                    }
                    val height = getHeight.of(instance).invoke<Int>() ?: return@after
                    if (width <= 0 || height <= 0) return@after
                    val percentage = (progress * 100) / max
                    val textPaint = TextPaint().apply {
                        isAntiAlias = true
                        //颜色配置非法时记日志并跳过本次文字绘制，避免在绘制回调里抛异常
                        val textColor = runCatching { color.toColorInt() }
                            .onFailure { YLog.error("EnableControlCenterProgressPercentDisplay invalid color: $color", it) }
                            .getOrNull() ?: return@after
                        setColor(textColor)
                        textSize = 12F.dp
                        textAlign = Paint.Align.CENTER
                        typeface = Typeface.DEFAULT_BOLD
                    }
                    val x = width / 2.0F
                    val y = (height * 0.25F) - (view.resources.displayMetrics.density * 10)
                    //文字基线不能高于字号，否则会被绘制到视图上方看不见
                    val safeY = if (y < textPaint.textSize) textPaint.textSize else y
                    canvas.drawText("$percentage%", x, safeY, textPaint)
                }
            }
        }
    }
}