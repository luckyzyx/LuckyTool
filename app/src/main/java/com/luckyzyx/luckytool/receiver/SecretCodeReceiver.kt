package com.luckyzyx.luckytool.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.ui.activity.MainActivity

/**
 * 暗码广播接收器：监听系统广播 android.provider.Telephony.SECRET_CODE，
 * 当拨号盘输入模块预设暗码时启动 MainActivity；action 不匹配、缺少 data 或暗码不符时直接忽略。
 */
@Suppress("PrivatePropertyName")
class SecretCodeReceiver : BroadcastReceiver() {
    /** 系统暗码广播的 action 名称 */
    private val SECRET_CODE_ACTION = "android.provider.Telephony.SECRET_CODE"

    /**
     * 处理暗码广播：核对 action 与 data.host 中的暗码，命中预设值时以 NEW_TASK、
     * MULTIPLE_TASK 标志启动主页面。处理过程包在 runCatching 内，避免异常逃逸导致模块进程崩溃。
     */
    override fun onReceive(context: Context?, intent: Intent?) {
        runCatching {
            // 系统可能传入空 Context 或 Intent，先安全返回
            if (context == null || intent == null) return
            if (intent.action == SECRET_CODE_ACTION) {
                // 暗码编码在 data 的 host 部分，缺失时不做处理
                val code = intent.data?.host ?: return
                if (code == "582598665") Intent().apply {
                    setClass(context, classOf<MainActivity>())
                    // 从广播上下文启动 Activity 必须带 NEW_TASK，MULTIPLE_TASK 保证重复输入暗码仍会新建页面
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    addFlags(Intent.FLAG_ACTIVITY_MULTIPLE_TASK)
                    context.startActivity(this)
                }
            }
        }.onFailure {
            YLog.error("SecretCodeReceiver 处理暗码广播失败", it)
        }
    }
}