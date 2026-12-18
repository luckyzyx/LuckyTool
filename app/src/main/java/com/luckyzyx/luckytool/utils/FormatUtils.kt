@file:Suppress("unused")

package com.luckyzyx.luckytool.utils

import java.text.DecimalFormat
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * 按 [format] 格式化日期时间。
 *
 * @param format SimpleDateFormat 模式串，如 "yyyy-MM-dd HH:mm:ss"
 * @param param 要格式化的对象（Date/Long 等）；为 null 时使用当前时间
 * @param locale 格式化使用的区域；为 null 时用系统默认区域
 * @return 格式化后的时间文本
 */
fun formatDate(format: String, param: Any? = null, locale: Locale? = null): String {
    return SimpleDateFormat(format, locale ?: Locale.getDefault()).format(param ?: Date())
}

/**
 * 把 UTC 毫秒时间戳格式化为字符串。
 *
 * 固定使用 UTC 时区（不受设备时区影响），便于展示或对齐服务器时间。
 * @param format DateTimeFormatter 模式串
 * @param timeMillis 自 1970-01-01T00:00:00Z 起的毫秒数
 * @return 格式化结果；模式串非法时抛 IllegalArgumentException（由调用方保证格式合法）
 */
fun formatDateTimeMillis(format: String, timeMillis: Long): String? {
    val instant = Instant.ofEpochMilli(timeMillis).atOffset(ZoneOffset.UTC)
    return DateTimeFormatter.ofPattern(format).format(instant)
}

/**
 * 把数字格式化为固定 [decimals] 位小数的字符串（使用系统默认 Locale）。
 * @param decimals 小数位数
 * @return 四舍五入后的定点小数字符串
 */
fun Number.formatDecimals(decimals: Int): String {
    return "%.${decimals}f".format(this)
}

/**
 * 移除文本中的控制字符（0x00–0x1F 与 0x7F，包括换行与制表符）。
 *
 * 只清理控制字符，普通空格（含中间与末尾）保持不变。
 * @param input 原始文本
 * @return 去掉控制字符后的文本
 */
fun cleanInvisibleChars(input: String): String {
    // 只移除开头的不可见字符，保留中间和末尾的空格
    return input.replace(Regex("[\u0000-\u001F\u007F]"), "")
}

/**
 * 规范化空白：去掉控制字符、截掉首个可见字符之前的部分，并把连续空白与首尾空白压缩掉。
 *
 * 处理步骤：
 * 1. 移除控制字符（0x00–0x1F、0x7F）；
 * 2. 从第一个非空白可见字符开始截取，全为空白则返回空串；
 * 3. 把 2 个及以上连续空白合并为单个空格；
 * 4. 去掉首尾空白。
 * @param input 原始文本
 * @return 清理后的文本
 */
fun formatSpace(input: String): String {
    return input
        // 1. 移除所有控制字符(0x00-0x1F和0x7F)
        .replace(Regex("[\u0000-\u001F\u007F]"), "")
        // 2. 找到第一个可见字符位置并截取
        .let { cleaned ->
            cleaned.indexOfFirst { it.isDefined() && !it.isWhitespace() }.let { firstVisibleIndex ->
                when {
                    firstVisibleIndex == -1 -> ""  // 如果没有可见字符，返回空字符串
                    else -> cleaned.substring(firstVisibleIndex)
                }
            }
        }
        // 3. 合并中间多个空格为单个空格
        .replace(Regex("\\s{2,}"), " ")
        // 4. 移除结尾空格
        .replace(Regex("\\s+$"), "")
        // 5. 移除开头空格（确保前面步骤没有遗漏）
        .replace(Regex("^\\s+"), "")
    //\\p{Alpha} 匹配任何字母字符（包括大写和小写），等价于 [a-zA-Z]
    //\\p{L}  // 匹配任何语言的字母
//    val pattern = Pattern.compile("\\p{L}")
//    val matcher = pattern.matcher(input)
//    if (!matcher.find()) return input
//    return input.substring(matcher.start())
}

/**
 * 把字节数格式化为带单位的大小文本。
 *
 * 大于等于 1GB/1MB/1KB 时分别以 GB/MB/KB 显示并保留两位小数；不足 1KB 直接显示 "<size> B"。
 * null、NaN 或 Infinity 原样转字符串返回，便于排查异常输入。
 * @param size 字节数（可能为 null）
 * @return 形如 "1.50 MB" 的可读文本
 */
fun formatFileSize(size: Float?): String {
    if (size == null || size.isInfinite() || size.isNaN()) return size.toString()
    return if (size >= (1024 * 1024 * 1024)) {
        DecimalFormat("0.00").format(size / (1024 * 1024 * 1024)).toString() + " GB"
    } else if (size >= (1024 * 1024)) {
        DecimalFormat("0.00").format(size / (1024 * 1024)).toString() + " MB"
    } else if (size >= (1024)) {
        DecimalFormat("0.00").format(size / (1024)).toString() + " KB"
    } else "$size B"
}

/**
 * 提取字符串中的所有数字字符并拼成新字符串（去掉所有非数字字符）。
 */
val String.filterNumber get() = replace("\\D".toRegex(), "")

/**
 * 删除字符串中的所有普通空格（不处理换行或制表符）。
 */
val String.replaceSpace get() = replace(" ", "")

/**
 * 去掉文本中的空白行。
 *
 * 按换行拆分后经 [formatStringAuto] 重新拼接：空行与仅含空白的行被跳过，其余行用 "\n" 连接。
 * 文本不含换行时原样返回。
 */
val String.replaceBlankLine: String
    get() {
        if (contains("\n").not()) return this
        val formatList = split("\n")
        return formatStringAuto(formatList, "\n", true)
    }

/**
 * 删除所有空格并去掉空白行。
 *
 * 先经 [replaceSpace] 去掉普通空格，再按换行拆分、跳过空行后用 "\n" 连接；
 * 文本不含换行时只做去空格。
 */
val String.replaceBlankAndLine: String
    get() {
        val listString = replaceSpace
        if (listString.contains("\n").not()) return listString
        val formatList = listString.split("\n")
        return formatStringAuto(formatList, "\n", false)
    }

/**
 * 用分隔符 [text] 连接非空元素，可控制是否保留空元素与是否去重分隔符。
 *
 * 只有在上一个元素确实被追加后才插入分隔符，因此不会产生首尾或连续分隔符。
 * @param formats 待拼接的元素列表（元素可为 null 或空白）
 * @param text 元素之间的分隔符；不能为空字符串，否则抛出 IllegalArgumentException
 * @param allowNull 是否保留 null 与空白元素；false 时跳过它们
 * @param allowRepeat 是否允许元素内容与分隔符 [text] 相同；false 时跳过这类元素
 * @return 拼接结果；列表为空时返回 ""
 */
fun formatStringAuto(
    formats: List<CharSequence?>, text: String,
    allowNull: Boolean = true, allowRepeat: Boolean = true
): String {
    if (formats.isEmpty()) return ""
    require(text.isNotEmpty()) { "Separator text cannot be empty" }  // 改为检查empty而不是blank

    val builder = StringBuilder()
    var previousElementAdded = false

    formats.forEachIndexed { index, str ->
        // 检查是否应该跳过当前元素
        val shouldSkip = when {
            str == null -> !allowNull
            str.isBlank() -> !allowNull  // 对blank元素使用allowNull规则
            !allowRepeat && str == text -> true
            else -> false
        }

        if (shouldSkip) return@forEachIndexed

        // 如果不是第一个元素且前一个元素已添加，才添加分隔符
        if (previousElementAdded) {
            builder.append(text)
        }

        builder.append(str)
        previousElementAdded = true
    }

    return builder.toString()
}

/**
 * 用 [alpha] 替换颜色的透明度通道（保留 RGB）。
 * @param baseColor 原始 ARGB 颜色值
 * @param alpha 透明度，0f（全透明）到 1f（不透明），超出范围按 roundToInt 结果直接写入高位
 * @return 替换 Alpha 后的 ARGB 颜色
 */
fun formatColorAlpha(baseColor: Int, alpha: Float): Int {
    return baseColor and 0x00ffffff or ((alpha * 255.0f).roundToInt() shl 24)
}

/**
 * 把时长文本（如 "30m"、"2h"、"1d"、"1w"、"10s"）换算为毫秒。
 *
 * 仅识别第一个匹配的 `数字+单位`，单位不区分大小写：w=周、d=天、h=小时、m=分钟、s=秒。
 * @param input 时长文本
 * @return 换算后的毫秒数；没有匹配或单位无法识别时返回 -1
 */
fun convertToMillis(input: String): Long {
    val regex = Regex("""(\d+)([WwDdHhMmSs])""")
    val matchResult = regex.find(input)
    return if (matchResult != null) {
        val (value, unit) = matchResult.destructured
        val num = value.toLong()
        when (unit.uppercase()) {
            "W" -> num * 7 * 24 * 60 * 60 * 1000
            "D" -> num * 24 * 60 * 60 * 1000
            "H" -> num * 60 * 60 * 1000
            "M" -> num * 60 * 1000
            "S" -> num * 1000
            else -> -1
        }
    } else -1
}