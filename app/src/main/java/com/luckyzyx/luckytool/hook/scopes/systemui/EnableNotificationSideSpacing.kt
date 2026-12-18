package com.luckyzyx.luckytool.hook.scopes.systemui

import android.annotation.SuppressLint
import android.view.View
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.dp
import com.luckyzyx.luckytool.utils.getScreenOrientation

/**
 * 通知卡片两侧留白：拦截 NotificationStackScrollLayout.onMeasure，
 * 在测量前按屏幕方向改写 mSidePaddings（竖屏取 vertical，横屏取 horizontal），
 * 宿主随后按 (宽度 - 两侧留白 * 2) 测量子视图并自动居中。
 */
object EnableNotificationSideSpacing : YukiBaseHooker() {

    /** 读取横竖屏留白设置并监听 dataChannel，hook onMeasure 按方向写入 mSidePaddings */
    @SuppressLint("DiscouragedApi")
    override fun onHook() {
        //竖屏留白（dp），dataChannel 回调实时更新
        var paddingVertical =
            preferences(ModulePrefs).getInt("custom_notification_side_spacing_vertical", 0)
        //横屏留白（dp），dataChannel 回调实时更新
        var paddingHorizontal =
            preferences(ModulePrefs).getInt("custom__notification_side_spacing_horizontal", 0)
        dataChannel.wait<Int>("custom_notification_side_spacing_vertical") { paddingVertical = it }
        dataChannel.wait<Int>("custom__notification_side_spacing_horizontal") {
            paddingHorizontal = it
        }

        //Source C12+: NotificationStackScrollLayout
        //通知卡片两侧留白由 mSidePaddings 原生控制,onMeasure 统一按 (size - mSidePaddings * 2) 测量子视图,onLayout 自动水平居中
        //锁屏媒体卡(hostView/MediaContainerView)同为 NSSL 子视图,一并覆盖
        "com.android.systemui.statusbar.notification.stack.NotificationStackScrollLayout".toClass()
            .resolve().apply {
                firstMethod { name = "onMeasure" }.hook {
                    before {
                        val view = instance<View>()
                        getScreenOrientation(view) {
                            //运行期按实例取 mSidePaddings，字段缺失时记录日志并保留宿主原值
                            val field = firstFieldOrNull { name = "mSidePaddings" }
                            if (field == null) {
                                YLog.error("EnableNotificationSideSpacing mSidePaddings field not found")
                                return@getScreenOrientation
                            }
                            field.of(instance)
                                .set(if (it) paddingVertical.dp else paddingHorizontal.dp)
                        }
                    }
                }
            }
    }
}