package com.luckyzyx.luckytool.hook.scopes.android

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.utils.A12
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.SDK
import com.luckyzyx.luckytool.utils.getOSVersionCode

/**
 * 伪装系统 Root 状态：开关开启后让 Heimdall 的 Root 检测入口固定返回未 Root，
 * 避免需要隐藏 Root 的应用因系统检测结果被限制。仅在 Android 12 及以上生效。
 */
object ReplaceSystemRootStateDetection : YukiBaseHooker() {
    /** 读取开关并按系统版本安装 HeimdallService、RootService、RootDetector 的链式拦截 */
    override fun onHook() {
        val osCode = getOSVersionCode
        val isEnable = preferences(ModulePrefs).getBoolean("replace_system_root_state_detection", false)
        if (SDK < A12 || !isEnable) return

        //Source HeimdallService
        // C15 之后才使用 HeimdallService，旧版本没有这个类
        if (osCode > 26) "com.android.server.oplus.heimdall.HeimdallService".toClass().resolve().apply {
            firstMethod { name = "isRootEnable" }.intercept { false }
        }

        //Source RootService
        "com.android.server.oplus.heimdall.service.RootService".toClass().resolve().apply {
            firstMethod { name = "isRoot" }.intercept { false }
        }

        //Source RootDetector
        "com.android.server.oplus.heimdall.root.RootDetector".toClass().resolve().apply {
            firstMethod { name = "checkDeviceRootStatus" }.intercept { null }
        }
    }
}