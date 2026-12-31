package com.luckyzyx.luckytool.hook.scopes.android

import android.media.AudioAttributes
import android.media.AudioManager
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker

/**
 * 忽略常规音频焦点请求。
 * 运行在 system_server 的音频焦点服务中：除语音通信外，其它用途的音频焦点请求一律直接授予，
 * 避免多个应用争抢焦点时互相打断；语音通信保持原实现，保证通话优先级不被破坏。
 */
object DisableAudioFocus : YukiBaseHooker() {

    /** 拦截音频焦点请求入口，非语音通信用途直接返回授予成功。 */
    override fun onHook() {
        //Source MediaFocusControl
        "com.android.server.audio.MediaFocusControl".toClass().resolve().apply {
            firstMethod {
                name = "requestAudioFocus"
                returnType = Int::class
                //AudioAttributes 所在参数下标本不确定（ColorOS 17 起首参变为调用方 uid），按参数类型定位目标重载
                parameters { it.contains(AudioAttributes::class.java) }
            }.hook {
                before {
                    //按参数类型取 AudioAttributes，不假定下标本，避免把首参的 uid 误当成 AudioAttributes
                    val audioAttributes = args.firstOrNull { it is AudioAttributes } as? AudioAttributes
                        ?: return@before
                    //仅对语音通信用途之外的请求直接授予焦点，语音通信仍走原实现
                    if (audioAttributes.usage != AudioAttributes.USAGE_VOICE_COMMUNICATION) {
                        result = AudioManager.AUDIOFOCUS_REQUEST_GRANTED
                    }
                }
            }
        }
    }
}