package com.luckyzyx.luckytool.hook.statusbar

import android.content.Context
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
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
import java.util.WeakHashMap

/**
 * 热重载安全的秒级刷新调度器。
 *
 * 使用 [WeakHashMap] 持有目标视图引用，避免内存泄漏；通过外部注入的调度/取消回调驱动单一定时任务，
 * 在目标集合清空或模块热重载 [dispose] 时立即停止调度。所有方法均线程安全，回调在锁外执行。
 */
internal class ClockTickerController<T : Any>(
    private val nowMs: () -> Long = { System.currentTimeMillis() },
    private val isActive: (T) -> Boolean,
    private val refresh: (T) -> Unit,
    private val schedule: (delayMs: Long) -> Unit,
    private val cancel: () -> Unit,
) {
    /** 调度器常量。 */
    companion object {
        /** 计算距下一整秒边界的延迟（毫秒），限制在 1..1000ms 内，避免零延迟自旋。 */
        fun nextSecondDelayMs(nowMs: Long): Long {
            val offset = Math.floorMod(nowMs, 1000L)
            return (1000L - offset).coerceIn(1L, 1000L)
        }
    }

    /** 保护 [tracked]、[scheduled] 与 [disposed] 状态转换的互斥锁。 */
    private val lock = Any()
    /** 已登记的目标实例（弱引用键，自动随 GC 回收）。 */
    private val tracked = WeakHashMap<T, Unit>()
    /** 是否已有待执行的下一次 tick。 */
    private var scheduled = false
    /** 是否已销毁（热重载卸载后不再接受登记或重新调度）。 */
    private var disposed = false

    /**
     * 登记目标实例并在需要时启动秒级调度。
     * @return 若本次为该实例的新增登记返回 true，已登记或调度器已销毁时返回 false。
     */
    fun register(target: T): Boolean {
        val shouldSchedule: Boolean
        val isNew: Boolean
        synchronized(lock) {
            if (disposed) return false
            isNew = tracked.put(target, Unit) == null
            shouldSchedule = !scheduled
            if (shouldSchedule) scheduled = true
        }
        if (shouldSchedule) schedule(nextSecondDelayMs(nowMs()))
        return isNew
    }

    /** 注销目标实例；集合为空时取消待执行 tick。 */
    fun unregister(target: T) {
        val shouldCancel: Boolean
        synchronized(lock) {
            tracked.remove(target)
            shouldCancel = scheduled && tracked.isEmpty()
            if (shouldCancel) scheduled = false
        }
        if (shouldCancel) cancel()
    }

    /** 执行一次 tick：在锁外刷新当前活跃目标，并在仍有已登记目标时对齐下一秒重新调度。 */
    fun onTick() {
        val snapshot: List<T>
        synchronized(lock) {
            if (disposed) return
            scheduled = false
            snapshot = tracked.keys.toList()
        }
        snapshot.forEach { target ->
            if (isActive(target)) refresh(target)
        }
        val shouldSchedule: Boolean
        synchronized(lock) {
            if (disposed || tracked.isEmpty()) return
            shouldSchedule = !scheduled
            if (shouldSchedule) scheduled = true
        }
        if (shouldSchedule) schedule(nextSecondDelayMs(nowMs()))
    }

    /** 销毁调度器：标记停用、清空目标并取消待执行回调。 */
    fun dispose() {
        val shouldCancel: Boolean
        synchronized(lock) {
            if (disposed) return
            disposed = true
            tracked.clear()
            shouldCancel = scheduled
            scheduled = false
        }
        if (shouldCancel) cancel()
    }
}

/**
 * 状态栏时钟 hooker：在 SystemUI 进程内拦截状态栏 Clock 的文本生成与测量流程，
 * 按模块配置替换日期/时间格式、字号、内边距与农历文案，并修正多排时钟的测量宽度。
 *
 * 热重载友好：所有偏好读取放在 [onHook] 内执行；秒级刷新改由单一代次级 [ClockTickerController]
 * 在主线程 Handler 上驱动，并在构造、挂载、`getSmallTime`、`onMeasure` 四个入口补挂已存在的 Clock，
 * 模块卸载时经 [disposeTickers] 停止旧代定时器。
 */
class StatusBarClock : YukiBaseHooker() {

    /** 时钟 hooker 的常量与跨代次清理入口。 */
    companion object {
        /** 日志前缀，用于记录可选符号缺失与定时任务异常。 */
        private const val TAG = "StatusBarClock"
        /** 保护 [activeTicker] 替换与清理的锁。 */
        private val tickerLock = Any()
        /** 当前代次正在运行的秒级刷新调度器。 */
        private var activeTicker: ClockTickerController<TextView>? = null

        /** 替换当前代次调度器，并先销毁上一代调度器，防止重复 tick。 */
        private fun replaceActiveTicker(next: ClockTickerController<TextView>) {
            val previous = synchronized(tickerLock) {
                activeTicker.also { activeTicker = next }
            }
            previous?.dispose()
        }

        /** 热重载卸载旧代代码时调用，立即停止主线程定时器并释放视图引用。 */
        fun disposeTickers() {
            val previous = synchronized(tickerLock) {
                activeTicker.also { activeTicker = null }
            }
            previous?.dispose()
        }
    }

    /** 时钟显示模式："0" 关闭，"1" 日期时间组合，"2" 自定义格式；onHook 时读取。 */
    var clockMode = "0"
    /** 是否在日期行显示年。 */
    var isYear = false
    /** 是否在日期行显示月。 */
    var isMonth = false
    /** 是否在日期行显示日。 */
    var isDay = false
    /** 是否在日期行显示星期。 */
    var isWeek = false
    /** 是否在时间前显示时段（凌晨/上午等）。 */
    var isPeriod = false
    /** 是否在时间前显示地支时辰。 */
    var isDoubleHour = false
    /** 是否在时间中显示秒；由 dataChannel 实时更新。 */
    var isSecond = false
    /** 是否去掉日期与时间之间的空格。 */
    var isHideSpace = false
    /** 是否为双排显示（日期与时间分成两行）。 */
    var isDoubleRow = false

    /** 多排时钟的水平对齐方式（left/center/right），由 dataChannel 实时更新。 */
    var clockAlignment = "center"

    /** 单排模式用户字号（dp），0 表示不覆盖系统字号；由 dataChannel 更新。 */
    var singleRowFontSize = 0
    /** 双排模式用户字号（dp），0 表示不覆盖系统字号；由 dataChannel 更新。 */
    var doubleRowFontSize = 0

    /** 自定义格式字符串，支持 N/NNN 农历、FF 时段、GG 地支等占位符；由 dataChannel 更新。 */
    var customFormat = "HH:mm:ss"
    /** 自定义格式模式下的用户字号（dp），0 表示不覆盖；由 dataChannel 更新。 */
    var customFontsize = 0
    /** 时钟最小宽度（单位为 0.1dp，写入时乘 10），0 表示不限制；由 dataChannel 更新。 */
    var customMinimumWidth = 0

    /** 是否使用用户选择的字体样式（默认/粗体）。 */
    var userTypeface = false
    /** 用户字体样式下是否使用粗体；由 dataChannel 更新。 */
    var useBoldFont = false

    /** 是否启用自定义内边距。 */
    var customPadding = false
    /** 自定义上内边距（dp），0 表示保留宿主原值；由 dataChannel 更新。 */
    var customTopPadding = 0
    /** 自定义下内边距（dp），0 表示保留宿主原值；由 dataChannel 更新。 */
    var customBottomPadding = 0
    /** 自定义左内边距（dp），0 表示保留宿主原值；由 dataChannel 更新。 */
    var customLeftPadding = 0
    /** 自定义右内边距（dp），0 表示保留宿主原值；由 dataChannel 更新。 */
    var customRightPadding = 0

    /** 农历辅助类实例缓存；首次生成农历文案时创建，运行期复用。 */
    var lunarInstance: Any? = null
    /** 当前双排模式使用的换行分隔符，由 initView 按模式更新。 */
    var newline = ""
    /** 上次已记录的测量目标宽度，用于避免同一宽度重复输出调试日志。 */
    private var lastLoggedWidth = -1

    /** 在 hooker 完成绑定后集中读取模块偏好，避免在构造期读取导致异常或拿到默认状态。 */
    private fun loadPreferences() {
        val prefs = preferences(ModulePrefs)
        clockMode = prefs.getString("statusbar_clock_mode", "0")
        isYear = prefs.getBoolean("statusbar_clock_show_year", false)
        isMonth = prefs.getBoolean("statusbar_clock_show_month", false)
        isDay = prefs.getBoolean("statusbar_clock_show_day", false)
        isWeek = prefs.getBoolean("statusbar_clock_show_week", false)
        isPeriod = prefs.getBoolean("statusbar_clock_show_period", false)
        isDoubleHour = prefs.getBoolean("statusbar_clock_show_double_hour", false)
        isSecond = prefs.getBoolean("statusbar_clock_show_second", false)
        isHideSpace = prefs.getBoolean("statusbar_clock_hide_spaces", false)
        isDoubleRow = prefs.getBoolean("statusbar_clock_show_doublerow", false)
        clockAlignment = prefs.getString("statusbar_clock_text_alignment", "center")
        singleRowFontSize = prefs.getInt("statusbar_clock_singlerow_fontsize", 0)
        doubleRowFontSize = prefs.getInt("statusbar_clock_doublerow_fontsize", 0)
        customFormat = prefs.getString("statusbar_clock_custom_format", "HH:mm:ss")
        customFontsize = prefs.getInt("statusbar_clock_custom_fontsize", 0)
        customMinimumWidth = prefs.getInt("statusbar_clock_custom_minimum_width", 0)
        userTypeface = prefs.getBoolean("statusbar_clock_user_typeface", false)
        useBoldFont = prefs.getBoolean("statusbar_clock_use_bold_font_style", false)
        customPadding = prefs.getBoolean("statusbar_clock_custom_padding", false)
        customTopPadding = prefs.getInt("statusbar_clock_custom_top_padding", 0)
        customBottomPadding = prefs.getInt("statusbar_clock_custom_bottom_padding", 0)
        customLeftPadding = prefs.getInt("statusbar_clock_custom_left_padding", 0)
        customRightPadding = prefs.getInt("statusbar_clock_custom_right_padding", 0)
    }

    /** 判断目标视图是否为状态栏主时钟（资源项名为 `clock`）。 */
    private fun isStatusBarClockView(view: TextView): Boolean =
        safeOfNull { view.resources.getResourceEntryName(view.id) } == "clock"

    /**
     * 读取偏好并订阅变更，安装状态栏 Clock 的文本生成/测量/生命周期 hook 与 StatClock 的刷新/测量 hook。
     * clockMode 为 0 或空时清理旧调度器后直接退出，不接管系统默认时钟。
     */
    override fun onHook() {
        val osCode = getOSVersionCode
        loadPreferences()

        // 关闭自定义时钟时不安装任何 hook，同时停掉可能遗留的旧代调度器
        if (clockMode.isBlank() || clockMode == "0") {
            disposeTickers()
            YLog.debug("$TAG statusbar_clock_mode=$clockMode，跳过装载")
            return
        }
        dataChannel.wait<Boolean>("statusbar_clock_show_second") { isSecond = it }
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

        //Source StatClock（提前解析类与 mShowSeconds，供已有 Clock 补挂时同步秒显示标志）
        val statClockResolver = VariousClass(
            "com.oplusos.systemui.statusbar.widget.StatClock", //C12 C13
            "com.oplus.systemui.statusbar.widget.StatClock" //C14
        ).toClass().resolve()
        val showSecondsField = if (osCode >= 33) {
            statClockResolver.firstFieldOrNull { name = "mShowSeconds"; superclass() }
        } else null

        //Source Clock
        val clockClass = "com.android.systemui.statusbar.policy.Clock".toClass()
        val clockResolver = clockClass.resolve()
        // 预解析定时刷新方法：Handler 回调属于运行期，只能在安装期查找
        val updateClockMethod = clockResolver.firstMethodOrNull {
            name = "updateClock"
            emptyParameters()
        } ?: clockResolver.firstMethodOrNull { name = "updateClock" }
        if (updateClockMethod == null) {
            YLog.debug("$TAG updateClock 方法缺失，跳过秒级刷新")
        }

        val mainHandler = Handler(Looper.getMainLooper())
        lateinit var ticker: ClockTickerController<TextView>
        val tickRunnable = Runnable { ticker.onTick() }

        /** 调用宿主 updateClock 刷新单个时钟视图；异常兜底避免拖垮 SystemUI。 */
        fun refreshClock(clockView: TextView) {
            runCatching {
                updateClockMethod?.copy()?.of(clockView)?.invoke()
            }.onFailure {
                YLog.error("$TAG updateClock 调用失败", it)
            }
        }

        /** 确保 StatClock 的 mShowSeconds 为 true，避免热重载后测量宽度仍按无秒计算。 */
        fun ensureShowSeconds(target: Any) {
            val field = showSecondsField ?: return
            runCatching {
                val bound = field.copy().of(target)
                if (bound.get<Boolean>() != true) bound.set(true)
            }.onFailure {
                YLog.error("$TAG mShowSeconds 写入失败", it)
            }
        }

        ticker = ClockTickerController(
            isActive = { it.isAttachedToWindow },
            refresh = ::refreshClock,
            schedule = { delayMs -> mainHandler.postDelayed(tickRunnable, delayMs) },
            cancel = { mainHandler.removeCallbacks(tickRunnable) },
        )
        replaceActiveTicker(ticker)

        /**
         * 登记状态栏时钟视图并启动秒级调度。
         * 热重载后已有 Clock 不会重走构造器，首次从 onAttachedToWindow/getSmallTime/onMeasure 命中时
         * 立即补挂，并在视图已挂载时异步刷新一次（避免在 onMeasure 内同步修改视图）。
         */
        fun attachClock(clockView: TextView, scheduleImmediateRefresh: Boolean = true) {
            val isNew = ticker.register(clockView)
            if (isNew) {
                YLog.info(
                    "$TAG attached mode=$clockMode attached=${clockView.isAttachedToWindow} " +
                        "hasShowSeconds=${showSecondsField != null} hasUpdateClock=${updateClockMethod != null} " +
                        "text=${clockView.text}"
                )
                if (osCode >= 33) ensureShowSeconds(clockView)
                if (scheduleImmediateRefresh && clockView.isAttachedToWindow) {
                    mainHandler.post {
                        if (clockView.isAttachedToWindow) refreshClock(clockView)
                    }
                }
            }
        }

        clockResolver.apply {
            firstConstructor { parameterCount = 3 }.hook {
                after {
                    val clockView = instanceOrNull<TextView>() ?: return@after
                    if (!isStatusBarClockView(clockView)) return@after
                    attachClock(clockView, scheduleImmediateRefresh = false)
                }
            }
            firstMethodOrNull { name = "onAttachedToWindow" }?.hook {
                after {
                    val clockView = instanceOrNull<TextView>() ?: return@after
                    if (!isStatusBarClockView(clockView)) return@after
                    attachClock(clockView)
                }
            }
            firstMethodOrNull { name = "onDetachedFromWindow" }?.hook {
                after {
                    val clockView = instanceOrNull<TextView>() ?: return@after
                    if (!isStatusBarClockView(clockView)) return@after
                    ticker.unregister(clockView)
                }
            }
            firstMethod { name = "getSmallTime"; returnType = CharSequence::class }.intercept {
                val original = proceed()
                val clockView = instance<TextView>()
                if (!isStatusBarClockView(clockView)) return@intercept original
                attachClock(clockView, scheduleImmediateRefresh = false)
                clockView.initView()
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
                    val clockView = instanceOrNull<TextView>() ?: return@before
                    if (!isStatusBarClockView(clockView)) return@before
                    if (customMinimumWidth > 0) {
                        clockView.minWidth = customMinimumWidth * 10
                        clockView.minimumWidth = customMinimumWidth * 10
                    }
                }
            }
        }

        //Source StatClock
        statClockResolver.apply {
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

                val statOnMeasure = firstMethodOrNull { name = "onMeasure" }
                statOnMeasure?.intercept {
                    val clockView = instanceOrNull<TextView>()
                        ?: return@intercept proceed()
                    if (!isStatusBarClockView(clockView)) return@intercept proceed()
                    attachClock(clockView)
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
                val refreshWidthMethod = firstMethodOrNull { name = "refreshWidth" }
                refreshWidthMethod?.hook {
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
                val updateMinWidthMethod = firstMethodOrNull { name = "updateMinWidth" }
                updateMinWidthMethod?.hook {
                    before {
                        if (showSecondsField == null) {
                            YLog.error("$TAG mShowSeconds 字段缺失，跳过秒显示注入")
                        } else {
                            ensureShowSeconds(instance)
                        }
                    }
                }
                YLog.info(
                    "$TAG loaded os=$osCode mode=$clockMode format=$customFormat " +
                        "isSecond=$isSecond hasShowSeconds=${showSecondsField != null} " +
                        "hasUpdateClock=${updateClockMethod != null} " +
                        "hasStatOnMeasure=${statOnMeasure != null} " +
                        "hasRefreshWidth=${refreshWidthMethod != null} " +
                        "hasUpdateMinWidth=${updateMinWidthMethod != null}"
                )
            } else {
                YLog.info(
                    "$TAG loaded os=$osCode mode=$clockMode format=$customFormat " +
                        "isSecond=$isSecond hasUpdateClock=${updateClockMethod != null}"
                )
            }
        }

        // 热重载后已有 Clock 不会立刻重走构造/onMeasure/getSmallTime，否则秒数会卡到下一个整分钟；
        // 在主线程主动扫描 WindowManagerGlobal 中的窗口树，立即补挂已挂载的 Clock 并刷新一次。
        mainHandler.post {
            if (synchronized(tickerLock) { activeTicker !== ticker }) return@post
            val attachedCount = attachExistingClocks(clockClass) { view ->
                attachClock(view, scheduleImmediateRefresh = true)
            }
            if (attachedCount > 0) {
                YLog.info("$TAG attached existing clocks count=$attachedCount")
            } else {
                YLog.debug("$TAG no existing clocks found on hook")
            }
        }
    }

    /**
     * 迭代扫描 [android.view.WindowManagerGlobal] 当前持有的根视图，
     * 找出已挂载且匹配 [clockClass] 与状态栏主时钟 id 的 [TextView] 并交给 [onFound] 登记。
     */
    private fun attachExistingClocks(
        clockClass: Class<*>,
        onFound: (TextView) -> Unit,
    ): Int = runCatching {
        val wmgClass = Class.forName("android.view.WindowManagerGlobal")
        val wmg = wmgClass.getDeclaredMethod("getInstance").invoke(null) ?: return@runCatching 0
        val viewsField = wmgClass.getDeclaredField("mViews").apply { isAccessible = true }
        val lockField = runCatching {
            wmgClass.getDeclaredField("mLock").apply { isAccessible = true }
        }.getOrNull()
        val lock = lockField?.get(wmg)
        val roots = if (lock != null) {
            synchronized(lock) { (viewsField.get(wmg) as? List<*>)?.filterIsInstance<View>().orEmpty() }
        } else {
            (viewsField.get(wmg) as? List<*>)?.filterIsInstance<View>().orEmpty()
        }
        val queue = ArrayDeque<View>()
        roots.forEach(queue::addLast)
        var count = 0
        while (queue.isNotEmpty()) {
            val view = queue.removeFirst()
            if (view is TextView && view.isAttachedToWindow &&
                clockClass.isInstance(view) && isStatusBarClockView(view)
            ) {
                onFound(view)
                count++
            }
            if (view is ViewGroup) {
                for (i in 0 until view.childCount) {
                    view.getChildAt(i)?.let(queue::addLast)
                }
            }
        }
        count
    }.onFailure {
        YLog.error("$TAG 扫描已有 Clock 失败", it)
    }.getOrDefault(0)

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