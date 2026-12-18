package com.luckyzyx.luckytool.hook.scopes.systemui

import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.VariousClass
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.hookAll
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.hook.globals.HookGlobalFeatureConfig
import com.luckyzyx.luckytool.hook.globals.HookGlobalFeatureProvider
import com.luckyzyx.luckytool.hook.globals.HookGlobalSystemProperties
import com.luckyzyx.luckytool.utils.A13
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.SDK
import com.luckyzyx.luckytool.utils.getOSVersionCode
import org.luckypray.dexkit.DexKitBridge

/**
 * SystemUI 功能开关总入口，运行在 SystemUI 进程。
 * 按系统版本加载全局功能配置、系统属性、FeatureProvider 以及各版本 FeatureOption/FeatureFlag 子 hooker；
 * 每个子 hooker 只负责开关某一项功能，缺失的宿主方法用 OrNull 查询并放行原实现。
 * @property dexKitBridge 只在 onHook 期间有效的 DexKit 桥，传递给 HookGlobalFeatureProvider 使用
 */
class HookSystemUIFeature(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

    companion object {
        /** 跨子 hooker 的配置变更回调：由 HookFlavorOneFeature 设置，HookFeatureOption 在瓦数配置变化时转发 */
        var callback: ((key: String, value: Any) -> Unit)? = null
    }

    /** 按系统版本加载各功能子 hooker；FeatureFlags 在新版本已移除，对应入口暂时禁用。 */
    override fun onHook() {
        val osCode = getOSVersionCode


        loadHooker(HookGlobalFeatureConfig)
        loadHooker(HookGlobalSystemProperties)
        loadHooker(HookGlobalFeatureProvider(dexKitBridge))

        loadHooker(HookFeatureOption)
//        if (osCode >= 34) loadHooker(HookFeatureFlags)
        // 状态栏 FeatureOption 在 C14/OS34 之后换了实现，只在老版本加载
        if (osCode < 34) loadHooker(HookStatusBarFeature)
        loadHooker(HookFlavorOneFeature)
        if (osCode >= 30) loadHooker(HookVolumeFeatureOption)
        if (osCode >= 31) loadHooker(HookQSFeatureOption)
    }

    /**
     * 通用 FeatureOption 开关：控制音量键位置、锁屏充电瓦数、WARP 充电器样式、
     * 控制中心“我的设备”入口以及强制显示时钟样式选项。
     */
    private object HookFeatureOption : YukiBaseHooker() {
        /** 读取开关配置并逐项 hook FeatureOption 的布尔判断方法，方法缺失时跳过。 */
        override fun onHook() {
            //音量条位置
            val volumePosition =
                preferences(ModulePrefs).getString("set_volume_bar_display_position", "0")
            //锁屏充电显示瓦数
            var showWattage =
                preferences(ModulePrefs).getBoolean("force_lock_screen_charging_show_wattage", false)
            dataChannel.wait<Boolean>("force_lock_screen_charging_show_wattage") {
                showWattage = it
                callback?.invoke("force_lock_screen_charging_show_wattage", it)
            }
            //WARP充电器样式
            var warpCharge =
                preferences(ModulePrefs).getString("set_lock_screen_warp_charging_style", "0")
            dataChannel.wait<String>("set_lock_screen_warp_charging_style") { warpCharge = it }
            //移除我的设备
            val removeMyDevice =
                preferences(ModulePrefs).getBoolean("remove_control_center_mydevice", false)
            //强制显示时钟样式选项
            val forceDisplayClockStyle =
                preferences(ModulePrefs).getBoolean("force_display_clock_style_options", false)

            //Source FeatureOption
            "com.oplusos.systemui.common.feature.FeatureOption".toClass().resolve().apply {
                //C13 C14
                firstMethodOrNull { name = "isOplusVolumeKeyInRight" }?.hook {
                    before {
                        // 按配置强制音量键在左(false)/右(true)，跟随系统时不干预原结果
                        when (volumePosition) {
                            "1" -> result = false
                            "2" -> result = true
                        }
                    }
                }
                //C13
                firstMethodOrNull { name = "isSupportShowWattage" }?.intercept { if (warpCharge == "2" && showWattage) true else proceed() }
                //C12 C13
                if (SDK == A13) {
                    firstMethodOrNull { name = "isUseWarpCharge" }?.hook {
                        before {
                            when (warpCharge) {
                                "1" -> result = true
                                "2" -> result = false
                            }
                        }
                    }
                }
                //C13 C14
                firstMethodOrNull { name = "isSupportMyDevice" }?.intercept { if (removeMyDevice) false else proceed() }
                //C12
                if (SDK < A13) {
                    firstMethodOrNull { name = "isSupportLandClock" }?.intercept { if (forceDisplayClockStyle) true else proceed() }
                }
            }
        }
    }

    /**
     * 状态栏 FeatureOption（老版本）：在 loadAppFeature 完成后打开实验性信号 UI 开关，
     * 用于隐藏未激活 SIM 的信号标签。
     */
    private object HookStatusBarFeature : YukiBaseHooker() {
        /** 读取隐藏未激活信号标签配置，并在宿主加载特性后写入对应字段。 */
        override fun onHook() {
            //隐藏未使用信号标签 config_isSystemUiExpSignalUi
            val hideSignalLabels =
                preferences(ModulePrefs).getBoolean("hide_inactive_signal_labels_gen2x2", false)

            //Source StatusBarFeatureOption
            VariousClass(
                "com.oplusos.systemui.statusbar.feature.StatusBarFeatureOption", //C13
                "com.oplusos.systemui.common.feature.StatusBarFeatureOption" //C14 C15
            ).toClass().resolve().apply {
                firstMethod { name = "loadAppFeature" }.hook {
                    after {
                        if (hideSignalLabels) {
                            // 字段缺失只记日志跳过，避免在宿主加载特性后抛异常
                            val field = firstFieldOrNull { name = "isSystemUiExpSignalUi" }
                            if (field == null) YLog.debug("HookSystemUIFeature -> 未找到 isSystemUiExpSignalUi，跳过")
                            else field.set(true)
                        }
                    }
                }
            }
        }
    }

    /**
     * Realme/C14 风格功能开关：控制控制中心全局搜索按钮、锁屏充电瓦数与
     * 应用专属媒体音量，并刷新跨 hooker 的瓦数配置回调。
     */
    private object HookFlavorOneFeature : YukiBaseHooker() {
        /** 读取配置并 hook FlavorOneFeatureOption 的开关方法；缺失的方法逐个跳过。 */
        override fun onHook() {
            //全局搜索按钮
            val searchBtnMode =
                preferences(ModulePrefs).getString("set_control_center_search_button_mode", "0")
            //锁屏充电显示瓦数
            var showWattage =
                preferences(ModulePrefs).getBoolean("force_lock_screen_charging_show_wattage", false)
            //应用专属媒体音量
            val specificVolume =
                preferences(ModulePrefs).getBoolean("enable_app_specific_media_volume", false)

            // 让 HookFeatureOption 的 dataChannel 更新能同步到这里，保持两处瓦数开关状态一致
            callback = { key: String, value: Any ->
                when (key) {
                    "force_lock_screen_charging_show_wattage" -> showWattage = value as Boolean
                }
            }

            //Source FlavorOneFeatureOption
            "com.oplusos.systemui.common.feature.FlavorOneFeatureOption".toClass().resolve().apply {
                firstMethodOrNull { name = "isSupportSearch" }?.hook {
                    before {
                        when (searchBtnMode) {
                            "1" -> result = true
                            "2" -> result = false
                        }
                    }
                }
                //C14 Realme
                firstMethodOrNull { name = "isShowChargingWattage" }?.intercept { if (showWattage) true else proceed() }
                //C13.1 C14.0
                firstMethodOrNull { name = "isFlavorOneMultiMediaDevice" }?.intercept { if (specificVolume) true else proceed() }
            }
        }
    }

    /**
     * 音量条 FeatureOption（SDK 30+）：控制音量对话框背景模糊的禁用状态，
     * 自定义透明度开启后放行/覆写相应的模糊开关。
     */
    private object HookVolumeFeatureOption : YukiBaseHooker() {
        /** 读取并监听音量对话框透明度配置，hook 音量模糊相关的判断方法。 */
        override fun onHook() {
            //音量对话框背景透明度
            var volumeBlur =
                preferences(ModulePrefs).getInt("custom_volume_dialog_background_transparency", -1)
            dataChannel.wait<Int>("custom_volume_dialog_background_transparency") {
                volumeBlur = it
            }

            //Source VolumeFeatureOption
            "com.oplusos.systemui.common.feature.VolumeFeatureOption".toClass().resolve().apply {
                firstMethodOrNull { name = "isVolumeBlurDisabled" }?.intercept { if (volumeBlur > -1) false else proceed() }
                //C17 移除 isVolumeBlurDisabled，改由 VolumeMaterialCapability.resolveBlurDisabled 判断：
                //低模糊等级且未开启动态模糊时禁用模糊（超级省电仍禁用）
                firstMethodOrNull { name = "isVolumeDynamicBlurEnable" }?.intercept { if (volumeBlur > -1) true else proceed() }
            }
        }
    }

    /**
     * 控制中心 FeatureOption（SDK 31+）：按模块设置强制控制中心音量条显示或隐藏。
     */
    private object HookQSFeatureOption : YukiBaseHooker() {
        /** 读取音量条模式并在 QSFeatureOption 上拦截对应的布尔判断。 */
        override fun onHook() {
            //自定义控制中心音量条模式
            val volumnSeekbarMode =
                preferences(ModulePrefs).getString("set_control_center_volume_seekbar_mode", "0")

            //Source QSFeatureOption
            "com.oplusos.systemui.common.feature.QSFeatureOption".toClass().resolve().apply {
                firstMethodOrNull { name = "isSupportVolumeSeekBar" }?.intercept {
                    when (volumnSeekbarMode) {
                        "1" -> true
                        "2" -> false
                        else -> proceed()
                    }
                }
            }
        }
    }

    /**
     * 宿主 FeatureFlags 调试入口（当前未加载）：遍历 isEnabled 的所有重载读取 flag 名称与命名空间，
     * 仅用于调试日志与按 flag 名覆写返回值。
     */
    private object HookFeatureFlags : YukiBaseHooker() {
        /** 在 FeatureFlagsClassicRelease.isEnabled 的 after 中读取 flag 的 name/namespace 供调试。 */
        override fun onHook() {
            //Source FeatureFlagsClassicRelease
            "com.android.systemui.flags.FeatureFlagsClassicRelease".toClass().resolve().apply {
                method {
                    name = "isEnabled"
                    parameterCount = 1
                    returnType = Boolean::class
                }.hookAll {
                    after {
                        val flag = firstArg().get() ?: return@after
                        // 运行期回调内用 OrNull 查询 flag 字段，缺失时仅记录日志并放行
                        val nameField = flag.asResolver().firstFieldOrNull { name = "name" }
                        val namespaceField = flag.asResolver().firstFieldOrNull { name = "namespace" }
                        if (nameField == null || namespaceField == null) {
                            YLog.debug("HookSystemUIFeature -> FeatureFlag 缺少 name/namespace 字段，跳过")
                            return@after
                        }
                        val key = nameField.get<String>()
                        val namespace = namespaceField.get<String>()
//                        YLog.debug("${method.name}(${method.parameterTypes.firstOrNull()?.simpleName}) -> $key | $namespace : $result")
//                        when (key) {
//                            "charging_ripple" -> result = true
//                        }
                    }
                }
            }
        }
    }
}