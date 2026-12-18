package com.luckyzyx.luckytool.hook.scopes.systemui

import android.util.LayoutDirection
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.text.layoutDirection
import com.highcapable.betterandroid.ui.extension.view.textToString
import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.VariousClass
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.hook.utils.sysui.LunarHelperUtils
import com.luckyzyx.luckytool.hook.utils.sysui.WeatherInfoParseHelper
import com.luckyzyx.luckytool.utils.A13
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.SDK
import com.luckyzyx.luckytool.utils.getScreenOrientation
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

/**
 * 控制中心日期样式：hook OplusQSDateView.updateClock 去掉逗号与追加农历日期，
 * 以及 Android 13+ 的 OplusQSFooterImpl.updateQsDateView 调整日期视图宽度/平移以容纳农历长文本；
 * 各设置项经 dataChannel 实时更新。
 */
@Suppress("LocalVariableName", "DiscouragedApi")
object ControlCenterDateStyle : YukiBaseHooker() {
    /** 读取日期样式相关设置并监听 dataChannel，随后安装日期视图与页脚布局两组 hook */
    override fun onHook() {
        //是否去掉日期中的中文逗号，dataChannel 回调实时更新
        var removeComma = preferences(ModulePrefs).getBoolean("remove_control_center_date_comma", false)
        dataChannel.wait<Boolean>("remove_control_center_date_comma") { removeComma = it }
        //是否在日期后追加农历，dataChannel 回调实时更新
        var showLunar =
            preferences(ModulePrefs).getBoolean("statusbar_control_center_date_show_lunar", false)
        dataChannel.wait<Boolean>("statusbar_control_center_date_show_lunar") { showLunar = it }
        //是否禁止日期文本滚动，dataChannel 回调实时更新
        var disableScroll = preferences(ModulePrefs).getBoolean(
            "statusbar_control_center_date_disable_text_scroll", false
        )
        dataChannel.wait<Boolean>("statusbar_control_center_date_disable_text_scroll") {
            disableScroll = it
        }
        //横屏农历显示模式（0/1/2），dataChannel 回调实时更新
        var displayMode = preferences(ModulePrefs).getString(
            "statusbar_control_center_date_set_display_mode_horizontal",
            "0"
        )
        dataChannel.wait<String>("statusbar_control_center_date_set_display_mode_horizontal") {
            displayMode = it
        }

        //农历工具实例缓存，首次更新时按当前 Context 创建后复用
        var lunarInstance: Any? = null

        //Source OplusQSDateView
        VariousClass(
            "com.oplusos.systemui.qs.widget.OplusQSDateView", //C13
            "com.oplus.systemui.qs.widget.OplusQSDateView" //C14 C15
        ).toClass().resolve().apply {
            //在 onHook 解析字段句柄，运行期回调只 copy().of(instance) 绑定，避免抛错式查找
            val mLastTextField = firstFieldOrNull { name = "mLastText" }
            if (mLastTextField == null) YLog.error("ControlCenterDateStyle mLastText field not found")
            val dateFormatField = firstFieldOrNull { type = DateTimeFormatter::class }
            if (dateFormatField == null) YLog.error("ControlCenterDateStyle DateTimeFormatter field not found")
            val datePatternField = firstFieldOrNull { name = "mDatePattern" }
            if (datePatternField == null) YLog.error("ControlCenterDateStyle mDatePattern field not found")

            firstMethod { name = "updateClock";emptyParameters() }.hook {
                before {
                    if (!removeComma && !showLunar) return@before

                    val dateView = instance<TextView>()
                    //hostClassLoader 在运行期可能不可用，改为安全获取后跳过，不再强制解包
                    val loader = hostClassLoader ?: return@before
                    val timeInfo = runCatching {
                        WeatherInfoParseHelper(loader).getLocalTimeInfo(dateView.context)
                    }.onFailure { YLog.error("ControlCenterDateStyle getLocalTimeInfo failed", it) }
                        .getOrNull()
                    val mLastText = mLastTextField?.copy()?.of(instance)?.get<String>()
                    if (timeInfo != null) {
                        //有天气数据时优先使用天气组件给出的日期文案
                        val dateInfo = timeInfo.asResolver()
                            .firstMethodOrNull { name = "getDateInfo" }
                            ?.invoke<String>() ?: ""
                        if (dateInfo != mLastText && dateInfo.isNotBlank()) dateView.text = dateInfo
                    } else {
                        //无天气数据时按宿主日期格式器自行格式化；格式器缺失时读 pattern 创建并写回
                        val mDateFormat = dateFormatField?.copy()?.of(instance)
                            ?.get<DateTimeFormatter>() ?: run {
                            val pattern = datePatternField?.copy()?.of(instance)?.get<String>()
                            if (pattern == null) {
                                YLog.error("ControlCenterDateStyle date pattern field not found")
                                return@before
                            }
                            val formatter = runCatching {
                                DateTimeFormatter.ofPattern(pattern, Locale.getDefault())
                            }.onFailure {
                                YLog.error("ControlCenterDateStyle create formatter failed", it)
                            }.getOrNull() ?: return@before
                            dateFormatField?.copy()?.of(instance)?.set(formatter)
                            formatter
                        }
                        val format = LocalDateTime.now().format(mDateFormat)
                        if (format != mLastText) dateView.text = format
                    }
                    if (dateView.text.isNotBlank()) {
                        var res = dateView.textToString()
                        if (removeComma) res = res.replace("，", " ")
                        if (showLunar) {
                            //农历工具可能在缺类/缺资源时抛错，失败只记日志并保留原日期文本
                            runCatching {
                                LunarHelperUtils(loader).apply {
                                    if (lunarInstance == null) lunarInstance =
                                        getInstance(dateView.context)
                                    val lunarInfo = generateLunarDate(2)
                                    if (lunarInfo.isNotBlank()) res += " $lunarInfo"
                                }
                            }.onFailure {
                                YLog.error("ControlCenterDateStyle lunar date failed", it)
                            }
                        }
                        dateView.text = res
                        mLastTextField?.copy()?.of(instance)?.set(res)
                    }
                    //整段接管 updateClock 的文本设置，跳过宿主原实现
                    result = null
                }
            }
        }

        if (SDK < A13) return

        //横屏农历日期的累计平移量，跨回调保留上一次布局结果
        var translationX = 0
        //Source OplusQSFooterImpl
        VariousClass(
            "com.oplusos.systemui.qs.OplusQSFooterImpl", //C13
            "com.oplus.systemui.qs.OplusQSFooterImpl" //C14
        ).toClass().resolve().apply {
            //在 onHook 解析页脚字段句柄，运行期回调只做 copy().of(instance)
            val mTmpConstraintSetField = firstFieldOrNull { name = "mTmpConstraintSet" }
            if (mTmpConstraintSetField == null) YLog.error("ControlCenterDateStyle mTmpConstraintSet field not found")
            val mClockViewField = firstFieldOrNull { name = "mClockView" }
            if (mClockViewField == null) YLog.error("ControlCenterDateStyle mClockView field not found")
            val mQsDateViewField = firstFieldOrNull { name = "mQsDateView" }
            if (mQsDateViewField == null) YLog.error("ControlCenterDateStyle mQsDateView field not found")

            firstMethodOrNull { name = "updateQsDateView" }?.hook {
                after {
                    //回调内任何反射/资源异常都收口记日志，避免逃逸到宿主布局流程
                    runCatching {
                        val res = instance<ViewGroup>().resources
                        val mTmpConstraintSet = mTmpConstraintSetField?.copy()?.of(instance)?.get()
                            ?: return@runCatching
                        val mClockView = mClockViewField?.copy()?.of(instance)?.get<TextView>()
                            ?: return@runCatching
                        val mQsDateView = mQsDateViewField?.copy()?.of(instance)?.get<TextView>()
                            ?: return@runCatching

                        if (disableScroll) {
                            val constrainWidth = mTmpConstraintSet.asResolver()
                                .firstMethodOrNull { name = "constrainWidth" }
                            if (constrainWidth == null) {
                                YLog.error("ControlCenterDateStyle constrainWidth method not found")
                            } else constrainWidth.invoke(
                                mQsDateView.id, ViewGroup.LayoutParams.WRAP_CONTENT
                            )
                        }

                        if (showLunar && (displayMode != "0")) {
                            //162dp
                            val qs_footer_date_width = res.getDimensionPixelSize(
                                res.getIdentifier(
                                    "qs_footer_date_width", "dimen",
                                    packageName
                                )
                            )
                            //10dp
                            val qs_footer_date_margin_start = res.getDimensionPixelSize(
                                res.getIdentifier(
                                    "qs_footer_date_margin_start", "dimen",
                                    packageName
                                )
                            )
                            //51dp
                            val qs_footer_date_expand_translation_y = res.getDimensionPixelSize(
                                res.getIdentifier(
                                    "qs_footer_date_expand_translation_y", "dimen",
                                    packageName
                                )
                            )
                            val isRtl = Locale.getDefault().layoutDirection == LayoutDirection.RTL
                            val width = mClockView.width + qs_footer_date_margin_start
                            //平移量只向更远离时钟的方向扩大，避免每次回调来回抖动
                            if (abs(translationX) < abs(width)) translationX =
                                if (!isRtl) (-width) else width
                            val translationY = qs_footer_date_expand_translation_y / 2

                            getScreenOrientation(res) {
                                if (it) return@getScreenOrientation
                                if (translationX == 0 || translationY == 0) return@getScreenOrientation

                                mTmpConstraintSet.asResolver().apply {
                                    //保留原实现的无条件方法预取，但改用 OrNull 查询避免缺失时抛错
                                    firstMethodOrNull { }
                                    when (displayMode) {
                                        "1" -> {
                                            val constrainWidth = firstMethodOrNull {
                                                name = "constrainWidth"
                                            }
                                            if (constrainWidth == null) {
                                                YLog.error("ControlCenterDateStyle constrainWidth method not found")
                                            } else constrainWidth.invoke(
                                                mQsDateView.id, qs_footer_date_width * 2
                                            )
                                        }

                                        "2" -> {
                                            val constrainWidth = firstMethodOrNull {
                                                name = "constrainWidth"
                                            }
                                            if (constrainWidth == null) {
                                                YLog.error("ControlCenterDateStyle constrainWidth method not found")
                                            } else constrainWidth.invoke(
                                                mQsDateView.id,
                                                ViewGroup.LayoutParams.WRAP_CONTENT
                                            )
                                            val setTranslationX = firstMethodOrNull {
                                                name = "setTranslationX"
                                            }
                                            if (setTranslationX == null) {
                                                YLog.error("ControlCenterDateStyle setTranslationX method not found")
                                            } else setTranslationX.invoke(
                                                mQsDateView.id, translationX.toFloat()
                                            )
                                            val setTranslationY = firstMethodOrNull {
                                                name = "setTranslationY"
                                            }
                                            if (setTranslationY == null) {
                                                YLog.error("ControlCenterDateStyle setTranslationY method not found")
                                            } else setTranslationY.invoke(
                                                mQsDateView.id, translationY.toFloat()
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }.onFailure {
                        YLog.error("ControlCenterDateStyle updateQsDateView failed", it)
                    }
                }
            }
        }
    }
}