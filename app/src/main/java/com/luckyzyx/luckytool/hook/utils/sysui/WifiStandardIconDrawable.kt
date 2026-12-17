package com.luckyzyx.luckytool.hook.utils.sysui

import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.Drawable

/**
 * 用系统字体绘制 Wi-Fi 标准数字（4 / 5 / 6 / 7）的 Drawable。
 *
 * 几何按 22x17 画布计算：数字水平中心 4.52、基线 15.1，字高约 5.5，
 * 这里换算成 22:17 视口内的相对位置；字号取绘制高度的 0.45（系统字体数字高约 0.72em）。
 * 颜色跟随 ImageView 给的 tint，没有 tint 时用白色。
 *
 * @property digit 要绘制的协议数字字符（4/5/6/7）
 * @property widthPx 期望的固有宽度（像素）
 * @property heightPx 期望的固有高度（像素）
 */
class WifiStandardIconDrawable(
    private val digit: Char,
    private val widthPx: Int,
    private val heightPx: Int
) : Drawable() {

    /** 与 22:17 绘制视口相关的比例常量及数字字体。 */
    private companion object {
        /** 基准绘制视口宽度，数字位置比例以此为参照。 */
        const val VIEWPORT_WIDTH = 22f
        /** 基准绘制视口高度，数字位置比例以此为参照。 */
        const val VIEWPORT_HEIGHT = 17f
        /** 字号相对实际绘制高度的比例。 */
        const val TEXT_SIZE_RATIO = 0.45f
        /** 数字水平中心在视口宽度中的相对位置（4.52 / 22）。 */
        const val DIGIT_CENTER_X = 4.52f / VIEWPORT_WIDTH
        /** 数字基线在视口高度中的相对位置（15.1 / 17）。 */
        const val DIGIT_BASELINE_Y = 15.1f / VIEWPORT_HEIGHT

        /** 绘制数字使用的系统无衬线字体。 */
        val DIGIT_TYPEFACE: Typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    }

    /** 复用的数字画笔：开启抗锯齿与居中对齐，绘制时更新字号、颜色与滤镜。 */
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = DIGIT_TYPEFACE
        textAlign = Paint.Align.CENTER
    }

    /** 外部注入的颜色状态列表（由 setTintList 设置）；为空时按白色绘制。 */
    private var tintList: ColorStateList? = null
    /** 外部注入的颜色滤镜（由 setColorFilter 设置）；为空时不过滤颜色。 */
    private var colorFilter: ColorFilter? = null
    /** 整体透明度，范围 0..255，由 setAlpha 更新并在 draw 时与颜色 alpha 相乘。 */
    private var alphaValue = 255

    /** 返回构造时指定的固有宽度。 */
    override fun getIntrinsicWidth(): Int = widthPx

    /** 返回构造时指定的固有高度。 */
    override fun getIntrinsicHeight(): Int = heightPx

    /** 在画布上按 22:17 比例居中绘制协议数字；颜色取当前 tint 状态色，无 tint 时为白色。 */
    override fun draw(canvas: Canvas) {
        val bounds = bounds
        if (bounds.isEmpty) return

        // 保持 22:17 的绘制区域并居中，等效于资源 Drawable 被 ImageView 缩放后的表现
        val boxWidth = bounds.width().toFloat()
        val boxHeight = bounds.height().toFloat()
        val scale = minOf(boxWidth / VIEWPORT_WIDTH, boxHeight / VIEWPORT_HEIGHT)
        val drawWidth = VIEWPORT_WIDTH * scale
        val drawHeight = VIEWPORT_HEIGHT * scale
        val left = bounds.left + (boxWidth - drawWidth) / 2f
        val top = bounds.top + (boxHeight - drawHeight) / 2f

        val tint = tintList
        val color = tint?.getColorForState(state, tint.defaultColor) ?: Color.WHITE
        paint.textSize = drawHeight * TEXT_SIZE_RATIO
        paint.color = color
        paint.alpha = alphaValue * Color.alpha(color) / 255
        paint.colorFilter = colorFilter
        canvas.drawText(
            digit.toString(),
            left + drawWidth * DIGIT_CENTER_X,
            top + drawHeight * DIGIT_BASELINE_Y,
            paint
        )
    }

    /** 设置整体透明度（0..255）并触发重绘。 */
    override fun setAlpha(alpha: Int) {
        alphaValue = alpha
        invalidateSelf()
    }

    /** 返回当前整体透明度。 */
    override fun getAlpha(): Int = alphaValue

    /** 设置颜色滤镜并触发重绘；为 null 时清除滤镜。 */
    override fun setColorFilter(colorFilter: ColorFilter?) {
        this.colorFilter = colorFilter
        invalidateSelf()
    }

    /** 返回当前颜色滤镜。 */
    override fun getColorFilter(): ColorFilter? = colorFilter

    /** 返回半透明格式（数字绘制包含抗锯齿边缘）。 */
    @Suppress("OVERRIDE_DEPRECATION")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    /** 设置颜色状态列表并触发重绘；非状态列表时按默认颜色绘制。 */
    override fun setTintList(tint: ColorStateList?) {
        tintList = tint
        invalidateSelf()
    }

    /** 仅当 tint 为状态列表时声明为有状态，便于宿主在按压/禁用等状态切换时重绘。 */
    override fun isStateful(): Boolean = tintList?.isStateful == true

    /** 状态变化时若 tint 为状态列表则重绘并返回 true，否则返回 false。 */
    override fun onStateChange(state: IntArray): Boolean {
        if (tintList?.isStateful != true) return false
        invalidateSelf()
        return true
    }
}