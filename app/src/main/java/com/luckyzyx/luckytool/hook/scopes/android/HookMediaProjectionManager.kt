package com.luckyzyx.luckytool.hook.scopes.android

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.utils.ModulePrefs

/**
 * 允许第三方应用录音时捕获呼叫音频。
 * 运行在 system_server 的媒体投影服务中：开关开启时把 com.oplus.audiomonitor 判定为 Oplus 应用，
 * 使其走宿主允许录音的路径；开关关闭或宿主没有该扩展类时不拦截。
 */
object HookMediaProjectionManager : YukiBaseHooker() {

    /** 读取开关并拦截应用的 Oplus 判定，命中录音监听应用包名时返回 true。 */
    override fun onHook() {
        val isEnable =
            preferences(ModulePrefs).getBoolean("enable_record_calls_on_third_party_apps", false)

        //Source MediaProjectionManagerServiceExtImpl
        //该扩展类只存在于部分 ColorOS 版本，缺失时直接跳过对应能力
        "android.media.projection.MediaProjectionManagerServiceExtImpl".toClassOrNull()?.resolve()?.apply {
            firstMethod { name = "isOplusApp";parameterCount = 1 }.hook {
                after {
                    if (!isEnable) return@after
                    val packageName = firstArg().get<String>() ?: ""
                    //只放行 Oplus 录音监听应用，其它包保持宿主原判定
                    if (packageName == "com.oplus.audiomonitor") result = true
                }
            }
        }
    }
}