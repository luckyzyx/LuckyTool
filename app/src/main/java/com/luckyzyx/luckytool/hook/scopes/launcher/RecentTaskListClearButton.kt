package com.luckyzyx.luckytool.hook.scopes.launcher

import android.widget.Button
import androidx.core.view.isVisible
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog

/**
 * 隐藏最近任务列表中的一键清理按钮。
 * 在桌面进程加载，拦截清理面板首次填充与 setAlpha 调用，在填充完成后持续把按钮设为不可见；
 * setAlpha 会把按钮重新设为可见，所以两个钩子都要重新隐藏。
 */
object RecentTaskListClearButton : YukiBaseHooker() {

    /** 清理按钮的宿主类型名；字段名随版本混淆，按该类型定位唯一的按钮字段更稳定。 */
    val PressFeedbackButton = "com.android.launcher.views.PressFeedbackButton"

    /** 拦截清理面板首次填充与 setAlpha，隐藏该面板中的清除按钮。 */
    override fun onHook() {
        //Source OplusClearAllPanelView
        "com.oplus.quickstep.views.OplusClearAllPanelView".toClass().resolve().apply {
            (firstMethodOrNull { name = "inflateIfNeeded" }
                ?: firstMethod { name = "onFinishInflate" }).hook {
                after {
                    //C17字段名被混淆(mClearAllBtn -> f30408a), 按类型获取:
                    //C12.1-C17该字段类型均为 PressFeedbackButton 且在本类中唯一
                    val button = firstFieldOrNull { type = PressFeedbackButton }
                        ?.of(instance)?.get<Button>()
                    if (button != null) button.isVisible = false
                    else YLog.debug("RecentTaskListClearButton -> 未找到清除按钮字段，跳过隐藏")
                }
            }
            //C17 setAlpha 在 alpha>0 时会重新 setVisibility(0) 撤销隐藏
            //(C15 C16的setAlpha仅super调用不碰按钮, 此处重复隐藏无害)
            firstMethodOrNull {
                name = "setAlpha"
                parameters(Float::class)
            }?.hook {
                after {
                    val button = firstFieldOrNull { type = PressFeedbackButton }
                        ?.of(instance)?.get<Button>()
                    if (button != null) button.isVisible = false
                    else YLog.debug("RecentTaskListClearButton -> 未找到清除按钮字段，跳过隐藏")
                }
            }
        }
    }
}