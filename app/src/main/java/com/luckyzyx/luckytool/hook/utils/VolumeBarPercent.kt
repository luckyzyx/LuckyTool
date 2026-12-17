package com.luckyzyx.luckytool.hook.utils

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.text.TextPaint
import android.view.View
import androidx.core.graphics.toColorInt
import com.luckyzyx.luckytool.utils.dp

/**
 * 在音量条画布上画音量百分比。
 *
 * SystemUI 与游戏助手的音量条是两套互相独立的实现，条体矩形的来源不同，
 * 绘制规则集中放在这里，保证两边的位置、字号、对齐一致。
 *
 * @param barRect 条体实际矩形，取不到时退化为按视图宽度居中、按视图高度取比例
 */
fun View.drawVolumeBarPercent(
    canvas: Canvas,
    progress: Int,
    max: Int,
    barRect: Rect?,
    color: String,
) {
    //最大值或视图尺寸无效时没有可绘制区域，直接跳过避免除零与越界
    if (max <= 0 || width <= 0 || height <= 0) return
    val percentage = (progress * 100) / max
    val textPaint = TextPaint().apply {
        isAntiAlias = true
        setColor(color.toColorInt())
        textSize = 12F.dp
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }
    //横屏行高与竖屏差异大，只按视图高度取比例会把字写到条外；优先用条体矩形定位
    val x = barRect?.exactCenterX() ?: (width / 2.0F)
    val barTop = barRect?.top?.toFloat() ?: 0F
    val barHeight = barRect?.height()?.toFloat() ?: height.toFloat()
    val y = (barTop + (barHeight * 0.25F)) - (resources.displayMetrics.density * 10)
    //限制纵向基线范围，保证文字不会顶出视图或落后于条体下沿
    val minY = textPaint.textSize
    val maxY = (height - (textPaint.textSize * 0.25F)).coerceAtLeast(minY)
    canvas.drawText("$percentage%", x, y.coerceIn(minY, maxY), textPaint)
}