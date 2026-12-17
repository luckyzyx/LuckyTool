package com.luckyzyx.luckytool.hook.scopes.systemui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Typeface
import android.text.SpannableStringBuilder
import android.text.format.DateFormat
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.RelativeLayout
import android.widget.TextView
import androidx.core.graphics.toColorInt
import androidx.core.view.allViews
import androidx.core.view.children
import androidx.core.view.isVisible
import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.VariousClass
import com.highcapable.kavaref.extension.createInstance
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.hookAll
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.hook.utils.sysui.ClockSwitchHelper
import com.luckyzyx.luckytool.hook.utils.sysui.WeatherInfoParseHelper
import com.luckyzyx.luckytool.utils.A14
import com.luckyzyx.luckytool.utils.A15
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.SDK
import com.luckyzyx.luckytool.utils.dp
import com.luckyzyx.luckytool.utils.safeOf
import java.util.Calendar
import java.util.concurrent.ConcurrentHashMap

/** 已经记录过缺失告警的宿主成员名，避免每次回调（尤其是时钟刷新）重复刷日志，进程内持续有效 */
private val clockMissingLogged = ConcurrentHashMap.newKeySet<String>()

/** 运行期回调缺少可选宿主成员时只记一次日志，调用方随后回退原行为或跳过对应修改 */
private fun logClockMissing(name: String) {
    if (clockMissingLogged.add(name)) {
        YLog.debug("LockScreenClock -> 未找到 $name，跳过")
    }
}

/**
 * 锁屏时钟组件定制，运行在 SystemUI 进程。
 * 按配置选择移除时钟（A15+ 用 KeyguardStyleClockControllerImpl，旧版用 KeyguardClockSwitch）
 * 或应用时钟样式（居中、字体、红一单/双时钟上色）；依赖缺失时保留宿主原样。
 */
object LockScreenClock : YukiBaseHooker() {

    /** 读取移除时钟开关，选择移除实现或样式定制实现。 */
    override fun onHook() {
        val removeClock = preferences(ModulePrefs).getBoolean("remove_lock_screen_clock_component", false)
        if (removeClock) {
            if (SDK >= A15) loadHooker(RemoveLockScreenClock)
            else loadHooker(RemoveLockScreenClockV14)
        } else loadHooker(LockScreenClockStyleV14)
    }

    /** Android 15+ 移除锁屏时钟：拦截 KeyguardStyleClockControllerImpl 的可见性设置，隐藏时钟并跳过原实现。 */
    object RemoveLockScreenClock : YukiBaseHooker() {
        /** 定位 KeyguardStyleClockControllerImpl，并拦截 setKeyguardStyleClockVisibility。 */
        override fun onHook() {
            //Source KeyguardStyleClockControllerImpl
            "com.oplus.systemui.keyguard.clockstyle.KeyguardStyleClockControllerImpl".toClass()
                .resolve().apply {
                    firstMethod { name = "setKeyguardStyleClockVisibility" }.hook {
                        before {
                            val clock = firstFieldOrNull { name = "keyguardStyleClock" }
                                ?.of(instance)?.get<View>()
                            if (clock == null) logClockMissing("keyguardStyleClock")
                            else clock.isVisible = false
                            // 无论字段是否找到都跳过原实现，避免宿主再次显示时钟
                            result = null
                        }
                    }
                }
        }
    }

    /** Android 13.1/14 移除锁屏小时钟：在 KeyguardClockSwitch 的加载与更新入口之后隐藏 mSmallClockFrame。 */
    object RemoveLockScreenClockV14 : YukiBaseHooker() {
        /** 按 SDK 版本定位 KeyguardClockSwitch 的刷新入口，统一隐藏小时钟容器。 */
        override fun onHook() {
            //Source KeyguardClockSwitch
            "com.android.keyguard.KeyguardClockSwitch".toClass().resolve().apply {
                if (SDK >= A14) {
                    // A14 起由 updateClockViews 刷新时钟布局，和 onFinishInflate 一起兜底
                    firstMethod { name = "onFinishInflate" }.hook {
                        after {
                            val frame = firstFieldOrNull { name = "mSmallClockFrame" }
                                ?.of(instance)?.get<View>()
                            if (frame == null) logClockMissing("mSmallClockFrame")
                            else frame.isVisible = false
                        }
                    }
                    firstMethod { name = "updateClockViews" }.hook {
                        after {
                            val frame = firstFieldOrNull { name = "mSmallClockFrame" }
                                ?.of(instance)?.get<View>()
                            if (frame == null) logClockMissing("mSmallClockFrame")
                            else frame.isVisible = false
                        }
                    }
                } else {
                    // 旧版本走 setClockPlugin / updateLockScreenMode 切换锁屏模式，逐个入口隐藏
                    firstMethod { name = "onFinishInflate" }.hook {
                        after {
                            val frame = firstFieldOrNull { name = "mSmallClockFrame" }
                                ?.of(instance)?.get<View>()
                            if (frame == null) logClockMissing("mSmallClockFrame")
                            else frame.isVisible = false
                        }
                    }
                    firstMethod { name = "setClockPlugin" }.hook {
                        after {
                            val frame = firstFieldOrNull { name = "mSmallClockFrame" }
                                ?.of(instance)?.get<View>()
                            if (frame == null) logClockMissing("mSmallClockFrame")
                            else frame.isVisible = false
                        }
                    }
                    firstMethodOrNull { name = "updateLockScreenMode" }?.hook {
                        after {
                            val frame = firstFieldOrNull { name = "mSmallClockFrame" }
                                ?.of(instance)?.get<View>()
                            if (frame == null) logClockMissing("mSmallClockFrame")
                            else frame.isVisible = false
                        }
                    }
                }
            }
        }
    }

    /** 锁屏时钟样式定制（未移除时钟时加载）：处理单/双时钟、红一文本时钟与红一横向时钟的居中、字体和红色数字。 */
    object LockScreenClockStyleV14 : YukiBaseHooker() {
        /** 读取并监听样式配置，按各版本时钟类名安装居中、字体与红一上色 hook。 */
        override fun onHook() {
            var redMode = preferences(ModulePrefs).getString("lock_screen_clock_redone_mode", "0")
            dataChannel.wait<String>("lock_screen_clock_redone_mode") { redMode = it }
            var dualClock =
                preferences(ModulePrefs).getBoolean("apply_lock_screen_dual_clock_redone", false)
            dataChannel.wait<Boolean>("apply_lock_screen_dual_clock_redone") { dualClock = it }
            val isCenter = preferences(ModulePrefs).getBoolean("set_lock_screen_centered", false)
            val userTypeface =
                preferences(ModulePrefs).getBoolean("lock_screen_clock_use_user_typeface", false)
            // 宿主类加载器在 onHook 取一次，运行期回调复用；为空时整体跳过样式定制
            val loader = hostClassLoader ?: run {
                YLog.debug("LockScreenClock -> hostClassLoader 为空，跳过时钟样式定制")
                return
            }
            // 天气与时间信息类用于按参数类型定位双时钟里的时间更新方法
            val weatherInfoClazz = WeatherInfoParseHelper(loader).weatherInfoClazz
            val timeInfoClazz = WeatherInfoParseHelper(loader).timeInfoClazz

            //OPPO/Realme kgd_single_clock / kgd_dual_clock
            //Source SingleClockView kgd_single_clock
            VariousClass(
                "com.oplusos.systemui.keyguard.clock.SingleClockView", //C13
                "com.oplus.systemui.shared.clocks.SingleClockView" //C14
            ).toClass().resolve().apply {
                firstMethod { name = "onFinishInflate" }.hook {
                    after {
                        if (!isCenter && !userTypeface) return@after
                        instance<ViewGroup>().apply {
                            // 居中对齐：顶部留出 20dp，并把直接子视图统一设为水平居中
                            if (isCenter) {
                                setPadding(0, 20.dp, 0, 0)
                                children.forEachIndexed { _, view ->
                                    view.setCenterHorizontally()
                                }
                            }
                            // 用户字体：单时钟内部所有 TextView 改为默认字体
                            if (userTypeface) allViews.filter { it is TextView }
                                .forEachIndexed { _, view ->
                                    (view as TextView).typeface = Typeface.DEFAULT
                                }
                        }
                    }
                }
                (firstMethodOrNull { name = "updateKeyguardLandClock" }
                    ?: firstMethod { name { it.contains("updateKeyguardLandClock") } }).hook {
                    after {
                        // 横屏时钟刷新后会重排布局，这里重新补上顶部间距
                        if (isCenter) instance<ViewGroup>().setPadding(0, 20.dp, 0, 0)
                    }
                }
                firstMethod { name = "updateTime" }.hook {
                    after {
                        if (redMode == "0") return@after
                        val mTimeHour = firstFieldOrNull { name = "mTimeHour" }?.of(instance)
                            ?.get<TextView>() ?: run {
                            logClockMissing("mTimeHour")
                            return@after
                        }
                        val mHour = firstFieldOrNull { name = "mHour" }?.of(instance)
                            ?.get<String>() ?: run {
                            logClockMissing("mHour")
                            return@after
                        }
                        if (mHour.isBlank()) return@after
                        mTimeHour.setClockRed(mHour, redMode)
                    }
                }
            }
            //Source DualClockView kgd_dual_clock
            VariousClass(
                "com.oplusos.systemui.keyguard.clock.DualClockView", //C13
                "com.oplus.systemui.shared.clocks.DualClockView" //C14
            ).toClass().resolve().apply {
                firstMethod { name = "onFinishInflate" }.hook {
                    after {
                        if (!userTypeface) return@after
                        instance<ViewGroup>().allViews.filter { it is TextView }
                            .forEachIndexed { _, view ->
                                (view as TextView).typeface = Typeface.DEFAULT
                            }
                    }
                }
                // 双时钟里携带天气/时间信息参数的方法，按方法名区分本地时间与常驻时间
                method { parameters { it.contains(weatherInfoClazz) } }.hookAll {
                    after {
                        if (!dualClock) return@after
                        val type: String = method.name.let { s ->
                            if (s.contains("updateLocatedTime")) "LocatedTime"
                            else if (s.contains("updateResidentTime")) "ResidentTime"
                            else return@after
                        }
                        // 双参数重载的第一个参数是时间信息对象，单参数重载的 view 就是 instance
                        val view = if (args.size > 1) firstArg().get() ?: return@after
                        else instance
                        when (type) {
                            "LocatedTime" -> {
                                val mLocatedTimeHour = firstFieldOrNull { name = "mLocatedTimeHour" }
                                    ?.of(view)?.get<TextView>() ?: run {
                                    logClockMissing("mLocatedTimeHour")
                                    return@after
                                }
                                val mLocatedTimeInfo = firstFieldOrNull { name = "mLocatedTimeInfo" }
                                    ?.of(view)?.get() ?: run {
                                    logClockMissing("mLocatedTimeInfo")
                                    return@after
                                }
                                val mHour = mLocatedTimeInfo.asResolver()
                                    .firstMethodOrNull { name = "getHour" }?.invoke<String>()
                                    ?: run {
                                        logClockMissing("getHour")
                                        return@after
                                    }
                                mLocatedTimeHour.setClockRed(mHour, redMode)
                            }

                            "ResidentTime" -> {
                                val mResidentTimeHour = firstFieldOrNull { name = "mResidentTimeHour" }
                                    ?.of(view)?.get<TextView>() ?: run {
                                    logClockMissing("mResidentTimeHour")
                                    return@after
                                }
                                val mResidentTimeInfo = firstFieldOrNull { name = "mResidentTimeInfo" }
                                    ?.of(view)?.get() ?: run {
                                    logClockMissing("mResidentTimeInfo")
                                    return@after
                                }
                                val mHour = mResidentTimeInfo.asResolver()
                                    .firstMethodOrNull { name = "getHour" }?.invoke<String>()
                                    ?: run {
                                        logClockMissing("getHour")
                                        return@after
                                    }
                                mResidentTimeHour.setClockRed(mHour, redMode)
                            }
                        }
                    }
                }
            }
            //OnePlus kgd_red_horizontal_single_clock / kgd_red_horizontal_dual_clock
            //Source RedTextClock
            VariousClass(
                "com.oplusos.systemui.keyguard.clock.RedTextClock", //C13
                "com.oplus.systemui.shared.clocks.RedTextClock" //C14
            ).toClass().resolve().apply {
                firstMethod { name = "onTimeChanged" }.hook {
                    after {
                        if (redMode == "0") return@after
                        val mShouldRunTicker = firstFieldOrNull { name = "mShouldRunTicker" }
                            ?.of(instance)?.get<Boolean>() ?: run {
                            logClockMissing("mShouldRunTicker")
                            return@after
                        }
                        if (!mShouldRunTicker) return@after
                        val format = firstFieldOrNull { name = "format" }?.of(instance)
                            ?.get<String>() ?: run {
                            logClockMissing("format")
                            return@after
                        }
                        val mTime = firstFieldOrNull { name = "mTime" }?.of(instance)
                            ?.get<Calendar>() ?: run {
                            logClockMissing("mTime")
                            return@after
                        }
                        val mTimeHour = instance<TextView>()
                        val mHour = DateFormat.format(format, mTime) as String
                        mTimeHour.setClockRed(mHour, redMode)
                    }
                }
            }
            //Source RedHorizontalSingleClockView
            VariousClass(
                "com.oplusos.systemui.keyguard.clock.RedHorizontalSingleClockView", //C13
                "com.oplus.systemui.shared.clocks.RedHorizontalSingleClockView" //C14
            ).toClass().resolve().apply {
                firstMethod { name = "onFinishInflate" }.hook {
                    after {
                        if (!isCenter && !userTypeface) return@after
                        instance<ViewGroup>().apply {
                            if (isCenter) {
                                setPadding(0, 20.dp, 0, 0)
                                children.forEachIndexed { _, view ->
                                    view.setCenterHorizontally()
                                }
                            }
                            if (userTypeface) allViews.filter { it is TextView }
                                .forEachIndexed { _, view ->
                                    (view as TextView).typeface = Typeface.DEFAULT
                                }
                        }
                    }
                }
                // 开启用户字体时跳过宿主自己的字体设置方法，避免覆盖已改好的默认字体
                (firstMethodOrNull { name = "setTextFont" }
                    ?: firstMethod { name { it.contains("setTextFont") } }).intercept { if (userTypeface) null else proceed() }
            }
            //Source RedHorizontalDualClockView
            VariousClass(
                "com.oplusos.systemui.keyguard.clock.RedHorizontalDualClockView", //C13
                "com.oplus.systemui.shared.clocks.RedHorizontalDualClockView" //C14
            ).toClassOrNull()?.resolve()?.apply {
                firstMethod { name = "onFinishInflate" }.hook {
                    after {
                        if (!userTypeface) return@after
                        instance<ViewGroup>().allViews.filter { it is TextView }
                            .forEachIndexed { _, view ->
                                (view as TextView).typeface = Typeface.DEFAULT
                            }
                    }
                }
                // 新版本提供带时间信息参数的 3 参更新方法；旧版本只有无参/单参数的 updateLocateTime
                val locateTime = firstMethodOrNull {
                    parameters { it.contains(timeInfoClazz) }
                    parameterCount = 3
                }
                if (locateTime != null) {
                    method {
                        parameters { it.contains(timeInfoClazz) }
                        parameterCount = 3
                    }.hookAll {
                        after {
                            if (!dualClock) return@after
                            val type: String = method.name.let { s ->
                                if (s.contains("updateLocateTime")) "LocateTime"
                                else if (s.contains("updateResidentTime")) "ResidentTime"
                                else return@after
                            }
                            val view = if (args.size > 1) firstArg().get() ?: return@after
                            else instance
                            when (type) {
                                "LocateTime" -> {
                                    val mLocatedTimeHour = view.asResolver().firstFieldOrNull {
                                        name = "mTvHorizontalLocateClockHour"
                                    }?.get<TextView>() ?: run {
                                        logClockMissing("mTvHorizontalLocateClockHour")
                                        return@after
                                    }
                                    val mLocatedTimeInfo = lastArg().get() ?: return@after
                                    val mHour =
                                        mLocatedTimeInfo.asResolver()
                                            .firstMethodOrNull { name = "getHour" }
                                            ?.invoke<String>() ?: run {
                                            logClockMissing("getHour")
                                            return@after
                                        }
                                    mLocatedTimeHour.setClockRed(mHour, redMode)
                                }

                                "ResidentTime" -> {
                                    val mResidentTimeHour = view.asResolver().firstFieldOrNull {
                                        name = "mTvHorizontalResidentClockHour"
                                    }?.get<TextView>() ?: run {
                                        logClockMissing("mTvHorizontalResidentClockHour")
                                        return@after
                                    }
                                    val mResidentTimeInfo = lastArg().get() ?: return@after
                                    val mHour =
                                        mResidentTimeInfo.asResolver()
                                            .firstMethodOrNull { name = "getHour" }
                                            ?.invoke<String>() ?: run {
                                            logClockMissing("getHour")
                                            return@after
                                        }
                                    mResidentTimeHour.setClockRed(mHour, redMode)
                                }
                            }
                        }
                    }
                } else {
                    // 旧版本没有带时间信息的更新方法，改为在更新后自行取天气/时间信息
                    firstMethod { name = "updateLocateTime" }.hook {
                        after {
                            if (!dualClock) return@after
                            val mContext = firstFieldOrNull { name = "mContext" }?.of(instance)
                                ?.get<Context>() ?: run {
                                logClockMissing("mContext")
                                return@after
                            }
                            val mLocatedTimeHour =
                                firstFieldOrNull { name = "mTvHorizontalLocateClockHour" }
                                    ?.of(instance)?.get<TextView>() ?: run {
                                    logClockMissing("mTvHorizontalLocateClockHour")
                                    return@after
                                }
                            val mLocatedTimeInfo = runCatching {
                                WeatherInfoParseHelper(loader).getLocalTimeInfo(mContext)
                            }.onFailure {
                                YLog.debug("LockScreenClock -> 获取本地时间信息失败", it)
                            }.getOrNull() ?: return@after
                            val mHour = mLocatedTimeInfo.asResolver()
                                .firstMethodOrNull { name = "getHour" }?.invoke<String>()
                                ?: run {
                                    logClockMissing("getHour")
                                    return@after
                                }
                            mLocatedTimeHour.setClockRed(mHour, redMode)
                        }
                    }
                    firstMethod { name = "updateResidentTime" }.hook {
                        after {
                            if (!dualClock) return@after
                            val mContext = firstFieldOrNull { name = "mContext" }?.of(instance)
                                ?.get<Context>() ?: run {
                                logClockMissing("mContext")
                                return@after
                            }
                            val mResidentTimeHour =
                                firstFieldOrNull { name = "mTvHorizontalResidentClockHour" }
                                    ?.of(instance)?.get<TextView>() ?: run {
                                    logClockMissing("mTvHorizontalResidentClockHour")
                                    return@after
                                }
                            val info = runCatching {
                                ClockSwitchHelper(loader).let {
                                    it.getInstance(mContext)
                                        ?.let { its -> it.getResidentWeatherInfo(its) }
                                }
                            }.onFailure {
                                YLog.debug("LockScreenClock -> 获取驻留地天气信息失败", it)
                            }.getOrNull() ?: runCatching {
                                WeatherInfoParseHelper(loader).weatherInfoClazz
                                    .createInstance(isPublic = false)
                            }.onFailure {
                                YLog.debug("LockScreenClock -> 创建驻留地天气信息失败，跳过", it)
                            }.getOrNull() ?: return@after
                            val timeZone = info.asResolver()
                                .firstMethodOrNull { name = "getTimeZone" }
                                ?.invoke<String>() ?: run {
                                logClockMissing("getTimeZone")
                                "0.0"
                            }
                            val mResidentTimeInfo = runCatching {
                                WeatherInfoParseHelper(loader).getResidentTimeInfo(
                                    mContext, timeZone
                                )
                            }.onFailure {
                                YLog.debug("LockScreenClock -> 获取驻留地时间信息失败", it)
                            }.getOrNull() ?: return@after
                            val mHour = mResidentTimeInfo.asResolver()
                                .firstMethodOrNull { name = "getHour" }?.invoke<String>()
                                ?: run {
                                    logClockMissing("getHour")
                                    return@after
                                }
                            mResidentTimeHour.setClockRed(mHour, redMode)
                        }
                    }
                }
                firstMethod { name = "setTextFont" }.intercept { if (userTypeface) null else proceed() }
            }
        }
    }

    /**
     * 把当前视图及其内部时钟容器的 LayoutParams 改为水平居中。
     * 按 RelativeLayout / FrameLayout / LinearLayout 分别重建对应类型的 LayoutParams，
     * 并对内层 LinearLayout 的子视图再套一层水平居中。
     */
    private fun View.setCenterHorizontally() {
        layoutParams = LinearLayout.LayoutParams(layoutParams).apply {
            gravity = Gravity.CENTER_HORIZONTAL
        }
        when (this) {
            is RelativeLayout -> {
                children.forEachIndexed { _, view ->
                    if (view is LinearLayout) {
                        view.children.forEachIndexed { _, views ->
                            views.layoutParams =
                                LinearLayout.LayoutParams(views.layoutParams).apply {
                                    gravity = Gravity.CENTER_HORIZONTAL
                                }
                        }
                    }
                }
            }

            is FrameLayout -> {
                children.forEachIndexed { _, view ->
                    view.layoutParams = FrameLayout.LayoutParams(view.layoutParams).apply {
                        gravity = Gravity.CENTER_HORIZONTAL
                    }
                    if (view is LinearLayout) {
                        view.children.forEachIndexed { _, views ->
                            views.layoutParams =
                                LinearLayout.LayoutParams(views.layoutParams).apply {
                                    gravity = Gravity.CENTER_HORIZONTAL
                                }
                        }
                    }
                }
            }

            is LinearLayout -> {
                children.forEachIndexed { _, view ->
                    view.layoutParams = LinearLayout.LayoutParams(view.layoutParams).apply {
                        gravity = Gravity.CENTER_HORIZONTAL
                    }
                    if (view is LinearLayout) {
                        view.children.forEachIndexed { _, views ->
                            views.layoutParams =
                                LinearLayout.LayoutParams(views.layoutParams).apply {
                                    gravity = Gravity.CENTER_HORIZONTAL
                                }
                        }
                    }
                }
            }
        }
    }

    /**
     * 把时间文本里的数字 "1" 染成红色（redMode == "1" 时）。
     * 优先使用宿主的 red_clock_hour_color 颜色资源，取不到时回退到 #E62F2F；
     * Span 使用与原数字样一致的 34 标志，避免刷新后颜色边界丢失。
     */
    @SuppressLint("DiscouragedApi")
    private fun TextView.setClockRed(format: String, redMode: String) {
        val sp = SpannableStringBuilder(format)
        if (redMode == "1") {
            for (i in format.indices) {
                if (format[i].toString() == "1") {
                    // 优先取宿主主题色，资源缺失时回退固定红色
                    val color = safeOf("#E62F2F".toColorInt()) {
                        context.getColor(
                            resources.getIdentifier(
                                "red_clock_hour_color", "color", packageName
                            )
                        )
                    }
                    sp.setSpan(ForegroundColorSpan(color), i, i + 1, 34)
                }
            }
        }
        text = sp
    }
}