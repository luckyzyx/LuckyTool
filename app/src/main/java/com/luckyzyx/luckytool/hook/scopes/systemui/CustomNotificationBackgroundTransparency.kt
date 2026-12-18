package com.luckyzyx.luckytool.hook.scopes.systemui

import android.content.res.ColorStateList
import android.graphics.drawable.Drawable
import android.view.View
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.ThemeUtils.isNightMode
import com.luckyzyx.luckytool.utils.getOSVersionCode
import com.luckyzyx.luckytool.utils.safeOfNan

/**
 * 通知背景透明度：按宿主是否保留旧版 drawCustom 方法区分两套通知背景实现，
 * 在背景 draw / drawRegionBlur 前调整着色 alpha，并让展开的通知行在分组态也显示背景；
 * 透明度设置值经 dataChannel 实时更新。
 */
object CustomNotificationBackgroundTransparency : YukiBaseHooker() {

    /** 新版通知背景首次捕获的原始 tint，用于需要时恢复宿主外观；首次调用时记录 */
    private var defaultNotifyPanelTintList: ColorStateList? = null
    /** 新版通知背景首次捕获的原始 elevation，设置关闭时恢复；首次调用时记录 */
    private var defaultNotifyPanelElevation = -1f
    /** 当前通知背景透明度设置（0~10 对应 0~1，-1 表示未设置），onHook 时读取，dataChannel 回调更新 */
    private var customAlpha = -1

    /** 旧版通知背景类全名，用于判断宿主实现版本 */
    val NotificationBackgroundView =
        "com.android.systemui.statusbar.notification.row.NotificationBackgroundView"
    /** Oplus 通知背景类全名，新版实现从此类着色 */
    val OplusNotificationBackgroundView =
        "com.oplusos.systemui.statusbar.notification.row.OplusNotificationBackgroundView"

    /** 读取透明度设置、区分新旧背景实现并安装对应的绘制前 hook 与通知行分组背景 hook */
    override fun onHook() {
        if (getOSVersionCode < 25) return
        customAlpha =
            preferences(ModulePrefs).getInt("custom_notification_background_transparency", -1)
        dataChannel.wait<Int>("custom_notification_background_transparency") {
            customAlpha = it
        }

        //旧版实现以是否存在 drawCustom 方法判定
        val isOld = NotificationBackgroundView.toClassOrNull()?.resolve()?.firstMethodOrNull {
            name = "drawCustom"
            parameterCount = 2
        } != null

        //Source OplusNotificationBackgroundView
        if (!isOld) OplusNotificationBackgroundView.toClass().resolve().apply {
            //新版本绘制入口可能是 drawRegionBlur 或 draw，两者都缺失时记录日志并跳过
            val firstDrawMethod = firstMethodOrNull { name = "drawRegionBlur"; parameterCount = 2 }
                ?: firstMethodOrNull { name = "draw"; parameterCount = 2 }
            if (firstDrawMethod == null) {
                YLog.error("CustomNotificationBackgroundTransparency drawRegionBlur/draw not found")
            } else firstDrawMethod.hook {
                before {
                    if (customAlpha < 0) return@before
                    modifyNotifyPanelAlpha(instance(), lastArg().get<Drawable>())
                }
            }
            firstMethod { name = "draw"; parameterCount = 2; superclass() }.hook {
                before {
                    if (customAlpha < 0) return@before
                    modifyNotifyPanelAlpha(instance(), lastArg().get<Drawable>())
                }
            }
        }

        //Source NotificationBackgroundView
        if (isOld) NotificationBackgroundView.toClass().resolve().apply {
            firstMethod { name = "draw"; parameterCount = 2 }.hook {
                before {
                    modifyNotifyPanelAlpha(instance(), lastArg().get<Drawable>())
                }
            }
            firstMethodOrNull { name = "drawCustom"; parameterCount = 2 }?.hook {
                before {
                    modifyNotifyPanelAlpha(instance(), lastArg().get<Drawable>())
                }
            }
        }

        //Source ExpandableNotificationRow
        "com.android.systemui.statusbar.notification.row.ExpandableNotificationRow".toClass()
            .resolve().apply {
                firstMethod {
                    name = "updateBackgroundForGroupState"
                    emptyParameters()
                }.hook {
                    before {
                        if (customAlpha < 0) return@before
                        //运行期按实例取字段，缺失时跳过，不强制宿主显示分组背景
                        val field = firstFieldOrNull { name = "mShowGroupBackgroundWhenExpanded" }
                        if (field == null) {
                            YLog.error("CustomNotificationBackgroundTransparency mShowGroupBackgroundWhenExpanded not found")
                            return@before
                        }
                        field.of(instance).set(true)
                    }
                }
            }
    }

    /**
     * 设置通知面板背景透明度
     * @param view 背景 View 实例
     * @param drawable 背景实例
     * @param isTint 是否着色 [view]
     */
    private fun modifyNotifyPanelAlpha(view: View?, drawable: Drawable?, isTint: Boolean = false) {
        if (view == null) return
        if (defaultNotifyPanelTintList == null) defaultNotifyPanelTintList = view.backgroundTintList
        if (defaultNotifyPanelElevation < 0f) defaultNotifyPanelElevation = view.elevation
        val currentColor = if (view.context.isNightMode) 0xFF404040.toInt() else 0xFFFAFAFA.toInt()
        when {

            //ChildrenContainer 下的展开子通知直接隐藏背景 drawable，保证分组背景不叠加
            isTint.not() && view.parent?.parent?.javaClass?.name?.contains("ChildrenContainer") == true -> {
                drawable?.alpha = 0
            }

            else -> {
                currentColor.colorAlphaOf(customAlpha / 10.0F).also {
                    if (isTint) view.backgroundTintList = ColorStateList.valueOf(it)
                    else drawable?.setTint(it)
                }
            }
        }
        view.elevation = if (customAlpha >= 0) 0f else defaultNotifyPanelElevation
    }

    /**
     * 调整颜色透明度
     * @param value 透明度
     * @return [Int] 调整后的颜色
     */
    private fun Int.colorAlphaOf(value: Float) =
        safeOfNan { (255.coerceAtMost(0.coerceAtLeast((value * 255).toInt())) shl 24) + (0x00ffffff and this) }

}