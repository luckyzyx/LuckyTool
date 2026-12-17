@file:Suppress("MemberVisibilityCanBePrivate", "unused")

package com.luckyzyx.luckytool.utils

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import com.highcapable.betterandroid.ui.component.notification.factory.notificationManager
import com.luckyzyx.luckytool.R

/**
 * 应用自身通知工具：集中管理默认通知渠道、通知权限检查/申请，以及通知的发送与移除。
 * 只操作本应用的通知，不涉及宿主进程。
 */
object NotifyUtils {
    /** Android 13 起发送通知所需的运行时权限名 */
    private const val POST_NOTIFICATIONS = "android.permission.POST_NOTIFICATIONS"

    /** 默认通知渠道 ID，创建渠道与构造演示通知共用 */
    const val DEFAULT_NOTICE_ID = "default"
    /** 默认通知渠道的显示名称 */
    const val DEFAULT_NOTICE_NAME = "默认通知"
    /** 默认通知渠道的重要性等级，取系统默认的提示级别 */
    const val DEFAULT_NOTICE_IMPORTANCE = NotificationManager.IMPORTANCE_DEFAULT

    /**
     * 构造一条使用默认渠道的演示通知，用于自检通知渠道与权限链路。
     * @param context Context
     * @return Notification
     */
    @SuppressLint("ReplaceWithNotificationComponent")
    fun getDemoNotification(context: Context): Notification {
        return NotificationCompat.Builder(context, DEFAULT_NOTICE_ID)
            .setSmallIcon(R.drawable.ic_baseline_info_24)
            .setContentTitle("标题")
            .setContentText("内容")
            .setStyle(NotificationCompat.BigTextStyle().bigText(""))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
    }

    /**
     * 只检查 POST_NOTIFICATIONS 运行时权限是否已授予。
     * Android 13 以下没有该运行时权限，判断通知总开关应改用 areNotificationsEnabled()。
     * @param context Context
     * @return Boolean
     */
    fun checkPermission(context: Context): Boolean {
        return ActivityCompat.checkSelfPermission(
            context, POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }

    /**
     * 向系统提交通知，相同 [notifyId] 会覆盖旧通知。
     * 调用前需确保通知权限与对应渠道已就绪。
     * @param context Context
     * @param notifyId Int 通知ID
     * @param notification Notification 通知
     */
    @SuppressLint("MissingPermission")
    fun sendNotification(context: Context, notifyId: Int, notification: Notification) {
        context.notificationManager.notify(notifyId, notification)
    }

    /**
     * 按通知 ID 撤销已发送的通知。
     * @param context Context
     * @param notifyId Int 通知ID
     */
    fun clearNotification(context: Context, notifyId: Int) {
        context.notificationManager.cancel(notifyId)
    }

    /**
     * 创建或更新通知渠道；渠道已存在时以系统保留的用户设置为准。
     * @param context Context
     * @param channel NotificationChannel Channel
     */
    fun createChannel(context: Context, channel: NotificationChannelCompat) {
        context.notificationManager.createNotificationChannel(channel)
    }

    /**
     * 按渠道 ID 删除通知渠道，渠道内已有通知会一并移除。
     * @param context Context
     * @param channelId String 渠道ID
     */
    fun deleteChannel(context: Context, channelId: String) {
        context.notificationManager.deleteNotificationChannel(channelId)
    }

    /**
     * 在用户操作入口检查并引导通知权限。
     * Android 13+ 仅在权限已授予时继续判断：系统不再弹申请框（未请求过或已被永久拒绝）则跳系统通知设置，
     * 仍可询问则发起运行时权限申请；权限未授予时本方法不处理。Android 12 及以下在通知关闭时跳系统设置。
     * @param activity Activity
     */
    fun requestPermission(activity: Activity) {
        if (Build.VERSION.SDK_INT >= 33) {
            if (checkPermission(activity)) {
                // 为 false 表示系统不会再展示申请弹窗（未请求过或已被永久拒绝），只能引导去设置页
                if (!ActivityCompat.shouldShowRequestPermissionRationale(
                        activity, POST_NOTIFICATIONS
                    )
                ) enableNotification(activity)
                // 仍可解释时重新发起运行时权限申请
                else ActivityCompat.requestPermissions(activity, arrayOf(POST_NOTIFICATIONS), 100)
            }
        } else {
            val enabled = activity.notificationManager.areNotificationsEnabled()
            // 低版本没有通知运行时权限，只能在通知总开关被关闭时引导去系统设置
            if (!enabled) enableNotification(activity)
        }
    }

    /**
     * 打开本应用的通知设置页；部分 ROM 不识别通知设置 Action 或缺少所需 extra 时抛异常，
     * 此时回退到应用详情页，用户仍可从详情页进入通知开关。
     * @param context Context
     */
    private fun enableNotification(context: Context) {
        try {
            val intent = Intent()
            intent.action = Settings.ACTION_APP_NOTIFICATION_SETTINGS
            intent.putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            intent.putExtra(Settings.EXTRA_CHANNEL_ID, context.applicationInfo.uid)
            intent.putExtra("app_package", context.packageName)
            intent.putExtra("app_uid", context.applicationInfo.uid)
            context.startActivity(intent)
        } catch (e: Exception) {
            e.printStackTrace()
            // 首选的通知设置入口不可用时回退到应用详情页，避免直接崩在当前页面
            val intent = Intent()
            intent.action = Settings.ACTION_APPLICATION_DETAILS_SETTINGS
            intent.data = Uri.fromParts("package", context.packageName, null)
            context.startActivity(intent)
        }
    }
}