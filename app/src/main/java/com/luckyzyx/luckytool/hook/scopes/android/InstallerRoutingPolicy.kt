package com.luckyzyx.luckytool.hook.scopes.android

import android.content.Intent
import android.content.IntentFilter

/** 只匹配本地 APK 的安装入口，不处理卸载、安装会话或其他文件类型。 */
internal object InstallerRoutingPolicy {
    /** 控制第三方安装器接管开关的偏好键，由安装器路由 hooker 读取 */
    const val PREFERENCE_KEY = "allow_third_party_installer"

    /** 本地 APK 的标准 MIME 类型，用于判断 Intent / IntentFilter 是否指向 APK 安装 */
    const val APK_MIME_TYPE = "application/vnd.android.package-archive"

    /** 显式安装入口 action，部分安装器只发送这个 action 而不带 ACTION_VIEW */
    private const val ACTION_INSTALL_PACKAGE = "android.intent.action.INSTALL_PACKAGE"

    /**
     * 判断一个安装请求 Intent 是否指向本地 APK。
     * 要求 data 使用 content/file 协议且没有 selector；ACTION_VIEW 必须显式声明 APK MIME，
     * INSTALL_PACKAGE 允许 MIME 为空或为 APK MIME。返回 true 表示可交给第三方安装器处理。
     */
    fun matches(intent: Intent?): Boolean {
        // selector 会改变实际处理方，卸载/安装会话等其他请求也可能带 file 数据，这里只放行明确的本地安装请求
        if (intent == null || intent.selector != null) return false
        if (intent.data?.scheme !in setOf("content", "file")) return false
        return when (intent.action) {
            Intent.ACTION_VIEW -> intent.type == APK_MIME_TYPE
            // INSTALL_PACKAGE 允许不带 MIME，但带了就必须是 APK 类型
            ACTION_INSTALL_PACKAGE -> intent.type == null || intent.type == APK_MIME_TYPE
            else -> false
        }
    }

    /**
     * 判断查询到的 IntentFilter 是否属于本地 APK 安装入口。
     * 只接受声明了 ACTION_VIEW 或 INSTALL_PACKAGE 且明确包含 APK MIME 的过滤器；
     * 通配 MIME 不能代表用户正在选择 APK 安装器，因此不匹配。
     */
    fun matches(filter: IntentFilter?): Boolean {
        if (filter == null) return false
        if (!filter.hasAction(Intent.ACTION_VIEW) && !filter.hasAction(ACTION_INSTALL_PACKAGE)) return false
        // 通配类型不能代表用户正在选择 APK 安装器。
        return (0 until filter.countDataTypes()).any { filter.getDataType(it) == APK_MIME_TYPE }
    }
}