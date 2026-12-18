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
import com.luckyzyx.luckytool.utils.LogUtils
import com.luckyzyx.luckytool.utils.SDK
import com.luckyzyx.luckytool.utils.SettingsPrefs
import com.luckyzyx.luckytool.utils.getBoolean
import com.luckyzyx.luckytool.utils.getInt
import com.luckyzyx.luckytool.utils.getString
import com.luckyzyx.luckytool.utils.showToast
import com.topjohnwu.superuser.ShellUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.internal.toHexString

/**
 * 自启控制器：由系统界面在解锁、磁贴开关变化时以 startForegroundService 唤起，
 * 按偏好一次性重放 FPS 自启、触控采样率、高亮度、全局 DC 等需要 root 的开关命令。
 *
 * - startForeground 必须在 onStartCommand 里同步调用：系统从 startForegroundService 起计时，
 *   放到后台协程里一旦被拖慢或抛错，就会触发 ForegroundServiceDidNotStartInTimeException。
 * - 停止只用 stopSelfResult(startId)：连续唤起时，较早一次执行完不能把后一次也停掉，
 *   否则后一次还没前台化就被停止，系统同样按「未调用 startForeground」处理。
 */
class AutoStartControllerService : Service() {

    /** 前台通知所用通知渠道 ID */
    private val CHANNEL_ID = "auto_start_channel"
    /** 前台通知 ID */
    private val NOTIFY_ID = 1001

    /** 与 Service 生命周期绑定的协程作用域：SupervisorJob 保证单个任务失败不影响其它任务，onDestroy 时整体取消 */
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** 串行执行命令，保证最后一次唤起最后结束，stopSelfResult 才能在正确的时机停下服务 */
    private val commandLock = Mutex()

    /**
     * 同步拉起前台通知后，在后台串行执行自启命令；命令执行中的任意异常只记日志，
     * 最终用 stopSelfResult(startId) 判断本次唤起是否仍是最新一次，是则停止服务。
     */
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
            // Android 14 起前台服务必须声明类型，这里按 specialUse 上报
            if (SDK >= A14) startForeground(
                NOTIFY_ID, notify, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            ) else startForeground(NOTIFY_ID, notify)
        } catch (@SuppressLint("NewApi") _: ForegroundServiceStartNotAllowedException) {
            // 后台启动限制或用户禁止自启时，提示并结束本次唤起
            showToast(getString(R.string.service_auto_start_controller_not_allow_tips))
            stopSelf(startId)
            return START_NOT_STICKY
        } catch (_: Exception) {
            // 通知构建或前台化失败（如缺少权限、厂商限制），不能继续执行 root 命令
            showToast("AutoStartControllerService cannot be started!")
            stopSelf(startId)
            return START_NOT_STICKY
        }

        serviceScope.launch {
            try {
                commandLock.withLock { runAutoStartCommands() }
            } catch (e: CancellationException) {
                // 服务销毁导致的取消正常向上传播，不当作失败处理
                throw e
            } catch (e: Exception) {
                // 后台任务异常不得逃逸到未捕获异常处理器，记录日志后照常收尾
                LogUtils.e("AutoStartControllerService", "runAutoStartCommands", "$e", true)
            } finally {
                //只有这是最近一次唤起时才会真正停止；停止时前台通知随之移除
                runCatching { stopSelfResult(startId) }
            }
        }
        return START_NOT_STICKY
    }

    /**
     * 按偏好拼装并一次性执行自启命令：
     * - FPS 自启开启且记录了有效帧率时恢复刷新率；
     * - 磁贴自启开启时恢复触控采样率、高亮度模式、全局 DC 模式；
     * 无命令时不执行 shell。触控采样率档位解析失败时回落到 240。
     */
    private fun runAutoStartCommands() {
        val command = ArrayList<String>()
        //FPS自启
        if (getBoolean(SettingsPrefs, keyFpsAutoStart, false)) {
            val fpsCur = getInt(SettingsPrefs, keyFpsCur, -1)
            // -1 表示没有记录过有效帧率，跳过
            if (fpsCur != -1) command.add(CommandUtils.setRefreshRate + fpsCur)
        }
        //磁贴自启
        if (getBoolean(SettingsPrefs, keyTileAutoStart, false)) {
            //触控采样率相关
            if (getBoolean(SettingsPrefs, keyTouchSamplingRate, false)) {
                val level = getString(SettingsPrefs, keyTouchSamplingRateLevel, "240")
                // 档位是十进制字符串，写入节点前需转成十六进制；脏数据时回落 240
                val int16 = (level.toIntOrNull() ?: 240).toHexString()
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

    /** 取消协程作用域，终止未完成的后台命令任务，然后走父类销毁流程 */
    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    /** 本服务只由 startForegroundService 触发，不提供绑定，返回 null */
    override fun onBind(intent: Intent?): IBinder? {
        return null
    }
}