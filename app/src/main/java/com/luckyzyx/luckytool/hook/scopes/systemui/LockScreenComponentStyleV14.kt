@file:Suppress("ConstPropertyName")

package com.luckyzyx.luckytool.hook.scopes.systemui

import android.content.Context
import com.highcapable.betterandroid.ui.extension.view.layoutInflater
import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.VariousClass
import com.highcapable.kavaref.extension.classOf
import com.highcapable.kavaref.extension.createInstance
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.A13
import com.luckyzyx.luckytool.utils.A14
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.SDK
import java.util.function.Supplier

/**
 * 锁屏时钟组件样式选择（仅 Android 13/14），运行在 SystemUI 进程。
 * 把宿主可用时钟列表或当前时钟设置替换成模块指定的普通/红一单双时钟组件，
 * 并在 A13 且开启“强制显示时钟样式选项”时额外加载样式选项 hooker。
 */
object LockScreenComponentStyle : YukiBaseHooker() {

    /** 按 SDK 版本加载时钟组件样式 hooker；强制显示时钟样式选项只在 A13 上生效。 */
    override fun onHook() {
        if (SDK == A14) loadHooker(LockScreenComponentStyleV14)
        if (SDK < A14) loadHooker(LockScreenComponentStyleV13)
        if (preferences(ModulePrefs).getBoolean("force_display_clock_style_options", false)) {
            if (SDK == A13) loadHooker(ForceDisplayClockStyleOptionsV13)
        }
    }

    /** Android 14 的时钟组件样式实现：替换 ClockRegistry 返回的 ClockSettings 与 ClockSwitchHelper 的 Provider 列表。 */
    object LockScreenComponentStyleV14 : YukiBaseHooker() {
        /** 普通单时钟 Provider 类名 */
        private const val singleClockProvider =
            "com.oplus.systemui.shared.clocks.SingleClockProvider" //C14
        /** 普通双时钟 Provider 类名 */
        private const val dualClockProvider =
            "com.oplus.systemui.shared.clocks.DualClockProvider" //C14
        /** 红一横向单时钟 Provider 类名 */
        private const val redHorizontalSingleClockProvider =
            "com.oplus.systemui.shared.clocks.RedHorizontalSingleClockProvider" //C14
        /** 红一横向双时钟 Provider 类名 */
        private const val redHorizontalDualClockProvider =
            "com.oplus.systemui.shared.clocks.RedHorizontalDualClockProvider" //C14
        /** Android 14 颜色提取器类名（宿主构造时钟时的依赖类型） */
        private const val sysuiColorExtractor =
            "com.android.systemui.colorextraction.SysuiColorExtractor" //C14
        /** 宿主时钟设置类，C15 起包名变化，用于构造替换后的 ClockSettings */
        private val clockSettings = VariousClass(
            "com.android.systemui.plugins.ClockSettings", //C14
            "com.android.systemui.plugins.clocks.ClockSettings"  //C15
        )

        /** 读取样式模式并 hook ClockRegistry.getSettings 与 ClockSwitchHelper.buildAllClockProviders。 */
        override fun onHook() {
            val mode = preferences(ModulePrefs).getString("lock_screen_custom_clock_component_style", "0")
            // 在主流程解析 ClockSettings 构造器，运行期回调不再做抛错式查找
            val clockSettingsConstructor = clockSettings.toClass().resolve().firstConstructor {
                parameters(String::class, classOf<Int>(primitiveType = false))
            }

            //Source ClockRegistry lock_screen_custom_clock_face
            "com.android.systemui.shared.clocks.ClockRegistry".toClass().resolve().apply {
                firstMethod { name = "getSettings" }.hook {
                    after {
                        if (mode == "0") return@after
                        val res = result<Any>() ?: return@after
                        val clockId =
                            res.asResolver().firstMethodOrNull { name = "getClockId" }
                                ?.invoke<String>() ?: run {
                                YLog.debug("LockScreenComponentStyle -> 未找到 getClockId，保留原设置")
                                return@after
                            }
                        // 时钟 ID 含 DualClock 说明当前是双时钟，否则按单时钟选择 Provider
                        val isSingle = !clockId.contains("DualClock")
                        val provider = when (mode) {
                            "1" -> if (isSingle) singleClockProvider else dualClockProvider
                            "2" -> if (isSingle) redHorizontalSingleClockProvider else redHorizontalDualClockProvider
                            else -> return@after
                        }
                        // 目标 Provider 不存在时不替换，避免宿主拿到无法加载的类名
                        if (provider.toClassOrNull() == null) {
                            YLog.debug("LockScreenComponentStyle -> 未找到时钟 Provider $provider，保留原设置")
                            return@after
                        }
                        val settings = runCatching {
                            clockSettingsConstructor.create(provider, null)
                        }.onFailure {
                            YLog.debug("LockScreenComponentStyle -> 创建 ClockSettings 失败，保留原设置", it)
                        }.getOrNull() ?: return@after
                        result = settings
                    }
                }
            }

            //Source ClockSwitchHelper
            "com.oplus.systemui.keyguard.clock.ClockSwitchHelper".toClass().resolve().apply {
                firstMethod { name = "buildAllClockProviders" }.hook {
                    before {
                        if (mode == "0") return@before
                        val context = firstFieldOrNull { name = "mContext" }?.of(instance)
                            ?.get<Context>() ?: run {
                            YLog.debug("LockScreenComponentStyle -> 未找到 mContext，跳过替换 Provider 列表")
                            return@before
                        }
                        val layoutInflater = context.layoutInflater
                        val colorExtractor = firstArg().get() ?: return@before
                        // 按类名创建时钟 Provider；类缺失或构造失败时返回 null，随后从列表里剔除
                        fun createProvider(className: String): Any? = runCatching {
                            className.toClassOrNull()?.createInstance(
                                context,
                                layoutInflater,
                                colorExtractor,
                                isPublic = false
                            )
                        }.onFailure {
                            YLog.debug("LockScreenComponentStyle -> 创建时钟 Provider 失败：$className", it)
                        }.getOrNull()
                        val singleClock = createProvider(singleClockProvider)
                        val dualClock = createProvider(dualClockProvider)
                        val redHorizontalSingleClock = createProvider(redHorizontalSingleClockProvider)
                        val redHorizontalDualClock = createProvider(redHorizontalDualClockProvider)
                        val list = arrayListOf(
                            singleClock, dualClock,
                            redHorizontalSingleClock, redHorizontalDualClock
                        ).apply {
                            removeIf { it == null }
                            if (isEmpty()) {
                                YLog.error("LockScreenComponentStyle -> Clock Providers is empty!")
                                return@before
                            }
                        }
                        result = ArrayList(list)
                    }
                }
            }
        }
    }

    /** Android 13 的时钟组件样式实现：替换 SettingsWrapper 返回的控制器类名，并把控制器注册进 ClockManager 的内置时钟列表。 */
    object LockScreenComponentStyleV13 : YukiBaseHooker() {
        /** 普通单时钟 Controller 类名 */
        private const val singleClockController =
            "com.oplusos.systemui.keyguard.clock.SingleClockController"
        /** 普通双时钟 Controller 类名 */
        private const val dualClockController =
            "com.oplusos.systemui.keyguard.clock.DualClockController"
        /** 红一横向单时钟 Controller 类名 */
        private const val redHorizontalSingleClockController =
            "com.oplusos.systemui.keyguard.clock.RedHorizontalSingleClockController"
        /** 红一横向双时钟 Controller 类名 */
        private const val redHorizontalDualClockController =
            "com.oplusos.systemui.keyguard.clock.RedHorizontalDualClockController"
        /** Android 13 颜色提取器类名（宿主构造时钟控制器时的依赖类型） */
        private const val sysuiColorExtractor =
            "com.android.systemui.colorextraction.SysuiColorExtractor"

        /** 读取样式模式并 hook SettingsWrapper 与 ClockManager 完成控制器替换。 */
        override fun onHook() {
            val mode = preferences(ModulePrefs).getString("lock_screen_custom_clock_component_style", "0")

            //Source SettingsWrapper lock_screen_custom_clock_face
            "com.android.keyguard.clock.SettingsWrapper".toClass().resolve().apply {
                firstMethod { name = "getLockScreenCustomClockFace" }.hook {
                    after {
                        if (mode == "0") return@after
                        val res = result<String>() ?: return@after
                        // 含 DualClock 的时钟选双时钟控制器，否则按单时钟选择
                        val controller = if (res.contains("DualClock").not()) when (mode) {
                            "1" -> singleClockController
                            "2" -> redHorizontalSingleClockController
                            else -> return@after
                        } else when (mode) {
                            "1" -> dualClockController
                            "2" -> redHorizontalDualClockController
                            else -> return@after
                        }
                        // 目标控制器类不存在时保留宿主原时钟
                        if (controller.toClassOrNull() == null) {
                            YLog.debug("LockScreenComponentStyle -> 未找到时钟控制器 $controller，保留原时钟")
                            return@after
                        }
                        result = controller
                    }
                }
            }

            //Source ClockManager
            "com.android.keyguard.clock.ClockManager".toClass().resolve().apply {
                firstConstructor { parameterCount = 8 }.hook {
                    after {
                        if (mode == "0") return@after
                        val context = firstArg().get<Context>() ?: return@after
                        val layoutInflater = context.layoutInflater
                        val colorExtractor = arg(3).get() ?: return@after
                        // Supplier 由宿主稍后调用；内部查询用 OrNull，失败时返回 null 跳过该时钟
                        val opKeyguardClock = Supplier {
                            val loadClockByName = firstMethodOrNull { name = "loadClockByName" }
                            if (loadClockByName == null) {
                                YLog.debug("LockScreenComponentStyle -> 未找到 loadClockByName，跳过内置时钟")
                                null
                            } else loadClockByName.of(instance).invoke(
                                "com.oplusos.keyguard.OpKeyguardClockController",
                                layoutInflater, colorExtractor
                            )
                        }
                        // 每个 Supplier 内部都用 runCatching 创建实例，避免延迟调用时异常抛给宿主
                        val singleClock = Supplier {
                            runCatching {
                                singleClockController.toClassOrNull()?.createInstance(
                                    context, layoutInflater, colorExtractor,
                                    isPublic = false
                                )
                            }.onFailure {
                                YLog.debug("LockScreenComponentStyle -> 创建 SingleClockController 失败", it)
                            }.getOrNull()
                        }
                        val dualClock = Supplier {
                            runCatching {
                                dualClockController.toClassOrNull()?.createInstance(
                                    context, layoutInflater, colorExtractor,
                                    isPublic = false
                                )
                            }.onFailure {
                                YLog.debug("LockScreenComponentStyle -> 创建 DualClockController 失败", it)
                            }.getOrNull()
                        }
                        val redHorizontalSingleClock = Supplier {
                            runCatching {
                                redHorizontalSingleClockController.toClassOrNull()?.createInstance(
                                    context, layoutInflater, colorExtractor,
                                    isPublic = false
                                )
                            }.onFailure {
                                YLog.debug("LockScreenComponentStyle -> 创建 RedHorizontalSingleClockController 失败", it)
                            }.getOrNull()
                        }
                        val redHorizontalDualClock = Supplier {
                            runCatching {
                                redHorizontalDualClockController.toClassOrNull()?.createInstance(
                                    context, layoutInflater, colorExtractor,
                                    isPublic = false
                                )
                            }.onFailure {
                                YLog.debug("LockScreenComponentStyle -> 创建 RedHorizontalDualClockController 失败", it)
                            }.getOrNull()
                        }
                        arrayListOf(
                            opKeyguardClock, singleClock, dualClock,
                            redHorizontalSingleClock, redHorizontalDualClock
                        ).apply {
                            if (isEmpty()) {
                                YLog.error("LockScreenComponentStyle -> Clock Providers is empty!")
                                return@after
                            }
                            forEach {
                                // 延迟创建失败或类缺失的时钟直接跳过，不影响其余时钟注册
                                if (it.get() == null) return@forEach
                                // 每轮重新取方法，避免同一个 resolver 多次绑定实例触发单实例限制
                                val addBuiltinClock = firstMethodOrNull { name = "addBuiltinClock" }
                                if (addBuiltinClock == null) {
                                    YLog.debug("LockScreenComponentStyle -> 未找到 addBuiltinClock，跳过注册内置时钟")
                                    return@after
                                }
                                addBuiltinClock.of(instance).invoke(it)
                            }
                        }
                    }
                }
            }
        }
    }
}