package com.luckyzyx.luckytool.hook.utils.sysui

import android.content.Context
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.VariousClass
import com.highcapable.kavaref.extension.createInstance
import com.luckyzyx.luckytool.utils.LogUtils
import com.luckyzyx.luckytool.utils.formatDate
import com.luckyzyx.luckytool.utils.safeOf
import com.oplus.util.OplusChineseDateAndSolarDate
import java.util.Date

/**
 * 锁屏农历工具 `LunarHelper` 的反射访问与农历文本生成工具。
 *
 * 一方面按版本解析宿主 LunarHelper 创建实例、调用宿主日期格式化方法；
 * 另一方面基于 OplusChineseDateAndSolarDate 把公历日期转换为农历并拼接干支、生肖、月、日文本。
 * @property classLoader SystemUI 进程的类加载器，用于按版本解析 LunarHelper
 */
@Suppress("unused")
class LunarHelperUtils(val classLoader: ClassLoader?) {
    /** 日志标签，用于过滤公历转农历失败时的错误日志。 */
    private val tags = "LunarHelperUtils"

    /** 按版本加载宿主 LunarHelper 类（C13 与 C14/C15 起包名不同）。 */
    val clazz = VariousClass(
        "com.oplusos.systemui.keyguard.clock.LunarHelper",  //C13
        "com.oplus.systemui.keyguard.clock.LunarHelper"  //C14 C15
    ).load(classLoader)

    /** 农历文本拼接使用的静态文案表与干支、生肖表。 */
    companion object {
        /** 闰月前缀（下标 0）与农历月份后缀（下标 1）。 */
        val mLeapMonth = arrayOf("闰", "月")
        /** 十二生肖年份文案，按鼠年到猪年的顺序循环。 */
        val mAnimals = arrayOf(
            "鼠年", "牛年", "虎年", "兔年", "龙年", "蛇年",
            "马年", "羊年", "猴年", "鸡年", "狗年", "猪年"
        )
        /** 十天干，与十二地支组合成干支纪年。 */
        val mTianGan = arrayOf("甲", "乙", "丙", "丁", "戊", "己", "庚", "辛", "壬", "癸")
        /** 十二地支，与十天干组合成干支纪年。 */
        val mDiZhi = arrayOf("子", "丑", "寅", "卯", "辰", "巳", "午", "未", "申", "酉", "戌", "亥")
        /** 农历月份中文名，下标 1..12 对应正月到腊月，下标 0 为占位。 */
        val mChineseMonthTable =
            arrayOf("月", "正", "二", "三", "四", "五", "六", "七", "八", "九", "十", "十一", "腊")
        /** 农历日期中文名，下标 1..30 对应初一到三十。 */
        val mChineseDayTable = arrayOf(
            "初一", "初二", "初三", "初四", "初五", "初六", "初七", "初八", "初九", "初十",
            "十一", "十二", "十三", "十四", "十五", "十六", "十七", "十八", "十九", "二十",
            "廿一", "廿二", "廿三", "廿四", "廿五", "廿六", "廿七", "廿八", "廿九", "三十",
        )
    }

    /**
     * 用上下文创建宿主 LunarHelper 实例。
     * 通过非公开构造创建（isPublic = false），宿主无该构造时会抛错。
     */
    fun getInstance(context: Context): Any {
        return clazz.createInstance(context, isPublic = false)
    }

    /**
     * 按闰月位置换算农历月份序号：闰月以「当年闰月 + 12」表示，闰月之后的月份序号减一。
     * @param i 原始农历月份序号
     * @param i2 当年闰月月份，不在 1..12 时视为无闰月并原样返回
     */
    private fun adjustLunarMonth(i: Int, i2: Int): Int = safeOf(0) {
        // 闰月非法或不存在时无需校正
        if (i2 !in 1..<13) return i
        val i3 = i2 + 1
        // 当前月正好排在闰月之后时标为闰月（+12）；再往后的普通月份序号前移一位
        return if (i3 == i) i2 + 12 else if (i > i3) i - 1 else i
    }


    /**
     * 按农历年份取生肖文案（以公元 4 年为鼠年起点循环）。
     * @param i 农历年份
     */
    private fun getAnimalsYear(i: Int): String = safeOf("") {
        return mAnimals[(i - 4) % 12]
    }

    /**
     * 把农历日期序号（1..30）转换为初一至三十的文本。
     * @param i 农历日期，越界时回落空字符串
     */
    private fun getChineseLunarDayString(i: Int): String = safeOf("") {
        return mChineseDayTable[i - 1]
    }

    /**
     * 把农历月份序号转换为月份名称并统一追加「月」字。
     * 序号大于 12 时减 12 取基础月份；闰月前缀由 [getLeapLunarMonthString] 负责。
     * @param i 已调整的农历月份序号
     */
    private fun getChineseLunarMonthString(i: Int): String = safeOf("") {
        var i2 = i
        if (i > 12) {
            i2 = i - 12
        }
        return mChineseMonthTable[i2] + mLeapMonth[1]
    }


    /**
     * 以 1900 年（干支偏移 36）为基准计算年份对应的天干地支组合。
     * @param i 公历年份
     */
    private fun getCyclical(i: Int): String = safeOf("") {
        val i3 = (i - 1900) + 36
        return mTianGan[i3 % 10] + mDiZhi[i3 % 12]
    }

    /**
     * 返回农历月份名称，命中闰月时在名称前加「闰」。
     * @param i 已调整的农历月份序号（闰月以 +12 表示）
     * @param i2 当年闰月月份（1..12），无闰月时不视为闰月
     */
    private fun getLeapLunarMonthString(i: Int, i2: Int): String = safeOf("") {
        // i - 12 == i2 表示当前序号对应的是被标记的闰月
        if (i2 in 1..12 && i - 12 == i2) {
            return mLeapMonth[0] + getChineseLunarMonthString(i2)
        }
        return getChineseLunarMonthString(i)
    }

    /**
     * 调用宿主 LunarHelper 的 getDateToString(Long) 把时间戳格式化为农历日期文本。
     * @param instance 宿主 LunarHelper 实例，为空时反射解析会抛错
     * @param time 要格式化的时间戳，默认当前时间
     */
    fun getDateToString(instance: Any?, time: Long = System.currentTimeMillis()): String? {
        return clazz.resolve().firstMethod {
            name = "getDateToString"
            parameters(Long::class)
        }.of(instance).invoke<String>(time)
    }

    /**
     * 生成农历日期文本。
     *
     * 先用 OplusChineseDateAndSolarDate 把公历日期转为农历年月日并换算闰月，
     * 再按 level 拼接：1 仅日期、2 月份+日期、3 生肖+月份+日期、4 干支+生肖+月份+日期。
     * 转换过程异常时记日志并返回空字符串。
     * @param level 输出粒度的层级（1~4，超出按 4 处理）
     * @param time 要转换的时间戳，默认当前时间
     */
    @Suppress("LocalVariableName")
    fun generateLunarDate(level: Int = 4, time: Long = System.currentTimeMillis()): String {
        return try {
            val date = Date(time)
            val year = formatDate("yyyy", date).toInt()
            val month = formatDate("MM", date).toInt()
            val day = formatDate("dd", date).toInt()
            // 宿主日历工具返回 [农历年, 农历月, 农历日]
            val SunDateToChineseDate =
                OplusChineseDateAndSolarDate.SunDateToChineseDate(year, month, day)
            // 取当年闰月月份（0 表示无闰月）
            val GetChLeapMonth =
                OplusChineseDateAndSolarDate.GetChLeapMonth(SunDateToChineseDate[0])
            // 把闰月及其后的月份序号换算成工具内部的统一序号
            SunDateToChineseDate[1] = adjustLunarMonth(SunDateToChineseDate[1], GetChLeapMonth)
            val getCyclical = getCyclical(SunDateToChineseDate[0])
            val getAnimalsYear = getAnimalsYear(SunDateToChineseDate[0])
            val getLeapLunarMonthString =
                getLeapLunarMonthString(SunDateToChineseDate[1], GetChLeapMonth)
            val getChineseLunarDayString = getChineseLunarDayString(SunDateToChineseDate[2])
            // 按调用方要求的粒度逐级拼接，5 级及以上与完整格式一致
            val final = when (level) {
                1 -> getChineseLunarDayString
                2 -> getLeapLunarMonthString + getChineseLunarDayString
                3 -> getAnimalsYear + getLeapLunarMonthString + getChineseLunarDayString
                4 -> getCyclical + getAnimalsYear + getLeapLunarMonthString + getChineseLunarDayString
                else -> getCyclical + getAnimalsYear + getLeapLunarMonthString + getChineseLunarDayString
            }
//            LogUtils.d("generateLunarDate", "final", final, true)
            final
        } catch (e: Exception) {
            // 转换或索引越界时不让异常影响锁屏刷新，记录后返回空串
            LogUtils.e(tags, "generateLunarDate", "$e")
            ""
        }
    }
}