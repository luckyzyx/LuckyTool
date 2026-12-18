package com.luckyzyx.luckytool.data

import java.io.Serializable

/**
 * VoIP 录音白名单条目：记录允许录音的应用包名、显示名称及可选专属通话 Activity 类名，
 * 供音频监听进程的 VoIP 录音白名单 hook 组装应用列表与通话 Activity 映射。
 */
data class VoipRecorder(
    /** 应用包名，写入宿主白名单列表 */
    val packName: String,
    /** 应用显示名称，用于替换录音文件名中的未知应用占位文案 */
    val appName: String,
    /** 专属通话 Activity 类名；为空表示该应用没有需要补入白名单的通话页 */
    val activity: String = ""
) : Serializable