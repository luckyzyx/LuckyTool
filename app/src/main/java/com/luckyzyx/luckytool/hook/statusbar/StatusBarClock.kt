package com.luckyzyx.luckytool.hook.statusbar

import android.content.Context
import android.graphics.Typeface
import android.os.Handler
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.TextView
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.VariousClass
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.hook.utils.sysui.LunarHelperUtils
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.dp
import com.luckyzyx.luckytool.utils.formatDate
import com.luckyzyx.luckytool.utils.getOSVersionCode
import com.luckyzyx.luckytool.utils.is24
import com.luckyzyx.luckytool.utils.isZh
import com.luckyzyx.luckytool.utils.safeOfNull
import java.util.Calendar
import java.util.Date
import java.util.Timer
import java.util.TimerTask

/**
 * 状态栏时钟 hooker：在 SystemUI 进程内拦截状态栏 Clock 的文本生成与测量流程，
 * 按模块配置替换日期/时间格式、字号、内边距与农历文案，并修正多排时钟的测量宽度。
 */
class StatusBarClock : YukiBaseHooker() {

    /** 时钟 hooker 的常量定义，集中存放日志前缀。 */
    companion object {
        /** 日志前缀，用于记录可选符号缺失与定时任务异常。 */
        private const val TAG = "StatusBarClock"
    }

    /** 时钟显示模式："0" 关闭，"1" 日期时间组合，"2" 自定义格式；onHook 时读取。 */
    val clockMode = preferences(ModulePrefs).getString("statusbar_clock_mode", "0")
    /** 是否在日期行显示年。 */
    val isYear = preferences(ModulePrefs).getBoolean("statusbar_clock_show_year", false)
    /** 是否在日期行显示月。 */
    val isMonth = preferences(ModulePrefs).getBoolean("statusbar_clock_show_month", false)
    /** 是否在日期行显示日。 */
    val isDay = preferences(ModulePrefs).getBoolean("statusbar_clock_show_day", false)
    /** 是否在日期行显示星期。 */
    val isWeek = preferences(ModulePrefs).getBoolean("statusbar_clock_show_week", false)
    /** 是否在时间前显示时段（凌晨/上午等）。 */
    val isPeriod = preferences(ModulePrefs).getBoolean("statusbar_clock_show_period", false)
    /** 是否在时间前显示地支时辰。 */
    val isDoubleHour =
        preferences(ModulePrefs).getBoolean("statusbar_clock_show_double_hour", false)
    /** 是否在时间中显示秒。 */
    val isSecond = preferences(ModulePrefs).getBoolean("statusbar_clock_show_second", false)
    /** 是否去掉日期与时间之间的空格。 */
    val isHideSpace = preferences(ModulePrefs).getBoolean("statusbar_clock_hide_spaces", false)
    /** 是否为双排显示（日期与时间分成两行）。 */
    val isDoubleRow = preferences(ModulePrefs).getBoolean("statusbar_clock_show_doublerow", false)

    /** 多排时钟的水平对齐方式（left/center/right），由 dataChannel 实时更新。 */
    var clockAlignment =
        preferences(ModulePrefs).getString("statusbar_clock_text_alignment", "center")

    /** 单排模式用户字号（dp），0 表示不覆盖系统字号；由 dataChannel 更新。 */
    var singleRowFontSize =
        preferences(ModulePrefs).getInt("statusbar_clock_singlerow_fontsize", 0)
    /** 双排模式用户字号（dp），0 表示不覆盖系统字号；由 dataChannel 更新。 */
    var doubleRowFontSize =
        preferences(ModulePrefs).getInt("statusbar_clock_doublerow_fontsize", 0)

    /** 自定义格式字符串，支持 N/NNN 农历、FF 时段、GG 地支等占位符；由 dataChannel 更新。 */
    var customFormat =
        preferences(ModulePrefs).getString("statusbar_clock_custom_format", "HH:mm:ss")
    /** 自定义格式模式下的用户字号（dp），0 表示不覆盖；由 dataChannel 更新。 */
    var customFontsize = preferences(ModulePrefs).getInt("statusbar_clock_custom_fontsize", 0)
    /** 时钟最小宽度（单位为 0.1dp，写入时乘 10），0 表示不限制；由 dataChannel 更新。 */
    var customMinimumWidth =
        preferences(ModulePrefs).getInt("statusbar_clock_custom_minimum_width", 0)

    /** 是否使用用户选择的字体样式（默认/粗体）。 */
    val userTypeface = preferences(ModulePrefs).getBoolean("statusbar_clock_user_typeface", false)
    /** 用户字体样式下是否使用粗体；由 dataChannel 更新。 */
    var useBoldFont =
        preferences(ModulePrefs).getBoolean("statusbar_clock_use_bold_font_style", false)

    /** 是否启用自定义内边距。 */
    val customPadding = preferences(ModulePrefs).getBoolean("statusbar_clock_custom_padding", false)
    /** 自定义上内边距（dp），0 表示保留宿主原值；由 dataChannel 更新。 */
    var customTopPadding = preferences(ModulePrefs).getInt("statusbar_clock_custom_top_padding", 0)
    /** 自定义下内边距（dp），0 表示保留宿主原值；由 dataChannel 更新。 */
    var customBottomPadding =
        preferences(ModulePrefs).getInt("statusbar_clock_custom_bottom_padding", 0)
    /** 自定义左内边距（dp），0 表示保留宿主原值；由 dataChannel 更新。 */
    var customLeftPadding =
        preferences(ModulePrefs).getInt("statusbar_clock_custom_left_padding", 0)
    /** 自定义右内边距（dp），0 表示保留宿主原值；由 dataChannel 更新。 */
    var customRightPadding =
        preferences(ModulePrefs).getInt("statusbar_clock_custom_right_padding", 0)

    /** 农历辅助类实例缓存；首次生成农历文案时创建，运行期复用。 */
    var lunarInstance: Any? = null
    /** 当前双排模式使用的换行分隔符，由 initView 按模式更新。 */
    var newline = ""
    /** 上次已记录的测量目标宽度，用于避免同一宽度重复输出调试日志。 */
    private var lastLoggedWidth = -1

    /**
     * 订阅时钟配置变更，并安装状态栏 Clock 的文本生成/测量 hook 与 StatClock 的刷新/测量 hook。
     * clockMode 为 0 或空时直接退出，不接管系统默认时钟。
     */
    override fun onHook() {
        val osCode = getOSVersionCode

        // 关闭自定义时钟时不安装任何 hook，避免影响宿主默认表现
        if (clockMode.isBlank() || clockMode == "0") return
        dataChannel.wait<String>("statusbar_clock_text_alignment") { clockAlignment = it }
        dataChannel.wait<String>("statusbar_clock_custom_format") { customFormat = it }
        dataChannel.wait<Int>("statusbar_clock_custom_fontsize") { customFontsize = it }
        dataChannel.wait<Int>("statusbar_clock_custom_minimum_width") { customMinimumWidth = it }
        dataChannel.wait<Int>("statusbar_clock_singlerow_fontsize") { singleRowFontSize = it }
        dataChannel.wait<Int>("statusbar_clock_doublerow_fontsize") { doubleRowFontSize = it }
        dataChannel.wait<Boolean>("statusbar_clock_use_bold_font_style") { useBoldFont = it }
        dataChannel.wait<Int>("statusbar_clock_custom_top_padding") { customTopPadding = it }
        dataChannel.wait<Int>("statusbar_clock_custom_bottom_padding") { customBottomPadding = it }
        dataChannel.wait<Int>("statusbar_clock_custom_left_padding") { customLeftPadding = it }
        dataChannel.wait<Int>("statusbar_clock_custom_right_padding") { customRightPadding = it }

        //Source Clock
        "com.android.systemui.statusbar.policy.Clock".toClass().resolve().apply {
            // 预解析定时刷新方法：Timer/Handler 回调属于运行期，只能在安装期查找
            val updateClockMethod = firstMethodOrNull { name = "updateClock" }
            if (updateClockMethod == null) {
                YLog.debug("$TAG updateClock 方法缺失，跳过秒级刷新")
            }
            firstConstructor { parameterCount = 3 }.hook {
                after {
                    val clockView = instance<TextView>().apply {
                        val clockName = safeOfNull { resources.getResourceEntryName(id) }
                        if (clockName != "clock") return@after
                    }

                    // 定时线程与主线程回调都必须兜住异常，避免拖垮 SystemUI
                    runCatching {
                        Timer().schedule(object : TimerTask() {
                            override fun run() {
                                runCatching {
                                    Handler(clockView.context.mainLooper).post {
                                        runCatching {
                                            // 缺失时安装期已记录日志，这里直接跳过刷新
                                            updateClockMethod?.copy()?.of(clockView)?.invoke()
                                        }.onFailure {
                                            YLog.error("$TAG updateClock 调用失败", it)
                                        }
                                    }
                                }.onFailure { YLog.error("$TAG 时钟定时任务失败", it) }
                            }
                        }, 1000 - System.currentTimeMillis() % 1000, 1000)
                    }.onFailure { YLog.error("$TAG 创建时钟定时器失败", it) }
                }
            }
            firstMethod { name = "getSmallTime"; returnType = CharSequence::class }.intercept {
                val original = proceed()
                val clockView = instance<TextView>().apply {
                    val clockName = safeOfNull { resources.getResourceEntryName(id) }
                    if (clockName != "clock") return@intercept original
                    initView()
                }
                val context = clockView.context
                // mCalendar 为运行期按实例读取的字段；缺失时回退原实现文本，避免抛错式查找
                val mCalendar = firstFieldOrNull { name = "mCalendar" }
                    ?.copy()?.of(instance)?.get<Calendar>()
                if (mCalendar == null) {
                    YLog.error("$TAG mCalendar 字段缺失，保留原时钟文本")
                    return@intercept original
                }
                val nowTime = mCalendar.time ?: Date()
                // "1" 为日期时间组合，"2" 为自定义格式，其余模式保持宿主原实现
                when (clockMode) {
                    "1" -> getDate(context, nowTime) + newline + getTime(context, nowTime)
                    "2" -> formatDate(getFormat(context, customFormat, nowTime), nowTime)
                    else -> original
                }
            }
            firstMethodOrNull { name = "onMeasure" }?.hook {
                before {
                    val clockView = instance<TextView>().apply {
                        val clockName = safeOfNull { resources.getResourceEntryName(id) }
                        if (clockName != "clock") return@before
                    }
                    if (customMinimumWidth > 0) {
                        clockView.minWidth = customMinimumWidth * 10
                        clockView.minimumWidth = customMinimumWidth * 10
                    }
                }
            }
        }

        //Source StatClock
        VariousClass(
            "com.oplusos.systemui.statusbar.widget.StatClock", //C12 C13
            "com.oplus.systemui.statusbar.widget.StatClock" //C14
        ).toClass().resolve().apply {
            firstMethod {
                name { it.startsWith("onConfig") && it.endsWith("Changed") }
            }.intercept { null }
            if (osCode >= 33) {
                //StatClock 未开秒时把整段文本交给 paint.measureText 测量，多排文本（双排或自定义格式里带换行）的
                //换行符会被当成普通字符，量出≈各行之和的宽度；该宽度还会经 onLayout 上报成流体云的时钟分钟区，
                //胶囊出现时被判成相交，官方直接把整个时钟 setVisibility(INVISIBLE)。
                //故多排时按各行最宽重设测量宽；用户设置了最小宽度就直接用换算后的值，不再与真实宽度取大。
                //不能用反射调父类 onMeasure：KavaRef 的 superclass() 是本类优先的包含式搜索，会命中本类自己造成递归。
                val paddingEndField = firstFieldOrNull { name = "paddingEnd" }
                val cachedMinutesWidthField = firstFieldOrNull { name = "cachedMinutesLayoutWidth" }
                val setMeasuredDimension = firstMethodOrNull {
                    name = "setMeasuredDimension"
                    superclass()
                    parameterCount = 2
                }

                /**
                 * 计算多排时钟应上报的测量宽度；非多排且未设置最小宽度时返回 null，沿用宿主原测量结果。
                 */
                fun resolverClockWidth(clockView: TextView, padEnd: Int): Int? {
                    //用户显式设置的宽度优先，设置多少就是多少
                    if (customMinimumWidth > 0) return customMinimumWidth * 10
                    //文本带换行或视图已是非单行模式（自定义格式里的换行同样会走到这里）
                    val isMultiRow =
                        clockView.text?.contains('\n') == true || !clockView.isSingleLine
                    if (!isMultiRow) return null
                    //原实现会把 paint 字号改成 stat_clock_size 再量，这里先用当前字号量出各行的真实最大宽度
                    val paint = clockView.paint
                    val textWidth = clockView.text.split('\n')
                        .maxOfOrNull { paint.measureText(it) }?.toInt() ?: 0
                    return textWidth + clockView.paddingStart + padEnd
                }

                firstMethodOrNull { name = "onMeasure" }?.intercept {
                    val clockView = instanceOrNull<TextView>()
                        ?: return@intercept proceed()
                    val clockName =
                        safeOfNull { clockView.resources.getResourceEntryName(clockView.id) }
                    if (clockName != "clock") return@intercept proceed()
                    if (customMinimumWidth > 0) {
                        clockView.minWidth = customMinimumWidth * 10
                        clockView.minimumWidth = customMinimumWidth * 10
                    }
                    clockView.initView()
                    val padEnd = paddingEndField?.copy()?.of(instance)?.get<Int>()
                        ?: clockView.paddingEnd
                    val targetWidth = resolverClockWidth(clockView, padEnd)
                    if (targetWidth != null && targetWidth != lastLoggedWidth) {
                        lastLoggedWidth = targetWidth
//                        YLog.debug(
//                            "clock width target=" + targetWidth +
//                                " x=" + clockView.x +
//                                " measured=" + clockView.measuredWidth +
//                                " text=" + clockView.text
//                        )
                    }
                    proceed()
                    if (targetWidth != null) {
                        //resolver 的 of(instance) 只能设置一次实例，复用必须 copy()
                        cachedMinutesWidthField?.copy()?.of(instance)?.set(targetWidth)
                        setMeasuredDimension?.copy()?.of(instance)
                            ?.invoke(targetWidth, clockView.measuredHeight)
                    }
                    //原实现测量期间把 paint 字号换成 stat_clock_size，用户字号与行距要在这里再还原一次
                    clockView.initView()
                }
                //流体云胶囊出现/消失时走 setHideSecBySeeding -> refreshWidth，会把上报宽度改回整串测量值；
                //用户设置了最小宽度时在这里再写回一次，避免胶囊一出现时钟就被判成相交。
                firstMethodOrNull { name = "refreshWidth" }?.hook {
                    after {
                        if (customMinimumWidth <= 0) return@after
                        val targetWidth = customMinimumWidth * 10
                        val current = cachedMinutesWidthField?.copy()?.of(instance)?.get<Int>()
                        if (current == targetWidth) return@after
                        cachedMinutesWidthField?.copy()?.of(instance)?.set(targetWidth)
                        //上报值只在 onLayout 里刷新，写回后要重新走一次测量与布局才能生效
                        instanceOrNull<View>()?.requestLayout()
                    }
                }
                // 预解析秒显示字段；运行期只绑定实例，缺失时跳过并保留宿主行为
                val showSecondsField = firstFieldOrNull { name = "mShowSeconds"; superclass() }
                firstMethodOrNull { name = "updateMinWidth" }?.hook {
                    before {
                        val field = showSecondsField
                        if (field == null) {
                            YLog.error("$TAG mShowSeconds 字段缺失，跳过秒显示注入")
                        } else {
                            runCatching { field.copy().of(instance).set(true) }
                                .onFailure { YLog.error("$TAG mShowSeconds 写入失败", it) }
                        }
                    }
                }
            }
        }
    }

    /**
     * 生成指定等级的农历日期文本（1 最简，4 最详）。
     * 类加载器或宿主农历实现不可用时返回空串并记录日志，保证时钟其余部分仍能显示。
     */
    private fun getLunar(context: Context, level: Int = 4): String {
        val loader = hostClassLoader ?: run {
            YLog.error("$TAG hostClassLoader 不可用，跳过农历日期")
            return ""
        }
        return runCatching {
            val helper = LunarHelperUtils(loader)
            // 农历辅助实例缓存到字段，避免每次走时重复反射构造
            if (lunarInstance == null) lunarInstance = helper.getInstance(context)
            helper.generateLunarDate(level)
        }.getOrElse {
            YLog.error("$TAG 农历日期生成失败，返回空文本", it)
            ""
        }
    }

    /** 按当前模式刷新时钟视图的字体、字号、内边距、行数与对齐方式，文本变更后也会调用以恢复样式。 */
    private fun TextView.initView() {
        if (customPadding) {
            setPadding(
                if (customLeftPadding != 0) customLeftPadding.dp else paddingLeft,
                if (customTopPadding != 0) customTopPadding.dp else paddingTop,
                if (customRightPadding != 0) customRightPadding.dp else paddingRight,
                if (customBottomPadding != 0) customBottomPadding.dp else paddingBottom,
            )
        }
        if (userTypeface) typeface = if (useBoldFont) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        if (clockMode == "1") {
            isSingleLine = !isDoubleRow
            if (isDoubleRow) {
                newline = "\n"
                if (doubleRowFontSize != 0) {
                    setTextSize(TypedValue.COMPLEX_UNIT_DIP, doubleRowFontSize.toFloat())
                    setLineSpacing(0F, 0.8F)
                }
            } else {
                if (singleRowFontSize != 0) {
                    setTextSize(TypedValue.COMPLEX_UNIT_DIP, singleRowFontSize.toFloat())
                }
            }
        } else if (clockMode == "2") {
            val formatList = customFormat.split("\n")
            val rows = formatList.size
            isSingleLine = rows == 1
            if (customFontsize != 0) {
                setTextSize(TypedValue.COMPLEX_UNIT_DIP, customFontsize.toFloat())
            }
            if (rows != 1) setLineSpacing(0F, 0.8F)
        }
        gravity = if (isSingleLine) Gravity.CENTER
        else when (clockAlignment) {
            "left" -> Gravity.START or Gravity.CENTER
            "center" -> Gravity.CENTER
            "right" -> Gravity.END or Gravity.CENTER
            else -> Gravity.START or Gravity.CENTER
        }
    }

    /**
     * 把自定义格式中的扩展占位符替换为实际文本：N/NNN 系列为农历日期，dddd 为带单位日期，
     * FF 为中文时段，GG 为地支时辰。必须先替换长占位符再替换短占位符，避免子串被提前替换。
     */
    private fun getFormat(context: Context, format: String, nowTime: Date): String {
        var finalFormat: String = format
        if (finalFormat.contains("NNNN")) finalFormat = finalFormat.replace(
            "NNNN", getLunar(context, 4)
        )
        if (finalFormat.contains("NNN")) finalFormat = finalFormat.replace(
            "NNN", getLunar(context, 3)
        )
        if (finalFormat.contains("NN")) finalFormat = finalFormat.replace(
            "NN", getLunar(context, 2)
        )
        if (finalFormat.contains("N")) {
            finalFormat = finalFormat.replace("N", getLunar(context, 1))
        }
        if (finalFormat.contains("dddd")) finalFormat = finalFormat.replace("dddd", "dd号")
        if (finalFormat.contains("ddd")) finalFormat = finalFormat.replace("ddd", "d号")
        if (finalFormat.contains("FF")) finalFormat = finalFormat.replace("FF", getPeriod(nowTime))
        if (finalFormat.contains("GG")) finalFormat =
            finalFormat.replace("GG", getDiZhiHour(nowTime))
        return finalFormat
    }

    /** 按小时把时间划分成中文时段（凌晨/上午/中午/下午/傍晚/晚上）。 */
    private fun getPeriod(nowTime: Date): String {
        return when (formatDate("HH", nowTime)) {
            "00", "01", "02", "03", "04", "05" -> "凌晨"
            "06", "07", "08", "09", "10", "11" -> "上午"
            "12" -> "中午"
            "13", "14", "15", "16", "17" -> "下午"
            "18" -> "傍晚"
            "19", "20", "21", "22", "23" -> "晚上"
            else -> ""
        }
    }

    /** 按小时返回地支时辰文本（如“子时”）；地支表缺失或长度异常时返回空串。 */
    private fun getDiZhiHour(nowTime: Date): String {
        val diZhiArr = LunarHelperUtils.mDiZhi

        if (diZhiArr.isEmpty()) return ""
        if (diZhiArr.size != 12) return ""

        val curHour = when (formatDate("HH", nowTime)) {
            "23", "00" -> diZhiArr[0]
            "01", "02" -> diZhiArr[1]
            "03", "04" -> diZhiArr[2]
            "05", "06" -> diZhiArr[3]
            "07", "08" -> diZhiArr[4]
            "09", "10" -> diZhiArr[5]
            "11", "12" -> diZhiArr[6]
            "13", "14" -> diZhiArr[7]
            "15", "16" -> diZhiArr[8]
            "17", "18" -> diZhiArr[9]
            "19", "20" -> diZhiArr[10]
            "21", "22" -> diZhiArr[11]
            else -> ""
        }.let { if (it.isNotBlank()) it + "时" else "" }
        return curHour
    }

    /** 按模块配置拼接日期格式（中英文排布不同），空格与双排判断会影响是否插入分隔符。 */
    private fun getDate(context: Context, nowTime: Date): String {
        var dateFormat = ""
        if (isZh(context)) {
            if (isYear) dateFormat += "YY年"
            if (isMonth) dateFormat += "M月"
            if (isDay) dateFormat += "d日"
            if (isWeek) dateFormat += "E"
            if (!isHideSpace && !isDoubleRow) dateFormat += " "
        } else {
            if (isWeek) dateFormat += "E"
            if (!isHideSpace && !isDoubleRow) dateFormat += " "
            if (isMonth) {
                dateFormat += "M"
                if (isDay || isYear) dateFormat += "/"
            }
            if (isDay) {
                dateFormat += "d"
                if (isYear) dateFormat += "/"
            }
            if (isYear) {
                dateFormat += "YY"
            }
            if (!isHideSpace && !isDoubleRow) dateFormat += " "
        }
        return formatDate(dateFormat, nowTime)
    }

    /** 按 12/24 小时制、秒显示、时段与地支开关拼接时间文本。 */
    private fun getTime(context: Context, nowTime: Date): String {
        var period: String
        var doubleHour: String
        var timeFormat = ""
        timeFormat += if (context.is24) "HH:mm" else "hh:mm"
        if (isSecond) timeFormat += ":ss"
        timeFormat = formatDate(timeFormat, nowTime)
        if (isPeriod) {
            if (isZh(context)) {
                period = getPeriod(nowTime)
                if (!isHideSpace) period += " "
                timeFormat = period + timeFormat
            } else {
                period = " " + formatDate("a", nowTime)
                timeFormat += period
            }
        }
        if (isDoubleHour) {
            doubleHour = getDiZhiHour(nowTime)
            if (!isHideSpace) doubleHour = "$doubleHour "
            timeFormat = doubleHour + timeFormat
        }
        return timeFormat
    }
}