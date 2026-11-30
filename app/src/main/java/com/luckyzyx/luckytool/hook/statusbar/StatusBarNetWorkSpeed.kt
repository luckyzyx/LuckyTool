package com.luckyzyx.luckytool.hook.statusbar

import android.annotation.SuppressLint
import android.graphics.Typeface
import android.net.TrafficStats
import android.os.Build
import android.os.Handler
import android.os.Message
import android.os.SystemClock
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout.LayoutParams
import android.widget.TextView
import androidx.core.view.isVisible
import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.VariousClass
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.hook.utils.firstFieldOrNullSafe
import com.luckyzyx.luckytool.hook.utils.firstMethodOrNullSafe
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.dp
import org.lsposed.lsparanoid.Obfuscate
import kotlin.math.pow

@Obfuscate
@Suppress("MemberVisibilityCanBePrivate")
object StatusBarNetWorkSpeed : YukiBaseHooker() {

    override fun onHook() {
        loadHooker(NetWorkSpeedDelay)
        loadHooker(NetWorkSpeedView)
    }

    @Obfuscate
    object NetWorkSpeedDelay : YukiBaseHooker() {

        /** 自定义刷新间隔：-1 表示不开启，其余按 0.1 秒为单位（见 set_network_speed_interval） */
        private const val DEFAULT_INTERVAL = -1

        /** 旧版布尔开关开启时等价的间隔：1 秒 */
        private const val LEGACY_INTERVAL = 10

        /** 0（0 秒）会让系统 handler 立即重投递，实际按 0.1 秒下限执行 */
        private const val MIN_DELAY_MS = 100L

        /** 间隔（0.1 秒单位）→ 下放给系统的延迟毫秒数 */
        private fun intervalToDelay(interval: Int): Long =
            (interval * 100L).coerceAtLeast(MIN_DELAY_MS)

        override fun onHook() {
            // 旧版 set_network_speed 只有开/关两态，开启时等价于固定 1 秒
            val legacyEnable = preferences(ModulePrefs).getBoolean("set_network_speed", false)
            var interval = preferences(ModulePrefs).getInt(
                "set_network_speed_interval",
                if (legacyEnable) LEGACY_INTERVAL else DEFAULT_INTERVAL
            )
            dataChannel.wait<Int>("set_network_speed_interval") { interval = it }

            //Search postUpdateNetworkSpeedDelay
            VariousClass(
                "com.oplusos.systemui.statusbar.controller.NetworkSpeedController",
                "com.oplus.systemui.statusbar.phone.netspeed.OplusNetworkSpeedControllExImpl", //C13
                "com.oplus.systemui.statusbar.phone.netspeed.OplusNetworkSpeedControllerExImpl" //C14 C15
            ).toClass().resolve().apply {
                val updateNetworkSpeed = firstMethodOrNullSafe { name = "updateNetworkSpeed" }
                if (updateNetworkSpeed == null) {
                    // ColorOS 17 将更新逻辑合入静态 access$updateNetworkSpeed。
                    // 只调整调度间隔，保留系统新增的暂停、挂起与销售模式判断。
                    val schedule = firstMethodOrNullSafe {
                        name = "postUpdateNetworkSpeedDelay"
                        parameters(Long::class)
                    }
                    if (schedule != null) {
                        schedule.hook {
                            before {
                                if (interval < 0) return@before
                                arg(0).set(intervalToDelay(interval))
                            }
                        }
                        return@apply
                    }
                }

                val bgHandler = firstField { name = "bgHandler" }
                val uiHandler = firstField { name = "uiHandler" }
                val lastTime = firstField { name = "lastTime" }
                val lastTotalBytes = firstField { name = "lastTotalBytes" }

                (updateNetworkSpeed ?: firstMethod {
                    name { it.contains("updateNetworkSpeed") }
                }).hook {
                    before {
                        if (interval < 0) return@before
                        val instance = instanceOrNull ?: firstArg().get()

                        val obtain = Message.obtain()
                        obtain.what = 100000
                        var finalTotal = 0L

                        val isConnected = firstField { name = "isConnected" }.of(instance)
                            .get<Boolean>() ?: false
                        val isSwitchOn = firstField { name = "isSwitchOn" }.of(instance)
                            .get<Boolean>() ?: false

                        if (isConnected && isSwitchOn) {
                            val currentTimeMillis = System.currentTimeMillis()
                            var totalByte = firstMethod { name = "getTotalByte" }.of(instance)
                                .invoke<Long>() ?: 0
                            if (totalByte <= 0) {
                                lastTime.copy().of(instance).set(0L)
                                lastTotalBytes.copy().of(instance).set(0L)
                                totalByte = firstMethod { name = "getTotalByte" }.of(instance)
                                    .invoke<Long>() ?: 0
                            }
                            val time = lastTime.copy().of(instance).get<Long>() ?: 0
                            if (time in 0..<currentTimeMillis) {
                                val totalBytes = lastTotalBytes.copy().of(instance).get<Long>() ?: 0
                                if (totalBytes > 0 && totalByte > 0 && totalByte > totalBytes) {
                                    finalTotal =
                                        ((totalByte - totalBytes) * 1000) / (currentTimeMillis - time)
                                }
                            }
                            obtain.arg1 = 1
                            obtain.obj = finalTotal
                            uiHandler.copy().of(instance).get<Handler>()?.removeMessages(100000)
                            uiHandler.copy().of(instance).get<Handler>()?.sendMessage(obtain)
                            lastTime.copy().of(instance).set(currentTimeMillis)
                            lastTotalBytes.copy().of(instance).set(totalByte)
                            bgHandler.copy().of(instance).get<Handler>()?.removeMessages(100001)
                            bgHandler.copy().of(instance).get<Handler>()
                                ?.sendEmptyMessageDelayed(100001, intervalToDelay(interval))
                        } else {
                            obtain.arg1 = 0
                            uiHandler.copy().of(instance).get<Handler>()?.removeMessages(100000)
                            uiHandler.copy().of(instance).get<Handler>()?.sendMessage(obtain)
                            lastTime.copy().of(instance).set(0L)
                            lastTotalBytes.copy().of(instance).set(0L)
                        }
                        result = null
                    }
                }
            }
        }
    }

    @Obfuscate
    object NetWorkSpeedView : YukiBaseHooker() {
        var layoutMode = preferences(ModulePrefs).getString("statusbar_network_layout", "0")

        //用户字体是独立开关：与布局模式无关，默认模式下也可以只开字体
        var userTypeface =
            preferences(ModulePrefs).getBoolean("statusbar_network_user_typeface", false)
        var useBoldFont =
            preferences(ModulePrefs).getBoolean("statusbar_network_use_bold_font_style", false)
        var noSpace = preferences(ModulePrefs).getBoolean("statusbar_network_no_space", false)
        var noSecond = preferences(ModulePrefs).getBoolean("statusbar_network_no_second", false)
        var noUnit = preferences(ModulePrefs).getBoolean("statusbar_network_no_unit", false)
        var getDoubleSize = preferences(ModulePrefs).getInt("set_network_speed_font_size", 7)
        var getBottomPadding =
            preferences(ModulePrefs).getInt("set_network_speed_padding_bottom", 0)
        var setInterval =
            preferences(ModulePrefs).getInt("set_network_speed_double_row_spacing", -1)

        var bMargin = 0
        var tMargin = 0

        private var baselineResolved = false

        /**
         * 解析系统自带的双行基线间距（number 的 bottomMargin / unit 的 topMargin）。
         *
         * 热重载只会重建 hooker 实例，已经存在的 NetworkSpeedView 不会再走 onFinishInflate，
         * 把解析放在 onFinishInflate 里会让重载后的基线间距归零，两行网速就贴在一起了。
         * 因此改为首次真正需要间距时再解析。
         */
        @SuppressLint("DiscouragedApi")
        private fun ensureBaselineMargins(view: View) {
            if (baselineResolved) return
            val res = view.resources
            //5.34dp
            bMargin = res.getDimensionPixelSize(
                res.getIdentifier(
                    "network_speed_number_margin_bottom", "dimen", this@NetWorkSpeedView.packageName
                )
            )
            //7.34dp
            tMargin = res.getDimensionPixelSize(
                res.getIdentifier(
                    "network_speed_unit_margin_top", "dimen", this@NetWorkSpeedView.packageName
                )
            )
            baselineResolved = true
        }

        @SuppressLint("DiscouragedApi")
        override fun onHook() {
            dataChannel.wait<String>("statusbar_network_layout") { layoutMode = it }
            dataChannel.wait<Boolean>("statusbar_network_user_typeface") { userTypeface = it }
            dataChannel.wait<Boolean>("statusbar_network_use_bold_font_style") { useBoldFont = it }
            dataChannel.wait<Boolean>("statusbar_network_no_space") { noSpace = it }
            dataChannel.wait<Boolean>("statusbar_network_no_second") { noSecond = it }
            dataChannel.wait<Boolean>("statusbar_network_no_unit") { noUnit = it }
            dataChannel.wait<Int>("set_network_speed_font_size") { getDoubleSize = it }
            dataChannel.wait<Int>("set_network_speed_padding_bottom") { getBottomPadding = it }
            dataChannel.wait<Int>("set_network_speed_double_row_spacing") { setInterval = it }

            val networkSpeedIconState = VariousClass(
                "com.oplusos.systemui.ext.BaseNetworkControllerImplExt\$NetworkSpeedIconState", //C12
                "com.oplus.systemui.statusbar.phone.netspeed.NetworkSpeedIconState"
            ).toClass()

            //Source NetworkSpeedView
            VariousClass(
                "com.oplusos.systemui.statusbar.widget.NetworkSpeedView",
                "com.oplus.systemui.statusbar.phone.netspeed.widget.NetworkSpeedView" //C14 C15
            ).toClass().resolve().apply {
                val mState = firstField { type = networkSpeedIconState }
                val mBlocked = firstFieldOrNullSafe { name = "mBlocked" }
                val mSpeed = firstField { name = "mSpeed" }
                val mSpeedNumber = firstField { name = "mSpeedNumber" }
                val mSpeedUnit = firstField { name = "mSpeedUnit" }
                val mDefaultBoldFont = firstFieldOrNullSafe { type = Typeface::class }

                //onFinishInflate 时的系统字体，关闭用户字体后用它还原
                var defaultTypeface: Typeface? = null
                //是否已替换过字体：没替换过就不碰视图，默认模式下保持零侵入
                var typefaceApplied = false

                firstMethod { name = "onFinishInflate" }.hook {
                    after {
                        defaultTypeface = if (mDefaultBoldFont != null) {
                            mDefaultBoldFont.copy().of(instance).get<Typeface>()
                        } else {
                            mSpeedNumber.copy().of(instance).get<TextView>()?.typeface
                        }
                        typefaceApplied = false
                    }
                }
                firstMethod { name = "applyNetworkState" }.hook {
                    before {
                        //默认模式不接管文字、字号与间距，全部交给系统
                        if (layoutMode == "0") return@before

                        val viewGroup = instance<ViewGroup>()
                        val state = firstArg().get()
                        if (state == null) {
                            viewGroup.isVisible = false
                            mState.copy().of(instance).set(null)
                            return@before
                        }

                        val copy = state.asResolver().firstMethod { name = "copy" }.invoke()
                        val getVisible = state.asResolver().firstMethod { name = "getVisible" }
                            .invoke<Boolean>() ?: false
                        mState.copy().of(instance).set(copy)
                        val block = mBlocked?.copy()?.of(instance)?.get<Boolean>() ?: false
                        val visible = getVisible && !block
                        if (visible != viewGroup.isVisible) viewGroup.isVisible = visible
                        if (!visible) return@before

                        val speedText = state.asResolver().firstMethod { name = "getSpeedText" }
                            .invoke<Long>() ?: 0
                        if (speedText < 0 || speedText > 1024.0.pow(5.0) * 1000.0) {
                            return@before
                        }
                        mSpeed.copy().of(instance).set(speedText)

                        viewGroup.apply {
                            layoutParams?.width = LayoutParams.WRAP_CONTENT
                            setPadding(0, 0, 0, getBottomPadding.dp)
                        }

                        val mSpeedNumberTv = mSpeedNumber.copy().of(instance).get<TextView>()
                        val mSpeedUnitTv = mSpeedUnit.copy().of(instance).get<TextView>()

                        when (layoutMode) {
                            "1" -> {
                                mSpeedUnitTv?.visibility = View.INVISIBLE

                                mSpeedNumberTv?.apply {
                                    text = getTotalFormatSpeed(
                                        speedText.toFloat(), noSpace, noUnit, noSecond
                                    )
                                    setTextSize(
                                        TypedValue.COMPLEX_UNIT_DIP, getDoubleSize.toFloat() * 2
                                    )
                                    gravity = Gravity.CENTER_VERTICAL or Gravity.END
                                    layoutParams = LayoutParams(layoutParams).apply {
                                        height = LayoutParams.MATCH_PARENT
                                    }
                                }
                            }

                            "2" -> {
                                mSpeedUnitTv?.visibility = View.VISIBLE

                                val (rx, tx) = calcTotal()
                                ensureBaselineMargins(viewGroup)

                                mSpeedNumberTv?.apply {
                                    text = getTotalFormatSpeed(
                                        tx.toFloat(), noSpace, noUnit, noSecond
                                    )
                                    setTextSize(
                                        TypedValue.COMPLEX_UNIT_DIP, getDoubleSize.toFloat()
                                    )
                                    if (setInterval != -1) layoutParams =
                                        LayoutParams(layoutParams).apply {
                                            bottomMargin = bMargin + (setInterval.dp / 2)
                                        }
                                }
                                mSpeedUnitTv?.apply {
                                    text = getTotalFormatSpeed(
                                        rx.toFloat(), noSpace, noUnit, noSecond
                                    )
                                    setTextSize(
                                        TypedValue.COMPLEX_UNIT_DIP, getDoubleSize.toFloat()
                                    )
                                    if (setInterval != -1) layoutParams =
                                        LayoutParams(layoutParams).apply {
                                            topMargin = tMargin + (setInterval.dp / 2)
                                        }
                                }
                            }
                        }
                        result = null
                    }
                    after {
                        //用户字体只看自己的开关，与布局模式无关
                        val mSpeedNumberTv = mSpeedNumber.copy().of(instance).get<TextView>()
                        val mSpeedUnitTv = mSpeedUnit.copy().of(instance).get<TextView>()
                        if (userTypeface) {
                            val typeface =
                                if (useBoldFont) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                            mSpeedNumberTv?.typeface = typeface
                            mSpeedUnitTv?.typeface = typeface
                            typefaceApplied = true
                        } else if (typefaceApplied) {
                            mSpeedNumberTv?.typeface = defaultTypeface
                            mSpeedUnitTv?.typeface = defaultTypeface
                            typefaceApplied = false
                        }
                    }
                }
            }
        }

        var lastRxTotalBytes = 0L
        var lastTxTotalBytes = 0L

        var lastCalcTime = 0L
        var lastCalcTotal = Pair(0L, 0L)

        private fun calcTotal(): Pair<Long, Long> {
            val currentTime = SystemClock.elapsedRealtimeNanos()

            val currentRxBytes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val txBytes = TrafficStats.getRxBytes("lo")
                TrafficStats.getTotalRxBytes() - txBytes
            } else {
                TrafficStats.getTotalRxBytes()
            }
            val currentTxBytes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val txBytes = TrafficStats.getTxBytes("lo")
                TrafficStats.getTotalTxBytes() - txBytes
            } else {
                TrafficStats.getTotalTxBytes()
            }

            if (lastCalcTime == 0L) {
                lastCalcTime = currentTime
                lastRxTotalBytes = currentRxBytes
                lastTxTotalBytes = currentTxBytes
                return Pair(0L, 0L)
            }

            val dtNanos = currentTime - lastCalcTime

            if (dtNanos >= 20L * 1_000_000) {
                val dtSeconds = dtNanos / 1e9
                if (dtSeconds > 0.1) {
                    val rxSpeed = ((currentRxBytes - lastRxTotalBytes) / dtSeconds)
                        .toLong().coerceAtLeast(0)
                    val txSpeed = ((currentTxBytes - lastTxTotalBytes) / dtSeconds)
                        .toLong().coerceAtLeast(0)
                    lastCalcTotal = Pair(rxSpeed, txSpeed)
                }

                lastCalcTime = currentTime
                lastRxTotalBytes = currentRxBytes
                lastTxTotalBytes = currentTxBytes
            }
            return lastCalcTotal
        }

        private fun getTotalFormatSpeed(
            bytes: Float, noSpace: Boolean, noUnit: Boolean, noSecond: Boolean
        ): String {
            var type = 0
            val format = try {
                if (bytes >= (1024 * 1024)) {
                    type = 2
                    "%.1f".format(bytes / (1024 * 1024))
                } else if (bytes >= 1024) {
                    type = 1
                    "%.1f".format(bytes / 1024)
                } else {
                    type = 0
                    "%.1f".format(bytes)
                }
            } catch (_: Throwable) {
                "0.0"
            }
            return format + (if (noSpace) "" else " ") +
                    if (noUnit) "" else when (type) {
                        0 -> "B"
                        1 -> "KB"
                        2 -> "MB"
                        else -> "B"
                    } + if (noSecond) "" else "/s"
        }
    }
}