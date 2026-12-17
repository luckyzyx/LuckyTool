package com.luckyzyx.luckytool.hook.scopes.systemui

import android.annotation.SuppressLint
import android.text.SpannableString
import android.text.style.ForegroundColorSpan
import android.view.View
import android.widget.TextView
import androidx.core.graphics.toColorInt
import androidx.core.view.isVisible
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.VariousClass
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.hookAll
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.A11
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.SDK
import com.luckyzyx.luckytool.utils.getCharColor
import com.luckyzyx.luckytool.utils.getOSVersionCode
import com.luckyzyx.luckytool.utils.safeOf
import com.luckyzyx.luckytool.utils.safeOfNull

/**
 * 控制中心时钟样式总入口：按宿主版本与 Android 版本分发到 4 个具体 hooker：
 * 控制中心时钟隐藏（按宿主版本分两套）、C13+ 时钟秒显示/冒号/数字高亮，以及 Android 11 旧版时钟样式。
 */
object ControlCenterClockStyle : YukiBaseHooker() {
    /** 读取隐藏时钟开关与系统版本，按版本加载对应的时钟隐藏与时钟样式 hooker */
    override fun onHook() {
        val osCode = getOSVersionCode

        val rmClock = preferences(ModulePrefs).getBoolean("remove_control_center_clock_view", false)
        if (rmClock) {
            //osCode ≥ 40 走 Clock 挂载/更新回调隐藏；34~39 按入口组件是否支持布局方法分新旧实现
            if (osCode >= 40) loadHooker(RemoveControlCenterClock)
            else if (osCode >= 34) loadHooker(RemoveControlCenterClockV16)
        }

        if (SDK == A11) loadHooker(ControlCenterClockStyleA11)
        else loadHooker(ControlCenterClock)
    }

    /** 较新版本（osCode ≥ 40）隐藏控制中心时钟：hook Clock.onAttachedToWindow/updateClock，按资源 id 识别目标时钟并设为不可见 */
    object RemoveControlCenterClock : YukiBaseHooker() {
        /** 确认宿主存在入口组件类后，按方法名批量 hook Clock 的挂载与更新回调 */
        override fun onHook() {
            //Source OplusQSQuickEntranceComponent
            "com.oplus.systemui.plugins.qs.quickentrance.OplusQSQuickEntranceComponent".toClassOrNull()
                ?: return
            //Source Clock
            "com.android.systemui.statusbar.policy.Clock".toClass().resolve().method {
                name { it == "onAttachedToWindow" || it == "updateClock" }
            }.hookAll {
                after {
                    val view = instance<TextView>()
                    val name = safeOfNull { view.resources.getResourceEntryName(view.id) }
                    //只隐藏控制中心的时钟，状态栏等其他 Clock 实例保持可见
                    if (name == "oplus_qs_clock" || name == "qs_footer_clock") {
                        view.isVisible = false
                    }
                }
            }
        }
    }

    /** 隐藏控制中心时钟（osCode 34~39）：按入口组件是否存在 updateClockViewLayoutByOrientation 区分新旧实现，分别隐藏 clockView 或拦截 getClockView 返回 null */
    object RemoveControlCenterClockV16 : YukiBaseHooker() {
        /** 探测入口组件方法决定分支，并安装对应的时钟隐藏 hook */
        override fun onHook() {
            //新实现独有 updateClockViewLayoutByOrientation，存在则走新分支
            val newQsClock =
                "com.oplus.systemui.plugins.qs.quickentrance.OplusQSQuickEntranceComponent".toClassOrNull()
                    ?.resolve()?.method { name = "updateClockViewLayoutByOrientation" }
                    ?.isEmpty() == false

            if (newQsClock) {
                //Source OplusQSQuickEntranceComponent
                "com.oplus.systemui.plugins.qs.quickentrance.OplusQSQuickEntranceComponent".toClass()
                    .resolve().apply {
                        firstMethod { name = "updateClockViewLayoutByOrientation" }.hook {
                            before {
                                //运行期取 clockView 字段，缺失时记录日志并保持宿主原布局流程
                                val clockView = firstFieldOrNull { name = "clockView" }
                                    ?.of(instance)?.get<View>()
                                if (clockView == null) {
                                    YLog.error("RemoveControlCenterClockV16 clockView field not found")
                                    return@before
                                }
                                clockView.isVisible = false
                            }
                        }
                    }
            } else {
                //Source OplusSeparateQSQuickEntranceManager QSQuickEntranceImpl
                "com.oplus.systemui.separate.OplusSeparateQSQuickEntranceManager\$QSQuickEntranceImpl".toClass()
                    .resolve().apply {
                        firstMethod {
                            name = "getClockView"
                            returnType = TextView::class
                        }.intercept { null }
                    }
            }
        }
    }

    /** C13+ 控制中心时钟样式：拦截 Clock 显示秒开关，以及 OplusClockExImpl 的时钟文字设置回调，按设置改写秒显示、冒号样式与数字「1」高亮 */
    object ControlCenterClock : YukiBaseHooker() {
        /** 读取秒显示、冒号样式与「1」高亮设置，安装 Clock 与时钟扩展两处 hook，dataChannel 回调实时更新样式 */
        override fun onHook() {
            val osCode = getOSVersionCode
            val showSecond =
                preferences(ModulePrefs).getBoolean("control_center_clock_show_second", false)
            //数字「1」高亮模式（0/1/2），dataChannel 回调实时更新
            var redOneMode = preferences(ModulePrefs).getString(
                "statusbar_control_center_clock_red_one_mode", "0"
            )
            dataChannel.wait<String>("statusbar_control_center_clock_red_one_mode") {
                redOneMode = it
            }
            //冒号样式（0 原样/1 单点/2 两点），dataChannel 回调实时更新
            var colonStyle = preferences(ModulePrefs).getString(
                "statusbar_control_center_clock_colon_style", "0"
            )
            dataChannel.wait<String>("statusbar_control_center_clock_colon_style") {
                colonStyle = it
            }

            //Source Clock
            "com.android.systemui.statusbar.policy.Clock".toClass().resolve().apply {
                if (osCode >= 37) {
                    //C16+: setShowSecondsAndUpdate 已移除,直接接管 mShowSeconds 字段
                    firstMethod { name = "updateShowSeconds" }.hook {
                        before {
                            val view = instance<TextView>()
                            val clockName = safeOfNull {
                                view.context.resources.getResourceEntryName(view.id)
                            } ?: return@before
                            when (clockName) {
                                "qs_footer_clock" -> {}  //经典模式时钟
                                "oplus_qs_clock" -> {}  //分离模式时钟
                                else -> return@before
                            }
                            if (showSecond) {
                                //运行期取字段，缺失时记录日志并保持宿主默认秒显示行为
                                val field = firstFieldOrNull { name = "mShowSeconds" }
                                if (field == null) {
                                    YLog.error("ControlCenterClock mShowSeconds field not found")
                                    return@before
                                }
                                field.of(instance).set(true)
                            }
                        }
                    }
                } else {
                    firstMethod { name = "setShowSecondsAndUpdate" }.hook {
                        before {
                            val view = instance<TextView>()
                            val clockName = safeOfNull {
                                view.context.resources.getResourceEntryName(view.id)
                            } ?: return@before
                            when (clockName) {
                                "qs_footer_clock" -> {}  //经典模式时钟
                                "oplus_qs_clock" -> {}  //分离模式时钟
                                else -> return@before
                            }
                            //开启秒显示时把入参改为 true，让宿主按含秒格式刷新
                            if (showSecond) firstArg().set(true)
                        }
                    }
                }
            }

            //Source BaseClockExt
            VariousClass(
                "com.oplusos.systemui.ext.BaseClockExt", //C13
                "com.oplus.systemui.common.clock.OplusClockExImpl" //C14
            ).toClass().resolve().apply {
                firstMethod {
                    name = "setTextWithRedOneStyle"
                    parameterCount { it in 2..3 }
                }.hook {
                    after {
                        if (redOneMode == "0" && colonStyle == "0") return@after
                        val view = firstArg().get<TextView>() ?: return@after
                        val clockName = safeOfNull {
                            view.context.resources.getResourceEntryName(view.id)
                        } ?: return@after
                        when (clockName) {
                            "qs_footer_clock" -> {}  //经典模式时钟
                            "oplus_qs_clock" -> {}  //分离模式时钟
                            else -> return@after
                        }
                        //C17 起文字参数在 arg(1)，旧版本为最后一个参数
                        val char = (if (osCode >= 40) arg(1) else lastArg()).get<CharSequence>()
                            ?: return@after
                        if (char.isBlank()) return@after
                        setStyle(view, char, colonStyle, redOneMode)
                    }
                }
            }
        }
    }

    /**
     * 按冒号样式与数字「1」高亮模式重写时钟 TextView 文本。
     * colonStyle = 1 时用传入文字整体替换（由宿主提供单点冒号格式），= 2 时把冒号替换为单点字符；
     * redStyle = 0/1 时给前两位中的数字「1」加前景色 span，= 2 时直接写回纯文本。
     */
    @SuppressLint("DiscouragedApi")
    private fun setStyle(
        view: TextView, char: CharSequence, colonStyle: String, redStyle: String
    ) {
        val colonMode = if (colonStyle == "1") 1 else if (colonStyle == "2") 2 else 0
        val redMode = if (redStyle == "1") 1 else if (redStyle == "2") 2 else 0
        var sb = StringBuilder(view.text)
        if (colonMode != 0) {
            when (colonMode) {
                //单点冒号：宿主传入的 char 已是目标格式，整体替换
                1 -> sb = StringBuilder(char)
                //两点冒号：把文本中的 ":" 替换成单点冒号字符
                2 -> for (i in char.indices) {
                    if (sb[i].toString() == ":") {
                        sb = sb.replace(i, i + 1, "\u200e\u2236")
                    }
                }
            }
        }
        if (redMode != 2) {
            val sp = SpannableString(sb)
            //只处理时/分的前两位数字，避免影响其他位置的「1」
            for (i2 in 0 until 2) {
                if (sb[i2].toString() == "1") {
                    when (redMode) {
                        //跟随原文字颜色
                        0 -> {
                            val color = getCharColor(view.text)
                            if (color != null) sp.setSpan(
                                ForegroundColorSpan(color), i2, i2 + 1, 0
                            )
                        }

                        //固定红色：优先用宿主资源色，取不到回落 #c41442
                        1 -> {
                            val color = safeOf("#c41442".toColorInt()) {
                                view.context.getColor(
                                    view.resources.getIdentifier(
                                        "red_clock_hour_color", "color", packageName
                                    )
                                )
                            }
                            sp.setSpan(ForegroundColorSpan(color), i2, i2 + 1, 0)
                        }
                    }
                }
            }
            view.setText(sp, TextView.BufferType.SPANNABLE)
        } else view.text = sb
    }

    /** Android 11 旧版控制中心时钟样式：拦截 Clock.setShowSecondsAndUpdate 与 setTextWithOpStyle，仅处理 qs_footer_clock 并套用冒号/高亮样式 */
    object ControlCenterClockStyleA11 : YukiBaseHooker() {
        /** 读取秒显示与数字「1」高亮设置，安装旧版 Clock 的两个 hook */
        override fun onHook() {
            val showSecond =
                preferences(ModulePrefs).getBoolean("control_center_clock_show_second", false)
            //数字「1」高亮模式，dataChannel 回调实时更新
            var redOneMode = preferences(ModulePrefs).getString(
                "statusbar_control_center_clock_red_one_mode", "0"
            )
            dataChannel.wait<String>("statusbar_control_center_clock_red_one_mode") {
                redOneMode = it
            }

            //Source Clock
            "com.android.systemui.statusbar.policy.Clock".toClass().resolve().apply {
                firstMethod { name = "setShowSecondsAndUpdate" }.hook {
                    before {
                        val view = instance<TextView>()
                        //资源名解析失败或不是控制中心时钟时直接放行
                        val clockName = safeOfNull {
                            view.context.resources.getResourceEntryName(view.id)
                        } ?: return@before
                        if (clockName != "qs_footer_clock") return@before
                        if (showSecond) firstArg().set(true)
                    }
                }
                firstMethod {
                    name = "setTextWithOpStyle"
                    parameterCount = 1
                }.hook {
                    after {
                        val view = instance<TextView>()
                        val clockName = safeOfNull {
                            view.context.resources.getResourceEntryName(view.id)
                        } ?: return@after
                        if (clockName != "qs_footer_clock") return@after
                        val char = firstArg().get<CharSequence>() ?: return@after
                        //旧版没有冒号样式设置，固定传 "0"
                        setStyle(view, char, "0", redOneMode)
                    }
                }
            }
        }
    }
}