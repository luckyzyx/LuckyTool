package com.luckyzyx.luckytool.hook.scopes.launcher

import android.view.View
import androidx.core.view.isVisible
import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.getOSVersionCode

/**
 * 隐藏桌面上卡片视图中的标题文字。
 * 在桌面进程加载，按系统版本选择 CardNameHelper 或 TitleCardView/USCardContainerView 两个入口，
 * 在卡片名称初始化完成后隐藏名称视图并关闭其文字可见性。
 */
object RemoveLauncherCardName : YukiBaseHooker() {
    /** 按系统版本分发到对应版本的卡片名称隐藏实现。 */
    override fun onHook() {
        val osCode = getOSVersionCode
        if (osCode >= 30) loadHooker(LauncherCardName)
        else loadHooker(LauncherCardNameV13)
    }

    /**
     * ColorOS 14（系统版本码 30）及以上的实现。
     * 拦截 CardNameHelper.initCardName，隐藏传入的名称视图并关闭卡片上的文字显示。
     */
    object LauncherCardName : YukiBaseHooker() {
        /** 拦截 initCardName 并在回调中隐藏名称视图与卡片文字。 */
        override fun onHook() {
            //Source CardNameHelper
            "com.android.launcher3.card.utils.CardNameHelper".toClass().resolve().apply {
                firstMethod { name = "initCardName" }.hook {
                    after {
                        val cardName = firstArg().get<View>() ?: return@after
                        cardName.isVisible = false
                        cardName.asResolver().firstMethodOrNull {
                            name = "setTextVisibility"; parameters(Boolean::class)
                        }?.invoke(false) ?: YLog.debug(
                            "RemoveLauncherCardName -> 缺少 setTextVisibility，跳过文字可见性设置"
                        )

                        val card = firstFieldOrNull { name = "card" }?.of(instance)?.get<View>()
                            ?: run {
                                YLog.debug("RemoveLauncherCardName -> 缺少 card 字段，跳过")
                                return@after
                            }
                        card.asResolver().firstMethodOrNull {
                            name = "setTextVisible"; superclass()
                        }?.invoke(false)
                    }
                }
            }
        }
    }

    /**
     * ColorOS 13 及更早（系统版本码低于 30）的实现。
     * 分别拦截 TitleCardView 与 USCardContainerView 的 initCardName，隐藏各自的 cardName 字段。
     */
    object LauncherCardNameV13 : YukiBaseHooker() {
        /** 拦截两个卡片容器的 initCardName，隐藏名称字段并关闭文字可见性。 */
        override fun onHook() {
            //Source TitleCardView
            "com.android.launcher3.card.TitleCardView".toClass().resolve().apply {
                firstMethod { name = "initCardName" }.hook {
                    after {
                        val cardName = firstFieldOrNull { name = "cardName" }?.of(instance)?.get<View>()
                            ?: run {
                                YLog.debug("RemoveLauncherCardName -> TitleCardView 缺少 cardName 字段，跳过")
                                return@after
                            }
                        cardName.isVisible = false
                        cardName.asResolver().firstMethodOrNull {
                            name = "setTextVisibility"; parameters(Boolean::class)
                        }?.invoke(false) ?: YLog.debug(
                            "RemoveLauncherCardName -> 缺少 setTextVisibility，跳过文字可见性设置"
                        )
                    }
                }
            }

            //Source USCardContainerView
            "com.android.launcher3.card.uscard.USCardContainerView".toClass().resolve().apply {
                firstMethod { name = "initCardName" }.hook {
                    after {
                        val cardName = firstFieldOrNull { name = "cardName" }?.of(instance)?.get<View>()
                            ?: run {
                                YLog.debug("RemoveLauncherCardName -> USCardContainerView 缺少 cardName 字段，跳过")
                                return@after
                            }
                        cardName.isVisible = false
                        cardName.asResolver().firstMethodOrNull {
                            name = "setTextVisibility"; parameters(Boolean::class)
                        }?.invoke(false) ?: YLog.debug(
                            "RemoveLauncherCardName -> 缺少 setTextVisibility，跳过文字可见性设置"
                        )
                    }
                }
            }
        }
    }
}