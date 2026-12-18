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
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.dp
import kotlin.math.pow

/**
 * 状态栏实时网速 hooker：在 SystemUI 进程内加载刷新间隔调度与网速视图显示两组子 hooker。
 */
@Suppress("MemberVisibilityCanBePrivate")
object StatusBarNetWorkSpeed : YukiBaseHooker() {

    /** 依次加载刷新间隔控制与网速视图显示 hooker。 */
    override fun onHook() {
        loadHooker(NetWorkSpeedDelay)
        loadHooker(NetWorkSpeedView)
    }

    /**
     * 实时网速刷新调度 hooker：覆写控制器下发给系统 Handler 的刷新延迟，
     * 按用户间隔重排网速更新，并保留系统新增的暂停、挂起与销售模式判断。
     */
    object NetWorkSpeedDelay : YukiBaseHooker() {

        /** 日志前缀，用于记录运行期字段缺失等降级信息。 */
        private const val TAG = "NetWorkSpeedDelay"

        /** 自定义刷新间隔：-1 表示不开启，其余按 0.1 秒为单位（见 set_network_speed_interval） */
        private const val DEFAULT_INTERVAL = -1

        /** 旧版布尔开关开启时等价的间隔：1 秒 */
        private const val LEGACY_INTERVAL = 10

        /** 0（0 秒）会让系统 handler 立即重投递，实际按 0.1 秒下限执行 */
        private const val MIN_DELAY_MS = 100L

        /** 间隔（0.1 秒单位）→ 下放给系统的延迟毫秒数 */
        private fun intervalToDelay(interval: Int): Long =
            (interval * 100L).coerceAtLeast(MIN_DELAY_MS)

        /** 读取刷新间隔并订阅变更，定位网速控制器后接管其刷新调度或每次刷新的延迟。 */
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
                val updateNetworkSpeed = firstMethodOrNull { name = "updateNetworkSpeed" }
                if (updateNetworkSpeed == null) {
                    // ColorOS 17 将更新逻辑合入静态 access$updateNetworkSpeed。
                    // 只调整调度间隔，保留系统新增的暂停、挂起与销售模式判断。
                    val schedule = firstMethodOrNull {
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
                // 运行期 before 回调只通过 copy().of() 绑定实例，这里预先解析可选字段与方法
                val connectedField = firstFieldOrNull { name = "isConnected" }
                val switchOnField = firstFieldOrNull { name = "isSwitchOn" }
                val totalByteMethod = firstMethodOrNull { name = "getTotalByte" }

                (updateNetworkSpeed ?: firstMethod {
                    name { it.contains("updateNetworkSpeed") }
                }).hook {
                    before {
                        if (interval < 0) return@before
                        val instance = instanceOrNull ?: firstArg().get() ?: return@before

                        // 依赖在安装期已解析；任一缺失都回退宿主原实现，避免运行期抛错
                        val connected = connectedField
                        val switchOn = switchOnField
                        val totalByteResolver = totalByteMethod
                        if (connected == null || switchOn == null || totalByteResolver == null) {
                            YLog.error("$TAG 网速控制器字段或方法缺失，回退系统刷新逻辑")
                            return@before
                        }

                        val obtain = Message.obtain()
                        obtain.what = 100000
                        var finalTotal = 0L

                        val isConnected = connected.copy().of(instance).get<Boolean>() ?: false
                        val isSwitchOn = switchOn.copy().of(instance).get<Boolean>() ?: false

                        if (isConnected && isSwitchOn) {
                            val currentTimeMillis = System.currentTimeMillis()
                            var totalByte = totalByteResolver.copy().of(instance).invoke<Long>() ?: 0
                            if (totalByte <= 0) {
                                lastTime.copy().of(instance).set(0L)
                                lastTotalBytes.copy().of(instance).set(0L)
                                totalByte = totalByteResolver.copy().of(instance).invoke<Long>() ?: 0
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

    /**
     * 实时网速视图 hooker：拦截网速视图的文本生成与布局流程，
     * 按配置改写单排/双排显示、字号、字体、间距与单位格式。
     */
    object NetWorkSpeedView : YukiBaseHooker() {

        /** 日志前缀，用于记录运行期状态对象方法缺失等降级信息。 */
        private const val TAG = "NetWorkSpeedView"

        /** 网速显示布局模式："0" 系统默认，"1" 单排合并，"2" 双排显示；由 dataChannel 实时更新。 */
        var layoutMode = preferences(ModulePrefs).getString("statusbar_network_layout", "0")

        //用户字体是独立开关：与布局模式无关，默认模式下也可以只开字体
        /** 是否使用用户选择的字体样式，与布局模式无关；由 dataChannel 更新。 */
        var userTypeface =
            preferences(ModulePrefs).getBoolean("statusbar_network_user_typeface", false)
        /** 用户字体样式下是否使用粗体；由 dataChannel 更新。 */
        var useBoldFont =
            preferences(ModulePrefs).getBoolean("statusbar_network_use_bold_font_style", false)
        /** 速率数字与单位之间是否去掉空格；由 dataChannel 更新。 */
        var noSpace = preferences(ModulePrefs).getBoolean("statusbar_network_no_space", false)
        /** 是否去掉每秒后缀（/s）；由 dataChannel 更新。 */
        var noSecond = preferences(ModulePrefs).getBoolean("statusbar_network_no_second", false)
        /** 是否去掉速率单位（B/KB/MB）；由 dataChannel 更新。 */
        var noUnit = preferences(ModulePrefs).getBoolean("statusbar_network_no_unit", false)
        /** 网速文本字号（dp），默认 7；由 dataChannel 更新。 */
        var getDoubleSize = preferences(ModulePrefs).getInt("set_network_speed_font_size", 7)
        /** 网速视图底部内边距（dp）；由 dataChannel 更新。 */
        var getBottomPadding =
            preferences(ModulePrefs).getInt("set_network_speed_padding_bottom", 0)
        /** 双排模式的自定义行间距（dp），-1 表示使用系统默认间距；由 dataChannel 更新。 */
        var setInterval =
            preferences(ModulePrefs).getInt("set_network_speed_double_row_spacing", -1)

        /** 系统双行布局中数字视图的底部外边距（px），首次需要时从资源解析。 */
        var bMargin = 0
        /** 系统双行布局中单位视图的顶部外边距（px），首次需要时从资源解析。 */
        var tMargin = 0

        /** 是否已完成系统双行基线间距解析，避免热重载后重复读取资源。 */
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

        /** 订阅网速视图配置，并安装视图填充、状态应用与字体覆盖相关 hook。 */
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
                // 视图字段在安装期解析一次，运行期回调只通过 copy().of(实例) 访问
                val mState = firstField { type = networkSpeedIconState }
                val mBlocked = firstFieldOrNull { name = "mBlocked" }
                val mSpeed = firstField { name = "mSpeed" }
                val mSpeedNumber = firstField { name = "mSpeedNumber" }
                val mSpeedUnit = firstField { name = "mSpeedUnit" }
                val mDefaultBoldFont = firstFieldOrNull { type = Typeface::class }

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

                        // 状态对象方法在运行期按实例查找，任一缺失都回退宿主原实现
                        val copyMethod = state.asResolver().firstMethodOrNull { name = "copy" }
                        if (copyMethod == null) {
                            YLog.error("$TAG NetworkSpeedIconState.copy 方法缺失，回退原实现")
                            return@before
                        }
                        val copy = copyMethod.invoke()
                        val getVisibleMethod = state.asResolver()
                            .firstMethodOrNull { name = "getVisible" }
                        if (getVisibleMethod == null) {
                            YLog.error("$TAG NetworkSpeedIconState.getVisible 方法缺失，回退原实现")
                            return@before
                        }
                        val getVisible = getVisibleMethod.invoke<Boolean>() ?: false
                        mState.copy().of(instance).set(copy)
                        val block = mBlocked?.copy()?.of(instance)?.get<Boolean>() ?: false
                        val visible = getVisible && !block
                        if (visible != viewGroup.isVisible) viewGroup.isVisible = visible
                        if (!visible) return@before

                        val getSpeedTextMethod = state.asResolver()
                            .firstMethodOrNull { name = "getSpeedText" }
                        if (getSpeedTextMethod == null) {
                            YLog.error("$TAG NetworkSpeedIconState.getSpeedText 方法缺失，回退原实现")
                            return@before
                        }
                        val speedText = getSpeedTextMethod.invoke<Long>() ?: 0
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

        /** 上次采样时的累计接收字节数，用于计算双排模式的实时下行速率。 */
        var lastRxTotalBytes = 0L
        /** 上次采样时的累计发送字节数，用于计算双排模式的实时上行速率。 */
        var lastTxTotalBytes = 0L

        /** 上次采样的单调时钟时间（纳秒），0 表示尚未建立基线。 */
        var lastCalcTime = 0L
        /** 上次计算得到的（下行、上行）速率缓存（字节/秒）。 */
        var lastCalcTotal = Pair(0L, 0L)

        /**
         * 采样系统总流量并计算上下行速率（字节/秒）。
         * Android 12 起从总流量中扣除回环接口流量；两次采样间隔不足 0.1 秒时复用上次结果。
         */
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

        /** 把字节速率格式化为带单位文本（B/KB/MB 与 /s），并按开关去掉空格、单位或每秒后缀。 */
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