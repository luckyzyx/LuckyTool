package com.luckyzyx.luckytool.hook.scopes.systemui

import android.content.Context
import android.provider.Settings
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.VariousClass
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.hook.utils.SettingsUtils

/**
 * 强制启用熄屏音乐播放支持，运行在 SystemUI 进程。
 * 在宿主重置 AOD 媒体配置后，把 Settings.Secure 的 aod_media_support 写为 1，
 * 并调用统计工具同步状态；可选类或方法缺失时只记日志跳过，不影响宿主初始化。
 */
object ForceEnableScreenOffMusicSupport : YukiBaseHooker() {

    /** 拦截宿主的 AOD 媒体配置入口，在初始化/重置结束后强制打开支持。 */
    override fun onHook() {
        // 统计工具类随版本换了包名与类名，任一命中即可
        val statisticUtil = VariousClass(
            "com.oplusos.systemui.notification.util.NotificationStatisticUtil",  //C13
            "com.oplus.systemui.aod.mediapanel.util.AodMediaStatisticUtil"  //C14
        )
        // 在主流程解析统计工具方法，运行期回调只使用这个句柄；缺失时跳过同步并不影响主流程
        val setAodMediaSupport = runCatching {
            statisticUtil.toClass().resolve().firstMethodOrNull {
                name = "setAodMediaSupport"
                parameterCount = 1
            }
        }.getOrNull()
        if (setAodMediaSupport == null) {
            YLog.debug("ForceEnableScreenOffMusicSupport -> 未找到 setAodMediaSupport，跳过统计同步")
        }

        //Source OplusBlackScreenGestureControllExImpl
        VariousClass(
            "com.oplus.systemui.keyguard.OplusBlackScreenGestureControllExImpl", //C13
            "com.oplus.systemui.keyguard.gesture.OplusBlackScreenGestureControllExImpl" //C14
        ).toClass().resolve().apply {
            // 新版本提供 resetAodMediaSupportConfig，旧版本只有 init，两者任一都能触发配置重置
            val target = firstMethodOrNull { name = "resetAodMediaSupportConfig" }
                ?: firstMethodOrNull { name = "init" }
            if (target == null) {
                YLog.debug("ForceEnableScreenOffMusicSupport -> 未找到 resetAodMediaSupportConfig/init，跳过")
                return@apply
            }
            target.hook {
                after {
                    val context = firstFieldOrNull { name = "mContext" }?.of(instance)
                        ?.get<Context>() ?: run {
                        YLog.debug("ForceEnableScreenOffMusicSupport -> 未找到 mContext，跳过")
                        return@after
                    }
                    // 直接写入安全设置，宿主下次读取配置时即视为已开启熄屏音乐支持
                    SettingsUtils.putIntForUser(
                        classOf<Settings.Secure>(), context.contentResolver,
                        "aod_media_support", 1, 0
                    )
                    setAodMediaSupport?.invoke(true)
                }
            }
        }
    }
}