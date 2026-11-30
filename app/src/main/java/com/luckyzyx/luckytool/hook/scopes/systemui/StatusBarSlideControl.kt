package com.luckyzyx.luckytool.hook.scopes.systemui

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.VariousClass
import com.highcapable.kavaref.resolver.MethodResolver
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.hookAll
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.ModulePrefs
import org.lsposed.lsparanoid.Obfuscate
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * 状态栏滑动调节亮度/音量
 *
 * 在状态栏上左右滑动：
 *  - 亮度：手指横向位置对应亮度（两侧各留 15% 便于到达最低/最高），滑动中临时预览，松手时保存；
 *    按住不动 750ms 直接跳到手指位置的亮度
 *  - 音量：相对滑动，每滑过一段距离调节一格媒体音量并显示音量面板（不会一下跳到最大）
 *  - 分区：从左半边开始滑调亮度，从右半边开始滑调音量
 * 竖向下拉照常展开通知栏：横向移动累计足够多次（且未离开状态栏区域）才接管。
 * 接管后通知栏收到一次 CANCEL，剩下的事件不再交给它，手指上下偏移也不会拉出通知栏/控制中心。
 *
 * 亮度走 ColorOS 自己的 OplusBrightnessControllerExImpl（与控制中心亮度条同源，范围与保存逻辑一致）。
 */
@Obfuscate
object StatusBarSlideControl : YukiBaseHooker() {

    private const val TAG = "LuckyTool_SlideControl"
    private const val KEY_MODE = "statusbar_slide_control_mode"

    private const val MODE_OFF = "0"
    private const val MODE_BRIGHTNESS = "1"
    private const val MODE_VOLUME = "2"
    private const val MODE_SPLIT = "3"

    private const val TARGET_NONE = 0
    private const val TARGET_BRIGHTNESS = 1
    private const val TARGET_VOLUME = 2

    //横向移动事件累计超过此次数才接管（与 Oxygen Customizer 一致）
    private const val LINGER_THRESHOLD = 20
    private const val LONG_PRESS_TIMEOUT = 750L
    private const val BRIGHTNESS_PADDING = 0.15f

    //整屏宽度的这一比例对应媒体音量的全部格数
    private const val VOLUME_SWEEP = 0.6f

    @Volatile
    private var mode = MODE_OFF

    //OplusBrightnessControllerExImpl 实例（构造/初始化/读取亮度时记录，热重载后打开一次控制中心即可拿到）
    @Volatile
    private var brightnessController: Any? = null

    private val handler = Handler(Looper.getMainLooper())

    //以下触摸状态只在主线程访问
    private var statusBarView: View? = null
    private var target = TARGET_NONE
    private var tracking = false
    private var active = false
    private var linger = 0
    private var initialX = 0
    private var initialY = 0
    private var lastVolumeX = 0f
    private var pendingBrightness = -1
    private var lastHapticBucket = -1

    //已给通知栏补发过 CANCEL（本次调节剩下的事件直接拦截）
    private var shadeCancelled = false

    //正在补发 CANCEL，hook 放行给原方法
    private var dispatchingCancel = false

    private val longPressRunnable = Runnable {
        if (!tracking || target != TARGET_BRIGHTNESS) return@Runnable
        statusBarView?.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        active = true
        applyBrightness(initialX)
    }

    override fun onHook() {
        mode = preferences(ModulePrefs).getString(KEY_MODE, MODE_OFF)
        dataChannel.wait<String>(KEY_MODE) { mode = it }

        //Source OplusBrightnessControllerExImpl
        VariousClass(
            "com.oplus.systemui.qs.impl.OplusBrightnessControllerExImpl", //C15+
            "com.oplus.systemui.qs.OplusBrightnessControllerExImpl"
        ).toClassOrNull()?.resolve()?.optional(silent = true)?.apply {
            constructor {}.hookAll { after { brightnessController = instance } }
            firstMethodOrNull { name = "init" }?.hook { after { brightnessController = instance } }
            firstMethodOrNull {
                name = "getBrightness"
                emptyParameters()
            }?.hook { after { brightnessController = instance } }
        } ?: YLog.warn("$TAG: OplusBrightnessControllerExImpl not found")

        //Source PhoneStatusBarViewController$PhoneStatusBarViewTouchHandler
        //状态栏的触摸由它转交给通知栏（shadeViewController.handleExternalTouch），
        //在这里接管才能在滑动调节时不让通知栏跟着下拉
        val touchHandler =
            "com.android.systemui.statusbar.phone.PhoneStatusBarViewController\$PhoneStatusBarViewTouchHandler"
                .toClassOrNull()?.resolve()?.optional(silent = true)
        val onTouchEvent = touchHandler?.firstMethodOrNull {
            name = "onTouchEvent"
            parameters(MotionEvent::class)
        }
        if (touchHandler != null && onTouchEvent != null) {
            val outerField = touchHandler.firstFieldOrNull { name = "this\$0" }
            onTouchEvent.hook {
                before {
                    if (dispatchingCancel) return@before
                    if (mode == MODE_OFF && !tracking) return@before
                    val event = firstArg().get<MotionEvent>() ?: return@before
                    if (statusBarView == null) {
                        statusBarView = outerField?.copy()?.of(instance)?.get<Any>()
                            ?.asResolver()?.optional(silent = true)
                            ?.firstFieldOrNull { name = "mView"; superclass() }?.get<View>()
                    }
                    val alreadyCancelled = shadeCancelled
                    val consume = try {
                        handleTouch(event)
                    } catch (e: Throwable) {
                        YLog.error("$TAG: handleTouch failed", e)
                        reset()
                        false
                    }
                    if (!consume) return@before
                    //开始调节后通知栏收到一次 CANCEL（已下拉的部分会收回），之后的事件不再交给通知栏
                    if (!alreadyCancelled) cancelShade(onTouchEvent, instance, event)
                    shadeCancelled = active
                    result = true
                }
            }
        } else {
            //找不到触摸处理类时退回旧方式：只调节，不拦截通知栏
            YLog.warn("$TAG: PhoneStatusBarViewTouchHandler.onTouchEvent not found, shade not blocked")
            "com.android.systemui.statusbar.phone.PhoneStatusBarViewController".toClassOrNull()
                ?.resolve()?.optional(silent = true)?.apply {
                    val mView = firstFieldOrNull { name = "mView"; superclass() }
                    firstMethodOrNull {
                        name = "onTouch"
                        parameters(MotionEvent::class)
                    }?.hook {
                        before {
                            if (mode == MODE_OFF && !tracking) return@before
                            val event = firstArg().get<MotionEvent>() ?: return@before
                            if (statusBarView == null) {
                                statusBarView = mView?.copy()?.of(instance)?.get<View>()
                            }
                            try {
                                handleTouch(event)
                            } catch (e: Throwable) {
                                YLog.error("$TAG: handleTouch failed", e)
                                reset()
                            }
                        }
                    } ?: YLog.warn("$TAG: PhoneStatusBarViewController.onTouch not found")
                } ?: YLog.warn("$TAG: PhoneStatusBarViewController not found")
        }
    }

    /** 给通知栏补发一个 CANCEL，结束它已开始的下拉（走原方法，hook 里遇到 dispatchingCancel 直接放行） */
    private fun cancelShade(onTouchEvent: MethodResolver<*>, handler: Any?, event: MotionEvent) {
        val cancel = MotionEvent.obtain(event).apply { action = MotionEvent.ACTION_CANCEL }
        dispatchingCancel = true
        try {
            onTouchEvent.self.apply { isAccessible = true }.invoke(handler, cancel)
        } catch (e: Throwable) {
            YLog.error("$TAG: cancel shade failed", e)
        } finally {
            dispatchingCancel = false
            cancel.recycle()
        }
    }

    /** 返回 true 表示这个事件属于正在进行的调节，不再交给通知栏 */
    private fun handleTouch(event: MotionEvent): Boolean {
        val context = statusBarView?.context ?: return false
        val x = event.rawX.toInt()
        val y = event.rawY.toInt()
        //只在状态栏附近开始，向下拉远了就交还给通知栏；开始调节后不再受此限制
        val limit = statusBarHeight(context) * 2

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                reset()
                if (y > limit) return false
                val width = context.resources.displayMetrics.widthPixels
                target = when (mode) {
                    MODE_BRIGHTNESS -> TARGET_BRIGHTNESS
                    MODE_VOLUME -> TARGET_VOLUME
                    MODE_SPLIT -> if (x < width / 2) TARGET_BRIGHTNESS else TARGET_VOLUME
                    else -> TARGET_NONE
                }
                if (target == TARGET_BRIGHTNESS && brightnessController == null) {
                    YLog.debug("$TAG: brightness controller not captured yet, open the control center once")
                    target = TARGET_NONE
                }
                if (target == TARGET_NONE) return false
                tracking = true
                initialX = x
                initialY = y
                lastVolumeX = x.toFloat()
                if (target == TARGET_BRIGHTNESS) {
                    handler.postDelayed(longPressRunnable, LONG_PRESS_TIMEOUT)
                }
                return false
            }

            MotionEvent.ACTION_MOVE -> {
                if (!tracking) return false
                if (active) {
                    apply(context, x)
                    return true
                }
                if (y > limit) {
                    finish()
                    return false
                }
                val xDiff = abs(x - initialX)
                val yDiff = abs(y - initialY)
                val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
                if (xDiff > yDiff) linger++
                if (xDiff > touchSlop || yDiff > touchSlop) handler.removeCallbacks(longPressRunnable)
                if (linger > LINGER_THRESHOLD) {
                    active = true
                    lastVolumeX = x.toFloat()
                    apply(context, x)
                    return true
                }
                return false
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val wasActive = active
                finish()
                return wasActive
            }
        }
        return active
    }

    private fun apply(context: Context, x: Int) {
        when (target) {
            TARGET_BRIGHTNESS -> applyBrightness(x)
            TARGET_VOLUME -> applyVolume(context, x)
        }
    }

    private fun applyBrightness(x: Int) {
        val controller = brightnessController ?: return
        val width = statusBarView?.context?.resources?.displayMetrics?.widthPixels ?: return
        val raw = x.toFloat() / width
        val padded = min(1f - BRIGHTNESS_PADDING, max(BRIGHTNESS_PADDING, raw))
        val fraction = (padded - BRIGHTNESS_PADDING) / (1f - 2f * BRIGHTNESS_PADDING)

        val resolver = controller.asResolver().optional(silent = true)
        val minValue = resolver.firstMethodOrNull {
            name = "getBrightnessMin"; emptyParameters(); superclass()
        }?.invoke<Int>() ?: return
        val maxValue = resolver.firstMethodOrNull {
            name = "getBrightnessMax"; emptyParameters(); superclass()
        }?.invoke<Int>() ?: return
        if (maxValue <= minValue) return

        val value = (minValue + fraction * (maxValue - minValue)).toInt()
        if (value == pendingBrightness) return
        pendingBrightness = value
        //临时预览（与控制中心拖动亮度条相同，ColorOS 内部会按范围钳制）
        resolver.firstMethodOrNull {
            name = "setTemporaryBrightness"; parameterCount = 3; superclass()
        }?.invoke(statusBarView?.display?.displayId ?: 0, value, true)

        //每变化 5% 轻振一次
        val bucket = (fraction * 20).toInt()
        if (bucket != lastHapticBucket) {
            lastHapticBucket = bucket
            statusBarView?.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        }
    }

    private fun commitBrightness() {
        val controller = brightnessController ?: return
        if (pendingBrightness < 0) return
        //保存亮度（写入系统设置，与控制中心亮度条松手时一致）
        controller.asResolver().optional(silent = true).firstMethodOrNull {
            name = "setBrightness"; parameters(Int::class); superclass()
        }?.invoke(pendingBrightness)
    }

    @SuppressLint("WrongConstant")
    private fun applyVolume(context: Context, x: Int) {
        val audio = context.getSystemService(AudioManager::class.java) ?: return
        val maxVolume = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val width = context.resources.displayMetrics.widthPixels
        val minStep = 8f * context.resources.displayMetrics.density
        val stepPx = max(width * VOLUME_SWEEP / maxVolume, minStep)
        val delta = x - lastVolumeX
        val steps = (delta / stepPx).toInt()
        if (steps == 0) return
        val direction = if (steps > 0) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER
        repeat(abs(steps)) {
            audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI)
        }
        lastVolumeX += steps * stepPx
        statusBarView?.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
    }

    private fun finish() {
        handler.removeCallbacks(longPressRunnable)
        if (active && target == TARGET_BRIGHTNESS) commitBrightness()
        reset()
    }

    private fun reset() {
        handler.removeCallbacks(longPressRunnable)
        target = TARGET_NONE
        tracking = false
        active = false
        linger = 0
        pendingBrightness = -1
        lastHapticBucket = -1
        shadeCancelled = false
    }

    @SuppressLint("DiscouragedApi", "InternalInsetResource")
    private fun statusBarHeight(context: Context): Int {
        val id = context.resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (id > 0) context.resources.getDimensionPixelSize(id)
        else (24 * context.resources.displayMetrics.density).toInt()
    }
}
