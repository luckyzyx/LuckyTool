package com.luckyzyx.luckytool.hook.scopes.launcher

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.ModulePrefs

/**
 * 桌面抽屉应用名单行显示：拦截 `FeatureFlags.getDebugFlag`，当读取的开关键是
 * `ENABLE_TWOLINE_ALLAPPS` 且模块开启双行名称时，把默认值参数改为 true。运行在桌面宿主进程。
 */
object HookLauncherFeatureFlags : YukiBaseHooker() {
    /** 读取双行名称开关并拦截 getDebugFlag，按开关键名改写默认值参数 */
    override fun onHook() {
        val twoLine = preferences(ModulePrefs).getBoolean("enable_drawer_layout_double_line_names", false)

        //Source FeatureFlags
        "com.android.launcher3.config.FeatureFlags".toClass().resolve().apply {
            firstMethod {
                name = "getDebugFlag"
                parameterCount = 3
            }.hook {
                before {
                    // 参数依次为：开关键名、默认值、描述；只改 ENABLE_TWOLINE_ALLAPPS 的默认值
                    runCatching {
                        val key = firstArg().get<String>() ?: ""
//                    val defValue = arg(1).get<Boolean>() ?: false
//                    val description = lastArg().get<String>() ?: ""
                        when (key) {
                            "ENABLE_TWOLINE_ALLAPPS" -> if (twoLine) arg(1).set(true)
                        }
                    }.onFailure { YLog.debug("HookLauncherFeatureFlags -> getDebugFlag 处理失败", it) }
                }
            }
        }
    }
}