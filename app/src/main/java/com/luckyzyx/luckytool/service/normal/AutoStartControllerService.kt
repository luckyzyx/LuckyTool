package com.luckyzyx.luckytool.service.normal

import android.annotation.SuppressLint
import android.app.ForegroundServiceStartNotAllowedException
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import com.highcapable.betterandroid.ui.component.notification.factory.Notification
import com.highcapable.betterandroid.ui.component.notification.factory.NotificationChannel
import com.highcapable.betterandroid.ui.component.notification.factory.startForeground
import com.highcapable.betterandroid.ui.component.notification.type.NotificationImportance
import com.luckyzyx.luckytool.R
import com.luckyzyx.luckytool.utils.A14
import com.luckyzyx.luckytool.utils.CommandUtils
import com.luckyzyx.luckytool.utils.GlobalKeyValue.keyFpsAutoStart
import com.luckyzyx.luckytool.utils.GlobalKeyValue.keyFpsCur
import com.luckyzyx.luckytool.utils.GlobalKeyValue.keyGlobalDCMode
import com.luckyzyx.luckytool.utils.GlobalKeyValue.keyHighBrightness
import com.luckyzyx.luckytool.utils.GlobalKeyValue.keyTileAutoStart
import com.luckyzyx.luckytool.utils.GlobalKeyValue.keyTouchSamplingRate
import com.luckyzyx.luckytool.utils.GlobalKeyValue.keyTouchSamplingRateLevel
import com.luckyzyx.luckytool.utils.SDK
import com.luckyzyx.luckytool.utils.SettingsPrefs
import com.luckyzyx.luckytool.utils.getBoolean
import com.luckyzyx.luckytool.utils.getInt
import com.luckyzyx.luckytool.utils.getString
import com.luckyzyx.luckytool.utils.showToast
import com.topjohnwu.superuser.ShellUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.internal.toHexString

/**
 * 自启控制器：由系统界面在解锁、磁贴开关变化时以 startForegroundService 唤起。
 *
 * - startForeground 必须在 onStartCommand 里同步调用：系统从 startForegroundService 起计时，
 *   放到后台协程里一旦被拖慢或抛错，就会触发 ForegroundServiceDidNotStartInTimeException。
 * - 停止只用 stopSelfResult(startId)：连续唤起时，较早一次执行完不能把后一次也停掉，
 *   否则后一次还没前台化就被停止，系统同样按「未调用 startForeground」处理。
 */
class AutoStartControllerService : Service() {

    private val CHANNEL_ID = "auto_start_channel"
    private val NOTIFY_ID = 1001

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** 串行执行命令，保证最后一次唤起最后结束，stopSelfResult 才能在正确的时机停下服务 */
    private val commandLock = Mutex()

    @SuppressLint("WrongConstant", "InlinedApi")
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try {
            val channel = NotificationChannel(
                channelId = CHANNEL_ID, importance = NotificationImportance.LOW
            ) {
                name = getString(R.string.auto_start_service_channel_name)
            }
            val notify = Notification(
                context = this@AutoStartControllerService, channel = channel
            ) {
                smallIconResId = R.mipmap.ic_launcher_round
                contentTitle = getString(R.string.auto_start_service_channel_title)
                autoCancel(false)
                ongoing(true)
            }
            if (SDK >= A14) startForeground(
                NOTIFY_ID, notify, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            ) else startForeground(NOTIFY_ID, notify)
        } catch (@SuppressLint("NewApi") _: ForegroundServiceStartNotAllowedException) {
            showToast(getString(R.string.service_auto_start_controller_not_allow_tips))
            stopSelf(startId)
            return START_NOT_STICKY
        } catch (_: Exception) {
            showToast("AutoStartControllerService cannot be started!")
            stopSelf(startId)
            return START_NOT_STICKY
        }

        serviceScope.launch {
            try {
                commandLock.withLock { runCatching { runAutoStartCommands() } }
            } finally {
                //只有这是最近一次唤起时才会真正停止；停止时前台通知随之移除
                stopSelfResult(startId)
            }
        }
        return START_NOT_STICKY
    }

    private fun runAutoStartCommands() {
        val command = ArrayList<String>()
        //FPS自启
        if (getBoolean(SettingsPrefs, keyFpsAutoStart, false)) {
            val fpsCur = getInt(SettingsPrefs, keyFpsCur, -1)
            if (fpsCur != -1) command.add(CommandUtils.setRefreshRate + fpsCur)
        }
        //磁贴自启
        if (getBoolean(SettingsPrefs, keyTileAutoStart, false)) {
            //触控采样率相关
            if (getBoolean(SettingsPrefs, keyTouchSamplingRate, false)) {
                val level = getString(SettingsPrefs, keyTouchSamplingRateLevel, "240")
                val int16 = level.toInt().toHexString()
                command.add(CommandUtils.touchPanel + int16)
//                command.add("start touchDaemon && ps -A | grep touchDaemon")
                command.add(CommandUtils.touchHidl + int16)
            }
            //高亮度模式
            if (getBoolean(SettingsPrefs, keyHighBrightness, false)) {
                command.add(CommandUtils.highBrightness)
            }
            //全局DC模式
            if (getBoolean(SettingsPrefs, keyGlobalDCMode, false)) {
                command.add(CommandUtils.globalDCModeOppo)
                command.add(CommandUtils.globalDCModeOplus)
            }
        }
        if (command.isNotEmpty()) ShellUtils.fastCmd(*command.toTypedArray())
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? {
        return null
    }
}