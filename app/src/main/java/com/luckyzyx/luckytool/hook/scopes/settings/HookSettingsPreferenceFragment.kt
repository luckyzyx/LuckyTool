package com.luckyzyx.luckytool.hook.scopes.settings

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.utils.ModulePrefs

/**
 * 开启应用专属媒体音量后保留相关设置项，运行在设置进程。
 * 宿主会在设置页删除 voice_mode_category 分类；开启开关时拦截 removePreference 并返回 true，
 * 阻止宿主删除该分类，未开启时保持原行为。
 */
object HookSettingsPreferenceFragment : YukiBaseHooker() {
    /** 安装 hook：读取应用专属媒体音量开关，并在 removePreference 中决定是否拦截删除 */
    override fun onHook() {
        // 用户是否启用应用专属媒体音量；onHook 时读取一次
        val specificMediaVolume =
            preferences(ModulePrefs).getBoolean("enable_app_specific_media_volume", false)

        //Source SettingsPreferenceFragment
        "com.android.settings.SettingsPreferenceFragment".toClass().resolve().apply {
            firstMethod {
                name = "removePreference"
                parameters(String::class)
            }.hook {
                before {
                    when (firstArg().get<String>() ?: "") {
                        // 命中该分类时直接返回 true，跳过宿主的删除逻辑
                        "voice_mode_category" -> if (specificMediaVolume) result = true
                    }
                }
            }
        }
    }
}