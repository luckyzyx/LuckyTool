package com.luckyzyx.luckytool.hook.scopes.systemui

import android.graphics.Typeface
import android.widget.TextView
import androidx.core.view.isVisible
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.hookAll
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.A14
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.SDK

/**
 * 锁屏/状态栏运营商文字定制，运行在 SystemUI 进程。
 * 按 SDK 版本选择实现：Android 14 起使用 OplusQSCarrierTextController 等类，
 * 负责隐藏运营商文字、替换自定义文案及加粗字体；旧版本使用 StatOperatorNameView。
 */
object LockScreenCarriers : YukiBaseHooker() {

    /** 按 SDK 版本加载对应的运营商文字 hooker。 */
    override fun onHook() {
        if (SDK >= A14) loadHooker(LockScreenCarrier)
        else loadHooker(LockScreenCarrierV13)
    }

    /** Android 14+ 的运营商文字实现：QS 运营商回调、状态栏运营商控制器与运营商 TextView。 */
    private object LockScreenCarrier : YukiBaseHooker() {
        /** 读取运营商文字配置，并分别在 QS 回调、状态栏控制器与运营商 TextView 上安装 hook。 */
        override fun onHook() {
            // 是否隐藏运营商文字
            val isRemove = preferences(ModulePrefs).getBoolean("remove_statusbar_carriers", false)
            // 自定义运营商显示文案，空串表示不替换
            val customText =
                preferences(ModulePrefs).getString("statusbar_custom_carrier_display_text", "")
            // 是否把运营商文字字体加粗
            val userFont =
                preferences(ModulePrefs).getBoolean("statusbar_carriers_use_user_typeface", false)


            //Source OplusCarrierTextCallbackInfo
            "com.oplus.systemui.qs.OplusQSCarrierTextController\$OplusCarrierTextCallbackInfo".toClass()
                .resolve().apply {
                    constructor {}.hookAll {
                        after {
                            if (customText.isNotBlank()) {
                                // 构造回调信息时直接写入自定义文案；字段缺失时保留宿主文案
                                firstFieldOrNull { name = "carrierText" }?.of(instance)
                                    ?.set(customText) ?: YLog.debug("LockScreenCarriers -> 未找到 carrierText，跳过")
                            }
                        }
                    }
                }

            //Source OplusStatCarrierTextController
            "com.oplus.systemui.statusbar.widget.OplusStatCarrierTextController".toClass().resolve()
                .apply {
                    firstMethod { name = "onViewAttached" }.hook {
                        after {
                            // 视图挂载后先隐藏，后续是否显示由宿主 setVisible 流程决定
                            val setVisible = firstMethodOrNull { name = "setVisible" }
                            if (setVisible == null) {
                                YLog.debug("LockScreenCarriers -> 未找到 setVisible，跳过隐藏")
                                return@after
                            }
                            setVisible.of(instance).invoke(false)
                        }
                    }
                    firstMethod { name = "setVisible" }.hook {
                        before {
                            // 要求移除运营商文字时，把宿主传入的可见性参数强制改为 false
                            if (isRemove) firstArg().set(false)
                        }
                    }
                    firstMethod { name = "updateCarrierInfo" }.hook {
                        after {
                            if (isRemove) {
                                val setVisible = firstMethodOrNull { name = "setVisible" }
                                if (setVisible == null) {
                                    YLog.debug("LockScreenCarriers -> 未找到 setVisible，跳过隐藏")
                                    return@after
                                }
                                setVisible.of(instance).invoke(false)
                            }
                        }
                    }
                }

            //Source OplusStatCarrierText
            "com.oplus.systemui.statusbar.widget.OplusStatCarrierText".toClass().resolve().apply {
                firstConstructor { parameterCount = 2 }.hook {
                    after {
                        // 构造完成后按配置加粗字体
                        if (userFont) instance<TextView>().typeface = Typeface.DEFAULT_BOLD
                    }
                }
                firstMethod { name = "onConfigurationChanged" }.hook {
                    after {
                        // 配置变化后宿主会重设文字与字体，这里重新套用自定义文案与加粗
                        if (customText.isNotBlank()) instance<TextView>().text = customText
                        if (userFont) instance<TextView>().typeface = Typeface.DEFAULT_BOLD
                    }
                }
            }
        }
    }

    /** Android 14 以下的运营商文字实现：通过 StatOperatorNameView 控制文案、隐藏与字体。 */
    private object LockScreenCarrierV13 : YukiBaseHooker() {
        /** 读取运营商文字配置，并在 StatOperatorNameView 的构造与更新入口安装 hook。 */
        override fun onHook() {
            // 是否加粗运营商文字字体
            val userFont =
                preferences(ModulePrefs).getBoolean("statusbar_carriers_use_user_typeface", false)
            // 是否隐藏运营商文字
            val isRemove = preferences(ModulePrefs).getBoolean("remove_statusbar_carriers", false)
            // 自定义运营商显示文案，空串表示不替换
            val customText =
                preferences(ModulePrefs).getString("statusbar_custom_carrier_display_text", "")

            //Source StatOperatorNameView
            "com.oplusos.systemui.statusbar.widget.StatOperatorNameView".toClass().resolve().apply {
                firstConstructor { parameterCount = 3 }.hook {
                    after {
                        if (userFont) instance<TextView>().typeface = Typeface.DEFAULT_BOLD
                    }
                }
                firstMethod { name = "onConfigurationChanged" }.hook {
                    after {
                        if (userFont) instance<TextView>().typeface = Typeface.DEFAULT_BOLD
                    }
                }
                firstMethod { name = "updateCarrierInfo";superclass() }.hook {
                    after {
                        // 更新运营商信息后按配置隐藏或替换文案
                        instance<TextView>().apply {
                            if (isRemove) isVisible = false
                            if (customText.isNotBlank()) text = customText
                        }
                    }
                }
            }
        }
    }
}