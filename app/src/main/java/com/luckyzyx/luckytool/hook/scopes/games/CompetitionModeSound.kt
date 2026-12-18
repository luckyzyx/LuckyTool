package com.luckyzyx.luckytool.hook.scopes.games

import android.content.Context
import android.media.AudioManager
import android.media.SoundPool
import android.util.SparseIntArray
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.hookAll
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import org.luckypray.dexkit.DexKitBridge

/**
 * 移除游戏助手竞技模式提示音，运行在 com.coloros.gamespaceui 进程。
 * 通过 SoundPool 播放的音效由 SoundPoolPlayManager 缓存，拦截其单 int 参数播放方法，
 * 音效 id 为 9（竞技模式音效）时跳过播放。
 * @param dexKitBridge 宿主 APK 的 DexKit 桥，仅在 [onHook] 内有效
 */
class CompetitionModeSound(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

    /** 对应模块偏好键 `remove_competition_mode_sound`，标识是否移除竞技模式提示音 */
    val key = "remove_competition_mode_sound"

    /** 按字段结构定位 SoundPoolPlayManager，拦截单 int 参数的播放方法，id 为 9 时跳过播放。 */
    override fun onHook() {
        //Source SoundPoolPlayManager -> competition_mode_sound
        dexKitBridge.findClass {
            matcher {
                fields {
                addForType(classOf<Context>())
                    addForType(classOf<Boolean>())
                    addForType(classOf<SoundPool>())
                    addForType(classOf<AudioManager>())
                    addForType(classOf<SparseIntArray>())
                }
                methods {
                    add {
                        paramCount(0)
                        returnType(Void.TYPE)
                    }
                    add {
                        paramTypes(classOf<Int>())
                        returnType(Void.TYPE)
                    }
                }
            }
        }.checkDataList("CompetitionModeSound").singleOrNull()?.let { classData ->
            classData.name.toClass().resolve().apply {
                method { parameters(Int::class) }.hookAll {
                    before {
                        //音效 id 9 为竞技模式提示音：置空返回值跳过原播放逻辑
                        if ((firstArg().get<Int>() ?: 0) == 9) result = null
                    }
                }
            }
        }
    }
}