package com.luckyzyx.luckytool.hook.scopes.systemui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.drawable.Drawable
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.ScanResult
import android.net.wifi.WifiInfo
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.view.ViewParent
import android.widget.ImageView
import android.widget.TextView
import androidx.core.view.isVisible
import com.highcapable.betterandroid.ui.extension.view.textToString
import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.VariousClass
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.hook.utils.sysui.AbsSettingsValueProxyUtils
import com.luckyzyx.luckytool.hook.utils.sysui.WifiStandardIconDrawable
import com.luckyzyx.luckytool.hook.utils.sysui.WifiUtils
import com.luckyzyx.luckytool.utils.LogUtils
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.getOSVersionCode
import java.lang.ref.WeakReference
import java.util.concurrent.CopyOnWriteArrayList

/**
 * 在状态栏 WiFi 图标旁强制显示技术标准数字（SystemUI 进程）。
 *
 * C14 及以上走 WiFiDataIcon：拦截 OplusWifiSignalExImpl.bindEx，在宿主没有为 11N/11AC
 * 赋值时，根据当前主 WiFi 标准与系统技术标准图标开关，向 wifi_left/wifi_left_tv 槽位补画数字；
 * C14 以下走 WiFiDataIconV14：只保留移除 WiFi 上下行小箭头的旧逻辑。
 */
object WiFiDataIconRelated : YukiBaseHooker() {

    /** 按系统版本加载对应的 WiFi 图标实现。 */
    override fun onHook() {
        when (getOSVersionCode) {
            in 34..Int.MAX_VALUE -> loadHooker(WiFiDataIcon)
            else -> loadHooker(WiFiDataIconV14)
        }
    }

    /**
     * C14 及以上状态栏 WiFi 技术标准数字显示实现。
     *
     * 宿主只为 11AX/11BE 出数字，这里监听主 WiFi 网络的标准变化，等到宿主摆完槽位后
     * 再为 11N/11AC 补画数字；状态栏、锁屏、AOD 的容器各自记录、各自补画。
     */
    object WiFiDataIcon : YukiBaseHooker() {

        /** 图标槽位资源名，对应 ImageView（旧主题或三方主题区域） */
        private const val WIFI_LEFT_ID_NAME = "wifi_left"

        /** 文本槽位资源名，对应 TextView（C17 等主题标准号文本） */
        private const val WIFI_LEFT_TV_ID_NAME = "wifi_left_tv"

        /** 系统设置中「使用技术标准图标」开关的全局设置键 */
        private const val TECHNICAL_ICON_SWITCH = "wifi_use_technical_standard_icons_switch_on"

        /** 补画标准号图标的宽度（dp） */
        private const val ICON_WIDTH_DP = 22f

        /** 补画标准号图标的高度（dp） */
        private const val ICON_HEIGHT_DP = 17f

        /** 双 WiFi/PassPoint/设置开关判定的缓存时长（毫秒），避免每帧重复反射与读设置 */
        private const val STANDARD_GATE_CACHE_MS = 3000L

        /** 当前主 WiFi 的协议标准，由 NetworkCallback 更新，断开时回到 UNKNOWN */
        @Volatile
        private var wifiStandard = ScanResult.WIFI_STANDARD_UNKNOWN

        /** 当前主 WiFi 是否已连接，只有连接时才允许补画数字 */
        @Volatile
        private var wifiConnected = false

        /** 是否已经注册过 ConnectivityManager 网络回调，避免重复注册 */
        @Volatile
        private var callbackRegistered = false

        /** 当前用来取标准号的主 WiFi 网络：别的 WiFi 网络断开时不能连带清掉状态 */
        @Volatile
        private var wifiNetwork: Network? = null

        /** 诊断日志去重键，状态没变就不重复打 */
        @Volatile
        private var logStateKey: String? = null

        /** 缓存的 wifi_left 资源 id，0 表示当前系统资源里不存在 */
        @Volatile
        private var wifiLeftId = 0

        /** wifi_left 资源 id 是否已查询过，避免每次绑定重复查资源 */
        @Volatile
        private var wifiLeftIdResolved = false

        /** 缓存的 wifi_left_tv 资源 id，0 表示当前系统资源里不存在 */
        @Volatile
        private var wifiLeftTvId = 0

        /** wifi_left_tv 资源 id 是否已查询过 */
        @Volatile
        private var wifiLeftTvIdResolved = false

        /** 上次计算门控结果的时间戳（elapsedRealtime），与 gateAllowed 配套做时间窗缓存 */
        @Volatile
        private var gateCheckedAt = 0L

        /** 时间窗内缓存的门控结果：false 表示当前不允许补画标准号 */
        @Volatile
        private var gateAllowed = false

        /** 状态栏、锁屏、AOD 各自建一份 WiFi 视图并各自走一次 bindEx，每份都有一对 wifi_left/wifi_left_tv。
         * 只记住最后绑定的那一份时，指针经常落在不显示的那份容器上，补画进去必然看不见，所以每份都单独记录、单独补画
         */
        private val slotSets = CopyOnWriteArrayList<LeftSlots>()

        /** 已经挂过布局监听的容器：同一个容器只挂一次，容器换一次挂一次；弱引用避免阻止容器回收 */
        private val observedGroups = CopyOnWriteArrayList<WeakReference<ViewGroup>>()

        /** 主线程 Handler，延迟到主线程执行槽位补画与清理（视图操作必须在主线程） */
        private val mainHandler by lazy { Handler(Looper.getMainLooper()) }

        /** 一份容器上的两个槽位，以及这份容器自己的渲染状态，互不干扰 */
        private class LeftSlots(group: ViewGroup, text: TextView?, image: ImageView?) {
            /** 容器弱引用，容器销毁后自动失效 */
            private val groupRef = WeakReference(group)

            /** 文本槽位弱引用，缺失时为 null */
            private val textRef = WeakReference(text)

            /** 图标槽位弱引用，缺失时为 null */
            private val imageRef = WeakReference(image)

            /** 宿主这份容器当前用哪个槽位渲染；null 表示还没观察到，按 C17 主题的文本槽处理 */
            @Volatile
            var textMode: Boolean? = null

            /** 自己写进 wifi_left_tv 的文本，断开连接、换成宿主自己出数字的标准时要原样收掉 */
            @Volatile
            var injectedText: String? = null

            /** 自己画进 wifi_left 的数字，同样用于断开清理和避免每帧重设 drawable */
            @Volatile
            var injectedDigit: Char? = null

            /** 取容器实例，已被回收时返回 null */
            fun group(): ViewGroup? = groupRef.get()

            /** 取文本槽位，已被回收时返回 null */
            fun text(): TextView? = textRef.get()

            /** 取图标槽位，已被回收时返回 null */
            fun image(): ImageView? = imageRef.get()
        }

        /** 读取强制显示标准号开关，开启时拦截 bindEx 记录每次绑定的槽位容器。 */
        override fun onHook() {
            val forceStandard =
                preferences(ModulePrefs).getBoolean("force_display_wifi_standard", false)

            if (!forceStandard) return

            //Source OplusWifiSignalExImpl
            // 宿主只给 11AX(6)/11BE(8) 赋值：技术标准图标开时 wifiLeftResId 给 stat_signal_wifi_6/7，
            // 或 O17 主题下 wifiLeftText 给 "6"/"7"。11N(4)/11AC(5) 两条路径都返回空，两个槽位一并隐藏，
            // 所以这两个标准要在宿主每次摆完槽位之后自己补上
            runCatching {
                "com.oplus.systemui.statusbar.pipeline.OplusWifiSignalExImpl".toClass().resolve()
                    .firstMethod { name = "bindEx"; parameterCount = 3 }.intercept {
                        val result = proceed()
                        // 补画失败不能影响宿主 bindEx 的返回值，异常只记日志
                        arg<ViewGroup>(0)?.let { group ->
                            runCatching { captureLeftViews(group) }
                                .onFailure { YLog.error("wifi standard: captureLeftViews failed", it) }
                        }
                        result
                    }
            }.onFailure { YLog.warn("wifi left bindEx hook failed: " + it.message) }
        }

        /** 记录一次 bindEx 传进来的信号容器及其 wifi_left/wifi_left_tv 槽位，并挂上布局与帧前观察。 */
        private fun captureLeftViews(viewGroup: ViewGroup) {
            val context = viewGroup.context ?: return
            val leftId = resolveWifiLeftId(context)
            val leftTvId = resolveWifiLeftTvId(context)
            val imageView = if (leftId != 0) viewGroup.findViewById<ImageView>(leftId) else null
            val textView = if (leftTvId != 0) viewGroup.findViewById<TextView>(leftTvId) else null
            ensureWifiCallback(context)
            // 同一个容器重新绑定时替换掉旧记录，已经随状态栏销毁的记录顺手清掉
            dropSlots { it.group() == null || it.group() === viewGroup }
            if (imageView != null || textView != null) {
                slotSets += LeftSlots(viewGroup, textView, imageView)
                ensureObservers(viewGroup)
            }
            YLog.debug(
                "wifi left capture: group=${Integer.toHexString(System.identityHashCode(viewGroup))}" +
                    " left=$wifiLeftId tv=$wifiLeftTvId" +
                    " image=${imageView != null} text=${textView != null} sets=${slotSets.size}"
            )
            onGroupLaidOut(viewGroup)
        }

        /**
         * 按条件移除容器记录。
         *
         * 容器记录要用 CopyOnWriteArrayList 的逐个删除：它的迭代器不支持 remove，批量删除会抛异常。
         */
        private fun dropSlots(predicate: (LeftSlots) -> Boolean) {
            slotSets.toList().forEach { if (predicate(it)) slotSets.remove(it) }
        }

        /**
         * 给每份容器挂两个观察回调：布局后看一次（宿主摆完槽位的落点），帧前再看一次。
         *
         * 宿主的 combine 收集器在协程里随时重写可见性，只有帧前这一遍赶得上；不挂 framework 的 setter。
         * 两个回调都运行在宿主布局线程，异常必须在这里吞掉并记日志，避免宿主崩在 view 回调上。
         */
        private fun ensureObservers(group: ViewGroup) {
            if (observedGroups.any { it.get() === group }) return
            observedGroups.toList().forEach { if (it.get() == null) observedGroups.remove(it) }
            observedGroups += WeakReference(group)
            val groupRef = WeakReference(group)
            group.viewTreeObserver.addOnGlobalLayoutListener {
                runCatching { groupRef.get()?.let { onGroupLaidOut(it) } }
                    .onFailure { YLog.error("wifi standard: global layout callback failed", it) }
            }
            group.viewTreeObserver.addOnPreDrawListener {
                runCatching { groupRef.get()?.let { onPreDraw(it) } }
                    .onFailure { YLog.error("wifi standard: preDraw callback failed", it) }
                true
            }
        }

        /** 宿主摆完槽位后的落点：只有它没在这份容器里出东西时才补画。 */
        private fun onGroupLaidOut(group: ViewGroup) {
            val slots = slotSets.firstOrNull { it.group() === group } ?: return
            if (slots.text() == null && slots.image() == null) return
            if (hostOwnsSlots(slots)) return
            applyLowStandardDigit()
        }

        /**
         * 判断宿主是否已在这份容器里自己画了标准号，并记录它使用的槽位。
         *
         * 宿主主题决定用哪个槽位：默认主题走 wifi_left_tv 文本，只有缺 O17 信号图的三方主题才走 wifi_left 图标。
         * 宿主自己出了东西就让位，同时记下它用的是哪个槽位；两个槽位同时被收起，
         * 就是「这个标准宿主不管」，这时才轮到我们补画。
         */
        private fun hostOwnsSlots(slots: LeftSlots): Boolean {
            val textView = slots.text()
            val imageView = slots.image()
            if (textView?.isVisible == true) {
                slots.textMode = true
                return true
            }
            if (imageView?.isVisible == true) {
                slots.textMode = false
                return true
            }
            return false
        }

        /**
         * 帧前补画：宿主在协程里收起槽位不一定会重新走全局布局回调，
         * 每帧画之前比对一次，才能保证用户看到的画面里是我们的结果。
         */
        private fun onPreDraw(group: ViewGroup) {
            if (!wifiConnected) return
            val digit = lowStandardDigitOf(wifiStandard) ?: return
            val slots = slotSets.firstOrNull { it.group() === group } ?: return
            if (hostOwnsSlots(slots)) return
            paintLowDigit(slots, digit)
        }

        /** 11N/11AC 宿主不会给任何槽位赋值，按各容器自己用的槽位把标准号补上。 */
        private fun applyLowStandardDigit() {
            // 视图操作只能在主线程；从其他线程进来时转投主线程 Handler
            if (Looper.myLooper() != Looper.getMainLooper()) {
                mainHandler.post {
                    runCatching { applyLowStandardDigit() }
                        .onFailure { YLog.error("wifi standard: applyLowStandardDigit failed", it) }
                }
                return
            }
            if (slotSets.isEmpty()) return
            dropSlots { it.group() == null }
            val digit = lowStandardDigitOf(wifiStandard)
            val state = describeSets()
            logState("apply $wifiStandard|$wifiConnected|$digit|$state") {
                "wifi standard apply: standard=$wifiStandard connected=$wifiConnected" +
                    " digit=$digit sets=${slotSets.size} [$state]"
            }
            if (digit == null) return
            if (!wifiConnected) return
            slotSets.forEach { paintLowDigit(it, digit) }
        }

        /**
         * 只补画这一个容器：宿主已经在这份容器里出了东西就让它自己画。
         *
         * 写入前先比对现值，否则帧前回调会和宿主的每帧收回打架，变成每帧一次布局。
         */
        private fun paintLowDigit(slots: LeftSlots, digit: Char) {
            if (slots.textMode != false) {
                val textView = slots.text() ?: return
                if (!isStandardIconEnabled(textView.context)) return
                val text = digit.toString()
                slots.injectedText = text
                slots.injectedDigit = null
                if (textView.textToString() != text) textView.text = text
                if (textView.visibility != View.VISIBLE) textView.visibility = View.VISIBLE
            } else {
                val imageView = slots.image() ?: return
                if (!isStandardIconEnabled(imageView.context)) return
                if (slots.injectedDigit != digit) {
                    slots.injectedDigit = digit
                    slots.injectedText = null
                    imageView.setImageDrawable(buildDigitDrawable(imageView.context, digit))
                }
                if (imageView.visibility != View.VISIBLE) imageView.setVisibility(View.VISIBLE)
            }
        }

        /** 断开后宿主不会再发一次（resId 和 text 都没变化），自己塞进去的数字要自己收掉。 */
        private fun clearLowDigit() {
            // 视图操作只能在主线程；从其他线程进来时转投主线程 Handler
            if (Looper.myLooper() != Looper.getMainLooper()) {
                mainHandler.post {
                    runCatching { clearLowDigit() }
                        .onFailure { YLog.error("wifi standard: clearLowDigit failed", it) }
                }
                return
            }
            val hostOwnsDigit = lowStandardDigitOf(wifiStandard) == null
            slotSets.forEach { slots ->
                val injected = slots.injectedText
                if (injected != null) {
                    slots.injectedText = null
                    val textView = slots.text()
                    if (textView != null && textView.textToString() == injected) {
                        textView.text = ""
                        textView.visibility = View.GONE
                    }
                }
                val imageView = slots.image() ?: return@forEach
                if (hostOwnsDigit && imageView.drawable is WifiStandardIconDrawable) {
                    slots.injectedDigit = null
                    imageView.setVisibility(View.GONE)
                }
            }
        }

        /** 解析并缓存状态栏资源中的 wifi_left 图标 id，每个进程只查一次。 */
        @SuppressLint("DiscouragedApi")
        private fun resolveWifiLeftId(context: Context): Int {
            if (wifiLeftIdResolved) return wifiLeftId
            wifiLeftIdResolved = true
            wifiLeftId = context.resources.getIdentifier(WIFI_LEFT_ID_NAME, "id", packageName)
            if (wifiLeftId == 0) YLog.warn("wifi_left not found in $packageName resources")
            return wifiLeftId
        }

        /** 解析并缓存状态栏资源中的 wifi_left_tv 文本 id，每个进程只查一次。 */
        @SuppressLint("DiscouragedApi")
        private fun resolveWifiLeftTvId(context: Context): Int {
            if (wifiLeftTvIdResolved) return wifiLeftTvId
            wifiLeftTvIdResolved = true
            wifiLeftTvId =
                context.resources.getIdentifier(WIFI_LEFT_TV_ID_NAME, "id", packageName)
            if (wifiLeftTvId == 0) YLog.warn("wifi_left_tv not found in $packageName resources")
            return wifiLeftTvId
        }

        /** 宿主自己会给 11AX/11BE 出数字（还会出 "6E"），这里只补宿主不管的 11N/11AC。 */
        private fun lowStandardDigitOf(standard: Int): Char? = when (standard) {
            ScanResult.WIFI_STANDARD_11N -> '4'
            ScanResult.WIFI_STANDARD_11AC -> '5'
            else -> null
        }

        /** 按当前屏幕密度构造指定数字的自绘标准号图标。 */
        private fun buildDigitDrawable(context: Context, digit: Char): Drawable {
            val density = context.resources.displayMetrics.density
            return WifiStandardIconDrawable(
                digit = digit,
                widthPx = (ICON_WIDTH_DP * density).toInt(),
                heightPx = (ICON_HEIGHT_DP * density).toInt()
            )
        }

        /** 在时间窗内复用门控结果；过期后重新判断双 WiFi、PassPoint 与系统技术标准图标开关。 */
        private fun isStandardIconEnabled(context: Context): Boolean {
            val now = SystemClock.elapsedRealtime()
            if (now - gateCheckedAt < STANDARD_GATE_CACHE_MS) return gateAllowed
            gateCheckedAt = now
            gateAllowed = evaluateStandardGate(context)
            return gateAllowed
        }

        /**
         * 判断当前是否允许补画标准号。
         *
         * 双 WiFi / PassPoint 由宿主自己接管标准号，系统技术标准图标开关没开时宿主也不显示，
         * 任何一项读不到都按「不补画」处理，但要把原因留下来，不能静默失效。
         */
        private fun evaluateStandardGate(context: Context): Boolean {
            val classLoader = hostClassLoader ?: return false
            // WifiUtils 构造时也会反射宿主类，宿主改动导致的异常同样要降级为「不补画」
            val wifiUtils = runCatching { WifiUtils(classLoader) }
                .onFailure { YLog.warn("wifi standard gate: WifiUtils init failed: " + it.message) }
                .getOrNull() ?: return false
            val dualWifi = runCatching { wifiUtils.isDualWifiConnected(context) }
                .onFailure { YLog.warn("wifi standard gate: isDualWifiConnected failed: " + it.message) }
                .getOrDefault(false)
            if (dualWifi) return false
            val passPoint = runCatching { wifiUtils.isPassPointAp(context) }
                .onFailure { YLog.warn("wifi standard gate: isPassPointAp failed: " + it.message) }
                .getOrDefault(false)
            return !passPoint && runCatching {
                AbsSettingsValueProxyUtils(classLoader)
                    .getGlobalIntValue(context, TECHNICAL_ICON_SWITCH, 0) == 1
            }.onFailure { YLog.warn("wifi standard gate: technical switch read failed: " + it.message) }
                .getOrDefault(false)
        }

        /** 注册一次 ConnectivityManager 网络回调，跟踪主 WiFi 的连接状态与协议标准。 */
        @SuppressLint("MissingPermission")
        private fun ensureWifiCallback(context: Context) {
            if (callbackRegistered) return
            callbackRegistered = true
            runCatching {
                val manager = (context.applicationContext ?: context)
                    .getSystemService(classOf<ConnectivityManager>()) ?: return
                val request = NetworkRequest.Builder().apply {
                    addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                    addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                }.build()
                manager.registerNetworkCallback(
                    request,
                    // 只关心主 WiFi 网络的能力变化与断开事件，回调固定派发到主线程 Handler
                    object : ConnectivityManager.NetworkCallback() {
                        /** 主 WiFi 能力变化时读取其协议标准并触发补画。 */
                        override fun onCapabilitiesChanged(
                            network: Network, networkCapabilities: NetworkCapabilities
                        ) {
                            // 宿主或反射异常不能从 NetworkCallback 逃逸到 SystemUI 主线程
                            runCatching {
                                val info = networkCapabilities.transportInfo as? WifiInfo ?: return
                                val isPrimary = runCatching {
                                    info.asResolver().firstMethodOrNull {
                                        name = "isPrimary"; emptyParameters()
                                    }?.invoke<Boolean>() ?: false
                                }.onFailure {
                                    YLog.warn("wifi standard: isPrimary failed: " + it.message)
                                }.getOrDefault(false)
                                if (!isPrimary) return
                                wifiNetwork = network
                                wifiConnected = true
                                onWifiStandardChanged(info.wifiStandard)
                            }.onFailure { YLog.error("wifi standard: onCapabilitiesChanged failed", it) }
                        }

                        //只有当前取标准号的那个网络断开才收掉状态，避免别的 WiFi 网络（副卡热点等）
                        //断开时把主网络的标准号一起清掉，之后又等不到新的回调
                        override fun onLost(network: Network) {
                            runCatching {
                                if (network != wifiNetwork) return
                                wifiNetwork = null
                                wifiConnected = false
                                wifiStandard = ScanResult.WIFI_STANDARD_UNKNOWN
                                clearLowDigit()
                            }.onFailure { YLog.error("wifi standard: onLost failed", it) }
                        }
                    },
                    mainHandler
                )
            }.onFailure { YLog.error("register wifi network callback failed", it) }
        }

        /** 记录新的 WiFi 协议标准并触发一次槽位补画。 */
        private fun onWifiStandardChanged(standard: Int) {
            if (wifiStandard != standard) wifiStandard = standard
            applyLowStandardDigit()
        }

        /** 补画前每份容器的状态：group:isShown-textVisibility-imageVisibility。
         * 容器不显示（isShown=0）时补画进去是看不见的，靠这行区分「补错容器」和「容器被宿主收起」。
         */
        private fun describeSets(): String = slotSets.joinToString(" ") { slots ->
            val group = slots.group()
            val shown = group?.isShown == true
            buildString {
                append(Integer.toHexString(System.identityHashCode(group)))
                append(if (shown) ":1" else ":0")
                append('-').append(slots.text()?.visibility ?: -1)
                append('-').append(slots.image()?.visibility ?: -1)
                if (!shown) append('(').append(hiddenAncestorOf(slots.text() ?: slots.image())).append(')')
            }
        }

        /** 槽位自己 visible=0、用户还是看不到，差别就在某个祖先被收起了：打出这层才知道是补错了容器还是整条状态栏被收起。 */
        private fun hiddenAncestorOf(view: View?): String {
            var parent: ViewParent? = view?.parent
            while (parent is View) {
                if (parent.visibility != View.VISIBLE) {
                    return "${parent.javaClass.simpleName}#${parent.id} vis=${parent.visibility}"
                }
                parent = parent.parent
            }
            return "none"
        }

        /** 布局每帧都会回调，同一组状态只打一行，状态变了才再打。 */
        private inline fun logState(key: String, message: () -> String) {
            if (key == logStateKey) return
            logStateKey = key
//            YLog.debug(message())
            LogUtils.d("applyLowStandardDigit","logState",message(),true)
        }
    }

    /**
     * C14 以下状态栏 WiFi 图标的上下行箭头移除实现。
     *
     * 拦截 OplusStatusBarWifiView 的初始化与状态更新，把 mWifiActivity 视图隐藏，
     * 不影响其他状态栏图标逻辑。
     */
    object WiFiDataIconV14 : YukiBaseHooker() {

        /** 日志前缀。 */
        private const val TAG = "WiFiDataIconV14"

        /** 读取移除上下行箭头开关，开启时在初始化与更新状态后隐藏 mWifiActivity。 */
        override fun onHook() {
            val removeInout = preferences(ModulePrefs).getBoolean("remove_wifi_data_inout", false)

            //Source OplusStatusBarWifiView
            VariousClass(
                "com.oplusos.systemui.statusbar.OplusStatusBarWifiView",
                "com.oplus.systemui.statusbar.phone.signal.OplusStatusBarWifiViewExImpl"
            ).toClass().resolve().apply {
                // 提前解析字段句柄，回调里每次用 copy().of(instance) 绑定当前视图实例
                val wifiActivity = firstFieldOrNull { name = "mWifiActivity" }
                if (wifiActivity == null) {
                    YLog.warn("$TAG mWifiActivity not found, skip wifi activity hiding")
                    return@apply
                }
                firstMethod { name = "initViewState" }.hook {
                    after {
                        if (!removeInout) return@after
                        wifiActivity.copy().of(instance).get<View>()?.isVisible = false
                    }
                }
                firstMethod { name = "updateState" }.intercept {
                    val original = proceed()
                    if (!removeInout) return@intercept original
                    wifiActivity.copy().of(instance).get<View>()?.isVisible = false
                    original
                }
            }
        }
    }
}