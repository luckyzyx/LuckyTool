package com.luckyzyx.luckytool.hook.scopes.systemui

import android.util.ArraySet
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.VariousClass
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.getOSVersionCode

/**
 * 移除小窗快捷回复的宿主白名单限制。
 * 运行在 systemui 进程，按系统版本选择实现：
 * OS34 及以上拦截 HeadsUpToZoomUtils 中以 isZoom 开头的方法并恒返回 true，放行全部应用；
 * OS34 以下拦截 showSmallWindowReply，按用户配置的包名名单决定是否允许显示。
 */
object RemoveSmallWindowReplyWhitelist : YukiBaseHooker() {
    /** 按系统版本加载对应的小窗回复白名单处理 hooker。 */
    override fun onHook() {
        val osCode = getOSVersionCode
        if (osCode >= 34) loadHooker(SmallWindowReplyWhitelist)
        else loadHooker(SmallWindowReplyWhitelistV14)
    }

    /**
     * OS34 及以上：放行所有应用的小窗快捷回复。
     * 拦截 HeadsUpToZoomUtils 中以 isZoom 开头的方法并恒返回 true；方法名随版本带不同后缀，故用前缀匹配。
     */
    object SmallWindowReplyWhitelist : YukiBaseHooker() {
        /** 拦截小窗回复可用性判断，恒返回 true 放行。 */
        override fun onHook() {
            //Source HeadsUpToZoomUtils
            "com.android.systemui.util.HeadsUpToZoomUtils".toClass().resolve().apply {
                firstMethod { name { it.startsWith("isZoom") } }.intercept { true }
            }
        }
    }

    /**
     * OS34 以下：按用户配置的包名名单控制小窗快捷回复的显示。
     * 拦截 showSmallWindowReply，在进入前读取首个参数的包名：
     * 名单为空时保持宿主原行为；名单非空时名单内的包名不允许小窗回复，其余放行。
     */
    object SmallWindowReplyWhitelistV14 : YukiBaseHooker() {
        /** 安装显示拦截，并在运行期通过 dataChannel 同步配置名单。 */
        override fun onHook() {
            // 名单来自模块配置，dataChannel 用于在设置变更后热更新
            var set: Set<String> =
                preferences(ModulePrefs).getStringSet("set_small_window_reply_blacklist_list", ArraySet())
            dataChannel.wait<Set<String>>("set_small_window_reply_blacklist_list") { set = it }

            //Source BaseNotificationContentInflater / NotificationListenerExtImpl
            VariousClass(
                "com.oplusos.systemui.notification.base.BaseNotificationContentInflater", //C13
                "com.oplus.systemui.statusbar.NotificationListenerExtImpl" //C14
            ).toClass().resolve().apply {
                firstMethod { name = "showSmallWindowReply" }.hook {
                    before {
                        // 未配置名单时不干预宿主默认逻辑
                        if (set.isEmpty()) return@before
                        val packName = firstArg().get<String>() ?: ""
                        // 名单内的包名禁止小窗回复
                        result = set.contains(packName).not()
                    }
                }
            }
        }
    }
}