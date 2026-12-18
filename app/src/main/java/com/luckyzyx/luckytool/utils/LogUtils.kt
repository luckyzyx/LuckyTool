package com.luckyzyx.luckytool.utils

import android.util.Log
import com.luckyzyx.luckytool.BuildConfig

/** 轻量日志封装：统一使用 [globalTag] 输出，并支持按调用点或全局开关关闭。 */
@Suppress("MemberVisibilityCanBePrivate")
object LogUtils {
    /** 所有日志共用的 Logcat tag */
    const val globalTag = "LuckyTool"
    /** 全局日志开关，Debug 构建默认开启 */
    var enable = BuildConfig.DEBUG

    /** 输出 Debug 日志；未显式传 [send] 时跟随 [enable]。 */
    fun d(tag: String, method: String, msg: String, send: Boolean = enable) {
        if (send) Log.d(globalTag, "$tag: $method -> $msg")
    }

    /** 输出 Error 日志；未显式传 [send] 时跟随 [enable]。 */
    fun e(tag: String, method: String, msg: String, send: Boolean = enable) {
        if (send) Log.e(globalTag, "$tag: $method -> $msg")
    }

    /** 输出 Info 日志；未显式传 [send] 时跟随 [enable]。 */
    fun i(tag: String, method: String, msg: String, send: Boolean = enable) {
        if (send) Log.i(globalTag, "$tag: $method -> $msg")
    }

    /** 输出 Verbose 日志；未显式传 [send] 时跟随 [enable]。 */
    fun v(tag: String, method: String, msg: String, send: Boolean = enable) {
        if (send) Log.v(globalTag, "$tag: $method -> $msg")
    }

    /** 输出 Warn 日志；未显式传 [send] 时跟随 [enable]。 */
    fun w(tag: String, method: String, msg: String, send: Boolean = enable) {
        if (send) Log.w(globalTag, "$tag: $method -> $msg")
    }
}