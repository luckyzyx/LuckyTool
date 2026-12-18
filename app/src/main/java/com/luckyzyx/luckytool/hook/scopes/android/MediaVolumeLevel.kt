package com.luckyzyx.luckytool.hook.scopes.android

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.A13
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.SDK

/**
 * 自定义媒体音量档位：系统重置音量后，可把媒体流的最大档位替换为配置值，
 * 并可把所有流的最小档位从 1 降到 0。运行在 system_server 的音频服务进程。
 */
object MediaVolumeLevel : YukiBaseHooker() {
    /** 读取配置并安装 AudioServiceExtImpl.resetSystemVolume 的后置拦截 */
    override fun onHook() {
        val mediaVolumeLevel = preferences(ModulePrefs).getInt("media_volume_level", 0)
        val minVolumeZero = preferences(ModulePrefs).getBoolean("minimum_volume_level_can_be_zero", false)

        //Source AudioServiceExtImpl
        "com.android.server.audio.AudioServiceExtImpl".toClass().resolve().apply {
            firstMethod { name = "resetSystemVolume" }.hook {
                after {
                    // 自定义最大档位为 0 时表示不覆盖宿主默认值
                    if (mediaVolumeLevel != 0) {
                        // Android 13 起字段名改为 mMaxStreamVolume，旧版本为 MAX_STREAM_VOLUME
                        val maxField = if (SDK >= A13) "mMaxStreamVolume" else "MAX_STREAM_VOLUME"
                        val maxArray = firstFieldOrNull { name = maxField }?.of(instance)?.get<IntArray>()
                        if (maxArray == null) {
                            YLog.error("MediaVolumeLevel $maxField missing")
                        } else if (maxArray.size > 3) {
                            // 3 是 STREAM_MUSIC 的下标，其余流保持宿主默认上限
                            maxArray[3] = mediaVolumeLevel
                        }
                    }

                    if (minVolumeZero) {
                        val minField = if (SDK >= A13) "mMinStreamVolume" else "MIN_STREAM_VOLUME"
                        val minArray = firstFieldOrNull { name = minField }?.of(instance)?.get<IntArray>()
                        if (minArray == null) {
                            YLog.error("MediaVolumeLevel $minField missing")
                        } else {
                            // 只把原本允许非零最小值的流降到 0，原本为 0 的流保持不变
                            minArray.forEachIndexed { index, i ->
                                if (i > 0) minArray[index] = 0
                            }
                        }
                    }
                }
            }
        }
    }
}