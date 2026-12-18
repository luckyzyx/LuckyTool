package com.luckyzyx.luckytool.hook.scopes.uiengine

import android.graphics.Typeface
import android.text.TextPaint
import android.view.View
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.ModulePrefs

/**
 * 切换 AOD 文本与时钟的字体粗细（SystemUI 进程）。
 *
 * 在 AodTextView 构造完成后调用一次 setTypeface 覆盖宿主字体；开启「同时应用时钟字体」
 * 时还会在 TimeView.setTextWidget 之后直接改写 mTextPaint 的 typeface 并请求重新布局。
 * 宿主方法或字段缺失时只记日志，保持宿主原字体不变。
 */
object SetAodTypefaceMode : YukiBaseHooker() {

    /** 日志前缀。 */
    private const val TAG = "SetAodTypefaceMode"

    /** 读取字体偏好并安装 AOD 文本与时钟字体的 hook。 */
    override fun onHook() {
        val typefaceMode = preferences(ModulePrefs).getString("set_aod_typeface_mode", "0")
        val applyClock = preferences(ModulePrefs).getBoolean("apply_aod_clock_typeface", false)

        //Source AodTextView
        "com.oplus.egview.widget.AodTextView".toClass().resolve().apply {
            // 提前解析 setTypeface 句柄，运行期回调里只做 copy().of(instance) 绑定
            val setTypeface = firstMethodOrNull {
                name = "setTypeface"
                parameters(Typeface::class)
                superclass()
            }
            if (setTypeface == null) {
                YLog.warn("$TAG AodTextView.setTypeface not found, keep host typeface")
            }
            firstConstructor { parameterCount = 3 }.hook {
                after {
                    val typeface = when (typefaceMode) {
                        "1" -> Typeface.DEFAULT
                        "2" -> Typeface.DEFAULT_BOLD
                        else -> return@after
                    }
                    // 字体设置发生在构造之后，避免宿主构造函数覆盖我们的结果
                    setTypeface?.copy()?.of(instance)?.invoke(typeface)
                }
            }
        }

        //Source TimeView
        "com.oplus.egview.widget.TimeView".toClass().resolve().apply {
            // 提前解析 mTextPaint 字段句柄，缺失时时钟字体保持宿主默认
            val mTextPaint = firstFieldOrNull { name = "mTextPaint";superclass() }
            if (mTextPaint == null) YLog.warn("$TAG TimeView.mTextPaint not found, skip clock typeface")
            firstMethod {
                name = "setTextWidget"
                parameters(String::class)
            }.hook {
                after {
                    if (applyClock.not()) return@after
                    val typeface = when (typefaceMode) {
                        "1" -> Typeface.DEFAULT
                        "2" -> Typeface.DEFAULT_BOLD
                        else -> return@after
                    }
                    val textPaint = mTextPaint?.copy()?.of(instance)?.get<TextPaint>() ?: return@after
                    textPaint.typeface = typeface
                    instance<View>().requestLayout()
                }
            }
        }
    }
}