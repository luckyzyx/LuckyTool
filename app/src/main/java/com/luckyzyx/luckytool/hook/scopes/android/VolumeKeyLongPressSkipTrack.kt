package com.luckyzyx.luckytool.hook.scopes.android

import android.content.Context
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.util.Log
import android.view.KeyEvent
import android.view.ViewConfiguration
import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.ModulePrefs
import org.lsposed.lsparanoid.Obfuscate

/**
 * 长按音量键切歌
 *
 * 音乐播放中长按音量+ 切到下一首、长按音量- 切到上一首；短按仍调节音量。
 * 默认仅熄屏生效，可选亮屏也生效（亮屏时长按不再连续调节音量）。
 *
 * 实现：拦截 PhoneWindowManagerExtImpl.overrideInterceptKeyBeforeQueueing 中的音量键按下事件（返回 0 吞掉），
 * 计时 ViewConfiguration.getLongPressTimeout()：
 *  - 计时内松开 = 短按，手动按一次音量调节（熄屏不弹音量条）
 *  - 计时到达 = 长按，发送 MEDIA_NEXT / MEDIA_PREVIOUS 并振动反馈，松开时不再调节音量
 * 通话、响铃中或没有音乐播放时一律放行原生流程（不影响熄屏手电筒等原生音量键手势）。
 */
@Obfuscate
object VolumeKeyLongPressSkipTrack : YukiBaseHooker() {

    private const val TAG = "LuckyTool_VolumeSkipTrack"
    private const val KEY_ENABLE = "volume_key_long_press_skip_track"
    private const val KEY_SCREEN_ON = "volume_key_long_press_skip_track_screen_on"

    private val mHandler = Handler(Looper.getMainLooper())

    //配置：初始化读一次，运行时由 dataChannel 同步
    @Volatile
    private var mEnable = false

    @Volatile
    private var mScreenOn = false

    //以下状态在按键线程写、mHandler 线程读，统一加锁
    private val mLock = Any()
    private var mPendingKeyCode = KeyEvent.KEYCODE_UNKNOWN
    private var mLongPressFired = false
    private var mContext: Context? = null

    private val mLongPressRunnable = Runnable {
        val keyCode: Int
        val context: Context
        synchronized(mLock) {
            if (mPendingKeyCode == KeyEvent.KEYCODE_UNKNOWN) return@Runnable
            keyCode = mPendingKeyCode
            context = mContext ?: return@Runnable
            mLongPressFired = true
        }
        skipTrack(context, keyCode == KeyEvent.KEYCODE_VOLUME_UP)
    }

    override fun onHook() {
        mEnable = preferences(ModulePrefs).getBoolean(KEY_ENABLE, false)
        mScreenOn = preferences(ModulePrefs).getBoolean(KEY_SCREEN_ON, false)
        dataChannel.wait<Boolean>(KEY_ENABLE) { mEnable = it }
        dataChannel.wait<Boolean>(KEY_SCREEN_ON) { mScreenOn = it }

        //Source PhoneWindowManagerExtImpl -> overrideInterceptKeyBeforeQueueing
        "com.android.server.policy.PhoneWindowManagerExtImpl".toClassOrNull()?.resolve()?.apply {
            firstMethodOrNull {
                name = "overrideInterceptKeyBeforeQueueing"
                parameters(KeyEvent::class, Int::class)
            }?.intercept {
                val event = arg<KeyEvent>(0) ?: return@intercept proceed()
                val keyCode = event.keyCode
                if (keyCode != KeyEvent.KEYCODE_VOLUME_UP && keyCode != KeyEvent.KEYCODE_VOLUME_DOWN) {
                    return@intercept proceed()
                }
                //关闭开关时只放行未被接管的按键，避免中途关闭导致已吞掉的按下事件缺少对应松开
                val pending = synchronized(mLock) { mPendingKeyCode }
                if (!mEnable && pending == KeyEvent.KEYCODE_UNKNOWN) return@intercept proceed()

                when (event.action) {
                    KeyEvent.ACTION_DOWN -> {
                        //长按产生的重复按下：已接管则继续吞掉
                        if (event.repeatCount > 0) {
                            return@intercept if (keyCode == pending) 0 else proceed()
                        }
                        val context = getContext(instance) ?: return@intercept proceed()
                        if (!shouldTakeOver(context)) {
                            cancelPending()
                            return@intercept proceed()
                        }
                        synchronized(mLock) {
                            mPendingKeyCode = keyCode
                            mLongPressFired = false
                            mContext = context
                        }
                        mHandler.removeCallbacks(mLongPressRunnable)
                        mHandler.postDelayed(
                            mLongPressRunnable, ViewConfiguration.getLongPressTimeout().toLong()
                        )
                        0
                    }

                    KeyEvent.ACTION_UP -> {
                        if (keyCode != pending) return@intercept proceed()
                        mHandler.removeCallbacks(mLongPressRunnable)
                        val fired: Boolean
                        val context: Context?
                        synchronized(mLock) {
                            fired = mLongPressFired
                            context = mContext
                            mPendingKeyCode = KeyEvent.KEYCODE_UNKNOWN
                            mLongPressFired = false
                        }
                        //短按：补一次音量调节
                        if (!fired && context != null) adjustVolume(context, keyCode)
                        0
                    }

                    else -> proceed()
                }
            } ?: YLog.warn("$TAG: overrideInterceptKeyBeforeQueueing not found")
        } ?: YLog.warn("$TAG: PhoneWindowManagerExtImpl not found")
    }

    private fun getContext(instance: Any?): Context? = try {
        val base = instance?.asResolver()?.firstFieldOrNull { name = "mBase" }?.get<Any>()
        base?.asResolver()?.firstFieldOrNull { name = "mContext"; superclass() }?.get<Context>()
    } catch (e: Throwable) {
        Log.w(TAG, "getContext failed", e)
        null
    }

    private fun shouldTakeOver(context: Context): Boolean {
        val audio = context.getSystemService(AudioManager::class.java) ?: return false
        val power = context.getSystemService(PowerManager::class.java) ?: return false
        if (audio.mode != AudioManager.MODE_NORMAL) return false
        if (!audio.isMusicActive) return false
        return !power.isInteractive || mScreenOn
    }

    private fun cancelPending() {
        mHandler.removeCallbacks(mLongPressRunnable)
        synchronized(mLock) {
            mPendingKeyCode = KeyEvent.KEYCODE_UNKNOWN
            mLongPressFired = false
        }
    }

    private fun adjustVolume(context: Context, keyCode: Int) {
        try {
            val audio = context.getSystemService(AudioManager::class.java) ?: return
            val power = context.getSystemService(PowerManager::class.java)
            val direction =
                if (keyCode == KeyEvent.KEYCODE_VOLUME_UP) AudioManager.ADJUST_RAISE
                else AudioManager.ADJUST_LOWER
            val flags = if (power?.isInteractive == true) AudioManager.FLAG_SHOW_UI else 0
            audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, flags)
        } catch (e: Throwable) {
            Log.w(TAG, "adjustVolume failed", e)
        }
    }

    private fun skipTrack(context: Context, next: Boolean) {
        try {
            val audio = context.getSystemService(AudioManager::class.java) ?: return
            val code = if (next) KeyEvent.KEYCODE_MEDIA_NEXT else KeyEvent.KEYCODE_MEDIA_PREVIOUS
            val now = SystemClock.uptimeMillis()
            audio.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, code, 0))
            audio.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, code, 0))
            vibrate(context)
            Log.d(TAG, "skip track next=$next")
        } catch (e: Throwable) {
            Log.w(TAG, "skipTrack failed", e)
        }
    }

    private fun vibrate(context: Context) {
        try {
            val vibrator = context.getSystemService(Vibrator::class.java) ?: return
            val effect = VibrationEffect.createPredefined(VibrationEffect.EFFECT_HEAVY_CLICK)
            //熄屏时触摸类振动可能被系统忽略，使用通信请求用途保证反馈
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                vibrator.vibrate(
                    effect,
                    VibrationAttributes.createForUsage(VibrationAttributes.USAGE_COMMUNICATION_REQUEST)
                )
            } else {
                vibrator.vibrate(effect)
            }
        } catch (e: Throwable) {
            Log.w(TAG, "vibrate failed", e)
        }
    }
}
