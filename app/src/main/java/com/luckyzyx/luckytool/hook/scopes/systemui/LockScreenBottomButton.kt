package com.luckyzyx.luckytool.hook.scopes.systemui

import android.content.Context
import android.graphics.drawable.Drawable
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import androidx.core.view.isVisible
import com.highcapable.betterandroid.ui.extension.component.base.getDrawableCompat
import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.isSubclassOf
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.R
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.closeScreen
import com.luckyzyx.luckytool.utils.getOSVersionCode
import com.luckyzyx.luckytool.utils.safeOfNull

/**
 * 锁屏底部快捷按钮定制，运行在 SystemUI 进程。
 * 按系统版本选择实现：OS37+ 只处理手电筒触发后自动息屏；OS30-36 用
 * KeyguardBottomAreaViewBinder 的 ViewModel 隐藏左右按钮并接管手电筒；
 * OS30 以下直接 hook KeyguardBottomAreaView 的底部按钮图标与点击逻辑。
 */
object LockScreenBottomButton : YukiBaseHooker() {

    /** 按系统版本加载对应的锁屏底部按钮 hooker。 */
    override fun onHook() {
        val osCode = getOSVersionCode
        if (osCode >= 37) loadHooker(FlashlightQuickCloseScreen)
        else if (osCode >= 30) loadHooker(LockScreenBottomButtonV14)
        else loadHooker(LockScreenBottomButtonV13)
    }

    /** OS37+ 的锁屏底部按钮：只保留手电筒触发后自动息屏能力。 */
    object FlashlightQuickCloseScreen : YukiBaseHooker() {

        /** 监听自动息屏开关，在打开手电筒后按配置关闭屏幕。 */
        override fun onHook() {
            // 打开手电筒后是否立即关闭屏幕；onHook 时读取并监听 dataChannel 更新
            var autoCloseScreen = preferences(ModulePrefs).getBoolean(
                "lock_screen_switch_flashlight_auto_close_screen", false
            )
            dataChannel.wait<Boolean>("lock_screen_switch_flashlight_auto_close_screen") {
                autoCloseScreen = it
            }

            //Source OplusFlashlightQuickAffordanceConfig
            "com.oplus.systemui.keyguard.data.quickaffordance.OplusFlashlightQuickAffordanceConfig".toClass()
                .resolve().apply {
                    firstMethod { name = "onTriggered" }.intercept {
                        val original = proceed()
                        // 关闭自动息屏时直接返回原结果，不干预手电筒状态
                        if (!autoCloseScreen) return@intercept original
                        // 取不到 Context 时同样放行原结果，避免宿主因缺少上下文崩溃
                        val context = firstFieldOrNull { name = "context"; superclass() }?.of(instance)
                            ?.get<Context>() ?: run {
                            YLog.debug("LockScreenBottomButton -> 未找到 context，跳过自动息屏")
                            return@intercept original
                        }
                        closeScreen(context)
                        original
                    }
                }
        }
    }

    /** OS30-36 的锁屏底部按钮：通过 KeyguardQuickAffordanceViewModel 控制左右按钮可见性与手电筒自动息屏。 */
    object LockScreenBottomButtonV14 : YukiBaseHooker() {
        /** 锁屏快捷按钮 ViewModel 的类名，运行时用于筛选 updateButton 参数 */
        val ViewModel =
            "com.android.systemui.keyguard.ui.viewmodel.KeyguardQuickAffordanceViewModel"

        /** 读取并监听底部按钮配置，安装 ViewModel 绑定与手电筒触发 hook。 */
        override fun onHook() {
            // 是否移除左下角按钮（magazine/手电筒）
            var rmLeft =
                preferences(ModulePrefs).getBoolean("remove_lock_screen_bottom_left_button", false)
            dataChannel.wait<Boolean>("remove_lock_screen_bottom_left_button") { rmLeft = it }
            // 是否移除右下角相机按钮
            var rmRight =
                preferences(ModulePrefs).getBoolean("remove_lock_screen_bottom_right_camera", false)
            dataChannel.wait<Boolean>("remove_lock_screen_bottom_right_camera") { rmRight = it }
            // 手电筒触发后是否自动息屏
            var autoCloseScreen = preferences(ModulePrefs).getBoolean(
                "lock_screen_switch_flashlight_auto_close_screen", false
            )
            dataChannel.wait<Boolean>("lock_screen_switch_flashlight_auto_close_screen") {
                autoCloseScreen = it
            }
            // 在 onHook 阶段解析一次 ViewModel 类，运行期回调只做类型比较
            val viewModelClass = ViewModel.toClass()

            //Source KeyguardBottomAreaViewBinder
            "com.android.systemui.keyguard.ui.binder.KeyguardBottomAreaViewBinder".toClass()
                .resolve().apply {
                    (firstMethodOrNull { name = "updateButton" }
                        ?: firstMethod { name { it.endsWith("updateButton") } }).hook {
                        before {
                            // updateButton 的参数里包含 ViewModel，按类型筛出后再读取槽位与可见性
                            val viewModel = args.find {
                                it != null && it::class isSubclassOf viewModelClass
                            } ?: return@before
                            val solt = viewModel.asResolver().firstFieldOrNull { name = "slotId" }
                                ?.get<String>() ?: run {
                                YLog.debug("LockScreenBottomButton -> ViewModel 缺少 slotId，跳过")
                                return@before
                            }
                            when (solt) {
                                "bottom_start" -> if (rmLeft) {
                                    val visible = viewModel.asResolver()
                                        .firstFieldOrNull { name = "isVisible" }
                                    if (visible == null) YLog.debug("LockScreenBottomButton -> ViewModel 缺少 isVisible，跳过")
                                    else visible.set(false)
                                }

                                "bottom_end" -> if (rmRight) {
                                    val visible = viewModel.asResolver()
                                        .firstFieldOrNull { name = "isVisible" }
                                    if (visible == null) YLog.debug("LockScreenBottomButton -> ViewModel 缺少 isVisible，跳过")
                                    else visible.set(false)
                                }
                            }
                        }
                    }
                }

            //Source OplusFlashlightQuickAffordanceConfig
            "com.oplus.systemui.keyguard.data.quickaffordance.OplusFlashlightQuickAffordanceConfig".toClass()
                .resolve().apply {
                    firstMethod { name = "onTriggered" }.intercept {
                        val original = proceed()
                        // 左侧按钮已移除或未开自动息屏时不干预手电筒触发结果
                        if (rmLeft || !autoCloseScreen) return@intercept original
                        val context = firstFieldOrNull { name = "context"; superclass() }?.of(instance)
                            ?.get<Context>() ?: run {
                            YLog.debug("LockScreenBottomButton -> 未找到 context，跳过自动息屏")
                            return@intercept original
                        }
                        closeScreen(context)
                        original
                    }
                }
        }
    }

    /** OS30 以下的锁屏底部按钮：直接 hook KeyguardBottomAreaView 的图标、可见性与点击逻辑。 */
    object LockScreenBottomButtonV13 : YukiBaseHooker() {

        /** 读取并监听底部按钮配置，并按图标更新、可见性、点击三个入口安装 hook。 */
        override fun onHook() {
            //affordance_magazine
            // 是否移除左下角按钮
            var rmLeft =
                preferences(ModulePrefs).getBoolean("remove_lock_screen_bottom_left_button", false)
            dataChannel.wait<Boolean>("remove_lock_screen_bottom_left_button") { rmLeft = it }
            //affordance_camera
            // 是否移除右下角相机按钮
            var rmRight =
                preferences(ModulePrefs).getBoolean("remove_lock_screen_bottom_right_camera", false)
            dataChannel.wait<Boolean>("remove_lock_screen_bottom_right_camera") { rmRight = it }

            //affordance_flashlight
            // 左下角按钮是否替换为手电筒
            var useFlashLight = preferences(ModulePrefs).getBoolean(
                "lock_screen_bottom_left_button_replace_with_flashlight", false
            )
            dataChannel.wait<Boolean>("lock_screen_bottom_left_button_replace_with_flashlight") {
                useFlashLight = it
            }
            // 手电筒触发后是否自动息屏
            var autoCloseScreen = preferences(ModulePrefs).getBoolean(
                "lock_screen_switch_flashlight_auto_close_screen", false
            )
            dataChannel.wait<Boolean>("lock_screen_switch_flashlight_auto_close_screen") {
                autoCloseScreen = it
            }

            //Source KeyguardBottomAreaView
            "com.android.systemui.statusbar.phone.KeyguardBottomAreaView".toClass().resolve()
                .apply {
                    firstMethod { name = "updateLeftAffordanceIcon" }.hook {
                        after {
                            if (!useFlashLight) return@after
                            // 先让宿主刷新可见性，再按手电筒状态重设图标
                            val updateVisibility =
                                firstMethodOrNull { name = "updateLeftAffordanceVisibility" }
                            if (updateVisibility == null) {
                                YLog.debug("LockScreenBottomButton -> 未找到 updateLeftAffordanceVisibility，跳过")
                                return@after
                            }
                            updateVisibility.of(instance).invoke()
                            val mFlashlightController = firstFieldOrNull { name = "mFlashlightController" }
                                ?.of(instance)?.get()
                            val isEnable = mFlashlightController?.asResolver()
                                ?.firstMethodOrNull { name = "isEnabled" }
                                ?.invoke<Boolean>() ?: false
                            val resId = if (isEnable) R.drawable.affordance_flashlight_on
                            else R.drawable.affordance_flashlight
                            val drawable = safeOfNull {
                                module.resources.getDrawableCompat(resId, null)
                            }
                            // 左侧按钮 View 来自父类，按实例取字段；缺失时跳过图标替换
                            val setImageDrawable = firstFieldOrNull {
                                name = "mLeftAffordanceView"; superclass()
                            }?.of(instance)?.get()?.asResolver()?.firstMethodOrNull {
                                name = "setImageDrawable"
                                parameters(Drawable::class, Boolean::class)
                                superclass()
                            } ?: run {
                                YLog.debug("LockScreenBottomButton -> 未找到左侧按钮 setImageDrawable，跳过")
                                return@after
                            }
                            setImageDrawable.invoke(drawable, !isEnable)
                        }
                    }
                    firstMethod { name = "updateLeftAffordanceVisibility" }.hook {
                        after {
                            // 移除左按钮或替换为手电筒都由这里决定最终可见性
                            if (!rmLeft && !useFlashLight) return@after
                            val view = firstFieldOrNull {
                                name = "mLeftAffordanceView"; superclass()
                            }?.of(instance)?.get<View>() ?: run {
                                YLog.debug("LockScreenBottomButton -> 未找到 mLeftAffordanceView，跳过")
                                return@after
                            }
                            if (rmLeft) {
                                view.isVisible = false
                                return@after
                            }
                            view.isVisible = true
                        }
                    }
                    firstMethod { name = "launchLeftAffordance" }.hook {
                        before {
                            if (!useFlashLight) return@before
                            // 先走宿主原启动逻辑，再按当前手电筒状态取反，最后跳过原方法
                            val baseLaunch = firstMethodOrNull {
                                name = "baseLaunchLeftAffordance"; superclass()
                            }
                            if (baseLaunch == null) {
                                YLog.debug("LockScreenBottomButton -> 未找到 baseLaunchLeftAffordance，放行原实现")
                                return@before
                            }
                            baseLaunch.of(instance).invoke()
                            val mFlashlightController = firstFieldOrNull { name = "mFlashlightController" }
                                ?.of(instance)?.get()
                            val isEnable = mFlashlightController?.asResolver()
                                ?.firstMethodOrNull { name = "isEnabled" }
                                ?.invoke<Boolean>() ?: true
                            mFlashlightController?.asResolver()
                                ?.firstMethodOrNull { name = "setFlashlight" }
                                ?.invoke(!isEnable)
                            val updateIcon = firstMethodOrNull { name = "updateLeftAffordanceIcon" }
                            if (updateIcon == null) {
                                YLog.debug("LockScreenBottomButton -> 未找到 updateLeftAffordanceIcon，图标可能未刷新")
                            } else updateIcon.of(instance).invoke()
                            if (autoCloseScreen) closeScreen(instance<ViewGroup>().context)
                            result = null
                        }
                    }
                    firstMethod { name = "updateCameraVisibility" }.hook {
                        before {
                            if (!rmRight) return@before
                            // 找不到右侧相机视图时放行原实现，避免无意义地跳过宿主刷新
                            val view = firstFieldOrNull {
                                name = "mRightAffordanceView"; superclass()
                            }?.of(instance)?.get<ImageView>() ?: run {
                                YLog.debug("LockScreenBottomButton -> 未找到 mRightAffordanceView，放行原实现")
                                return@before
                            }
                            view.isVisible = false
                            result = null
                        }
                    }
                }
        }
    }
}