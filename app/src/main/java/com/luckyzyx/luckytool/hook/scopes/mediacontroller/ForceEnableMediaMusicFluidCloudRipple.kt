package com.luckyzyx.luckytool.hook.scopes.mediacontroller

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hookAll
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.utils.ModulePrefs
import org.json.JSONObject

/**
 * 强制开启媒体控制中心的音乐流体云动效。
 * 在媒体控制相关进程加载：监听功能开关，拦截 SeedlingTool 中以 update 开头、Data 结尾的方法，
 * 在数据写入前把 JSON 中的 staticVoicePrintShow 置为 false（仅当原值不为 false 时改写）。
 */
object ForceEnableMediaMusicFluidCloudRipple : YukiBaseHooker() {
    /** 读取开关并注册 SeedlingTool 数据更新 hook，同时监听开关的运行时变更。 */
    override fun onHook() {
        // 开关初始值来自本机配置，后续通过 dataChannel 接收模块侧推送的变更
        var isEnable =
            preferences(ModulePrefs).getBoolean("force_enable_media_music_fluid_cloud_ripple", false)
        dataChannel.wait<Boolean>("force_enable_media_music_fluid_cloud_ripple") { isEnable = it }

        //Source SeedlingTool
        "com.oplus.pantanal.seedling.util.SeedlingTool".toClass().resolve().apply {
            method {
                name { it.startsWith("update") && it.endsWith("Data") }
            }.hookAll {
                before {
                    if (!isEnable) return@before
                    val json = arg(1).get() ?: return@before
                    // staticVoicePrintShow 为 true 时才关闭，避免无谓写回 JSON
                    if (json is JSONObject) {
                        val staticVoicePrintShow = json.optBoolean("staticVoicePrintShow", true)
                        if (staticVoicePrintShow) {
                            json.put("staticVoicePrintShow", false)
                        }
                    }
                }
            }
        }
    }
}