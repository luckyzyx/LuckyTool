package com.luckyzyx.luckytool.hook.hookers

import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.luckyzyx.luckytool.hook.scopes.systemui.CustomMusicFluidCloudWhitelist
import com.luckyzyx.luckytool.hook.scopes.systemui.DisableMediaMusicFluidCloudBlacklist
import com.luckyzyx.luckytool.hook.scopes.systemui.NotificationIconPack
import com.luckyzyx.luckytool.hook.scopes.systemui.ShowMediaCardInNotificationPanel
import com.luckyzyx.luckytool.hook.scopes.systemui.StatusBarIconOrder
import com.luckyzyx.luckytool.hook.statusbar.StatusBarBattery
import com.luckyzyx.luckytool.hook.statusbar.StatusBarClock
import com.luckyzyx.luckytool.hook.statusbar.StatusBarControlCenter
import com.luckyzyx.luckytool.hook.statusbar.StatusBarIcon
import com.luckyzyx.luckytool.hook.statusbar.StatusBarLayout
import com.luckyzyx.luckytool.hook.statusbar.StatusBarNetWorkSpeed
import com.luckyzyx.luckytool.hook.statusbar.StatusBarNotifiyLimit
import com.luckyzyx.luckytool.hook.statusbar.StatusBarNotify
import com.luckyzyx.luckytool.hook.statusbar.StatusBarSilder
import com.luckyzyx.luckytool.hook.statusbar.StatusBarTile
import com.luckyzyx.luckytool.hook.statusbar.StatusBarUI
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.getOSVersionCode
import org.luckypray.dexkit.DexKitBridge

/**
 * 状态栏总入口：在 SystemUI 进程内统一加载状态栏各分组 hooker，并向需要 DexKit 定位的 hooker 传递桥。
 * @property dexKitBridge 由 HookSystemUI 创建并传入的 DexKit 桥，只在 onHook 内转交
 */
class HookSystemUIStatusBar(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {
    /** 读取系统版本与模块开关，逐项加载状态栏、控制中心、通知与图标相关 hooker。 */
    override fun onHook() {
        val osCode = getOSVersionCode

        //状态栏
        loadHooker(StatusBarUI)

        //状态栏时钟
        loadHooker(StatusBarClock())

        //状态栏网速
        loadHooker(StatusBarNetWorkSpeed)

        //状态栏通知
        loadHooker(StatusBarNotify)

        //状态栏通知限制
        loadHooker(StatusBarNotifiyLimit)

        //状态栏图标
        loadHooker(StatusBarIcon)

        //状态栏图标位置排序（始终加载：运行期由 dataChannel 推送新顺序）
        loadHooker(StatusBarIconOrder)

        //通知行内图标跟随桌面图标包（始终加载：运行期由 dataChannel 推送开关）
        loadHooker(NotificationIconPack)

        //状态栏控制中心
        loadHooker(StatusBarControlCenter)

        //状态栏磁贴
        loadHooker(StatusBarTile(dexKitBridge))

        //状态栏滑动条
        loadHooker(StatusBarSilder)

        //状态栏布局
        loadHooker(StatusBarLayout)

        //状态栏电池
        loadHooker(StatusBarBattery)

        //自定义音乐流体云白名单
        if (osCode >= 33) {
            if (preferences(ModulePrefs).getBoolean("custom_music_fluid_cloud_whitelist", false)) {
                loadHooker(CustomMusicFluidCloudWhitelist)
            }
            if (preferences(ModulePrefs).getBoolean("disable_media_music_fluid_cloud_blacklist", false)) {
                if (osCode >= 35) loadHooker(DisableMediaMusicFluidCloudBlacklist)
            }
            //通知面板显示音乐卡片（仅在 ColorOS 17 上测试）
            if (preferences(ModulePrefs).getBoolean("show_media_card_in_notification_panel", false)) {
                if (osCode >= 40) loadHooker(ShowMediaCardInNotificationPanel)
            }
        }


        //Source OplusToggleSliderView
//        "com.oplus.systemui.qs.widget.OplusToggleSliderView".toClass().apply {
//            method { name = "onShapeChanged" }.hook {
//                after {
//                    val type = firstArg().get<Int>() ?: 0
//                    val mSlider = field { name = "mSlider" }.get(instance).any() ?: return@after
//                    val mThumbColorStateList = mSlider.current().field {
//                        name = "mThumbColorStateList"
//                    }.cast<ColorStateList>() ?: return@after
//                    val newColorStateList = mThumbColorStateList.withAlpha(50)
//                    mSlider.current().method { name = "setThumbColor" }.call(newColorStateList)
//                }
//            }
//        }

        //res/layout/bubble_expanded_view.xml
        //<string name="bubble_close">关闭对话</string>
        //<string name="open_app">进入应用</string>
        //flag_conversations
        //bubble_ic_create_bubble 箭头向右下
        //bubble_ic_stop_bubble 箭头向左上

//        "com.android.wm.shell.bubbles.BubbleController".toClass().apply {
//            method { name = "isResizableActivity" }.hook {
//                replaceToTrue()
//            }
//        }
//
//        "com.android.systemui.statusbar.notification.row.NotificationContentView".toClass().apply {
//            method { name = "shouldShowBubbleButton" }.hook {
//                before {
//                    val entry = firstArg().get() ?: return@before
//                    result = entry.current().method {
//                        name = "getBubbleMetadata";emptyParam()
//                    }.call() != null
//                    YLog.debug("${method.name} -> $result")
//                }
//            }
//        }
//
//        "com.android.systemui.wmshell.BubblesManager".toClass().apply {
//            method { name = "areBubblesEnabled" }.hook {
//                replaceToTrue()
//            }
//        }

    }
}