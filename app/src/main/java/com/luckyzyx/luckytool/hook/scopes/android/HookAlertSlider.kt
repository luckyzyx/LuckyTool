package com.luckyzyx.luckytool.hook.scopes.android

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog

/**
 * 屏蔽三段式警报滑块的音频策略处理。
 * 运行在 system_server 的音频服务中：宿主在滑块拨动时调用的 setUp / setMiddle / setDown
 * 被拦截并跳过原实现，仅记录调用日志，滑块不再触发对应音频策略切换。
 */
object HookAlertSlider : YukiBaseHooker() {

    /** 拦截警报滑块的三个档位设置入口，记录调用并跳过原实现。 */
    override fun onHook() {
        //Source AlertSliderAudioPolicy
        "com.android.server.audio.AlertSliderAudioPolicy".toClass().resolve().apply {
            firstMethod { name = "setUp" }.hook {
                before {
                    YLog.debug("${method.name} is call")
                    //置空返回值即跳过原方法（原方法无返回值）
                    result = null
                }
            }
            firstMethod { name = "setMiddle" }.hook {
                before {
                    YLog.debug("${method.name} is call")
                    result = null
                }
            }
            firstMethod { name = "setDown" }.hook {
                before {
                    YLog.debug("${method.name} is call")
                    result = null
                }
            }
        }
    }
}