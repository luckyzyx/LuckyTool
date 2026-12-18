package com.luckyzyx.luckytool.hook.scopes.systemui

import android.telephony.SubscriptionManager
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.VariousClass
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.hook.utils.FlowUtils
import com.luckyzyx.luckytool.utils.A13
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.SDK
import com.luckyzyx.luckytool.utils.getOSVersionCode

/**
 * 状态栏移动数据图标的显示控制（上下行箭头、网络类型、副卡无网络、无 SIM / 无服务）。
 *
 * SystemUI 进程内按 ColorOS 版本选择实现：API 34+ 走 Flow 状态流所在的 [MobileDataIcon]，
 * API 23~33 走 [MobileDataIconV14]，更早版本走 [MobileDataIconV120]。
 */
object MobileDataIconRelated : YukiBaseHooker() {
    /** 日志前缀，统一标记移动数据图标 hook 的定位失败与回退信息。 */
    private const val TAG = "MobileDataIconRelated"

    /** 模块入口：按系统版本装载对应的移动数据图标 hooker。 */
    override fun onHook() {
        val osCode = getOSVersionCode
        when (osCode) {
            in 34..Int.MAX_VALUE -> loadHooker(MobileDataIcon)
            in 23..33 -> loadHooker(MobileDataIconV14)
            else -> loadHooker(MobileDataIconV120)
        }
    }

    /** API 34+ 的移动数据图标实现：宿主状态流在 ViewModel 里，按需替换状态流返回值或隐藏无网络卡片图标。 */
    object MobileDataIcon : YukiBaseHooker() {
        /** 读取开关并挂移动数据图标 ViewModel、无服务图标隐藏的 hook。 */
        override fun onHook() {
//            val removeIcon = preferences(ModulePrefs).getBoolean("remove_mobile_data_icon", false)
            val removeInout = preferences(ModulePrefs).getBoolean("remove_mobile_data_inout", false)
            val removeType = preferences(ModulePrefs).getBoolean("remove_mobile_data_type", false)
            val hideNonNetwork = preferences(ModulePrefs).getBoolean("hide_non_network_card_icon", false)
            var hideNoSS = preferences(ModulePrefs).getBoolean("hide_nosim_noservice", false)
            dataChannel.wait<Boolean>("hide_nosim_noservice") { hideNoSS = it }

            //Source OplusMobileIconViewModel
            "com.oplus.systemui.statusbar.pipeline.mobile.ui.viewmodel.OplusMobileIconViewModel".toClass()
                .resolve().apply {
                    if (removeInout) {
                        firstMethod { name = "getMobileActivityResId" }.hook {
                            before {
                                // 用恒定 0 的状态流替换上下行箭头资源；ClassLoader 或状态流构造失败则保留原值
                                val loader = hostClassLoader
                                if (loader == null) {
                                    YLog.error("$TAG: hostClassLoader unavailable, skip removeInout")
                                    return@before
                                }
                                result = FlowUtils(loader).let {
                                    val mutableStateFlow = it.MutableStateFlow(0) ?: return@before
                                    it.asStateFlow(mutableStateFlow) ?: return@before
                                }
                            }
                        }
                    }
                    if (removeType) {
                        firstMethod { name = "getNetworkTypeIcon" }.hook {
                            before {
                                // 用空状态流替换网络类型图标；构造失败则保留原值
                                val loader = hostClassLoader
                                if (loader == null) {
                                    YLog.error("$TAG: hostClassLoader unavailable, skip removeType")
                                    return@before
                                }
                                result = FlowUtils(loader).let {
                                    val mutableStateFlow =
                                        it.MutableStateFlow(null) ?: return@before
                                    it.asStateFlow(mutableStateFlow) ?: return@before
                                }
                            }
                        }
                    }
                    if (hideNonNetwork) {
                        firstMethod {
                            name = "isVisible"
                            returnType = "kotlinx.coroutines.flow.StateFlow"
                        }.hook {
                            after {
                                // 仅在宿主原本可见时，把可见性改写为「是否默认数据卡」
                                val res = result ?: return@after
                                val loader = hostClassLoader
                                if (loader == null) {
                                    YLog.error("$TAG: hostClassLoader unavailable, skip hideNonNetwork")
                                    return@after
                                }
                                val originalValue = FlowUtils(loader).getValue<Boolean>(res) ?: false
                                if (!originalValue) return@after

                                // subscriptionId 缺失时无法判断默认数据卡，保留宿主原状态流
                                val subId = runCatching {
                                    firstFieldOrNull { name = "subscriptionId" }?.of(instance)
                                        ?.get<Int>()
                                }.getOrNull()
                                if (subId == null) {
                                    YLog.error("$TAG: subscriptionId not found, skip hideNonNetwork")
                                    return@after
                                }
                                val localSubId = SubscriptionManager.getDefaultDataSubscriptionId()
                                result = FlowUtils(loader).let {
                                    val mutableStateFlow = it.MutableStateFlow(subId == localSubId)
                                        ?: return@after
                                    it.asStateFlow(mutableStateFlow) ?: return@after
                                }
                            }
                        }
                    }
                }

            //Source MobileIconViewModel
            "com.android.systemui.statusbar.pipeline.mobile.ui.viewmodel.MobileIconViewModel".toClass()
                .resolve().apply {
                    if (hideNonNetwork) {
                        firstMethod {
                            name = "isVisible"
                            returnType = "kotlinx.coroutines.flow.StateFlow"
                        }.hook {
                            after {
                                // 与 OplusMobileIconViewModel 相同：仅隐藏非默认数据卡的可见状态
                                val res = result ?: return@after
                                val loader = hostClassLoader
                                if (loader == null) {
                                    YLog.error("$TAG: hostClassLoader unavailable, skip hideNonNetwork")
                                    return@after
                                }
                                val originalValue = FlowUtils(loader).getValue<Boolean>(res) ?: false
                                if (!originalValue) return@after
                                val subId = runCatching {
                                    firstFieldOrNull { name = "subscriptionId" }?.of(instance)
                                        ?.get<Int>()
                                }.getOrNull()
                                if (subId == null) {
                                    YLog.error("$TAG: subscriptionId not found, skip hideNonNetwork")
                                    return@after
                                }
                                val localSubId = SubscriptionManager.getDefaultDataSubscriptionId()
                                result = FlowUtils(loader).let {
                                    val mutableStateFlow = it.MutableStateFlow(subId == localSubId)
                                        ?: return@after
                                    it.asStateFlow(mutableStateFlow) ?: return@after
                                }
                            }
                        }
                    }
                }

            //Source LocationBasedMobileViewModel
            "com.android.systemui.statusbar.pipeline.mobile.ui.viewmodel.LocationBasedMobileViewModel".toClass()
                .resolve().apply {
                    if (hideNonNetwork) {
                        firstMethod {
                            name = "isVisible"
                            returnType = "kotlinx.coroutines.flow.StateFlow"
                        }.hook {
                            after {
                                // 基于位置的移动网络卡片同样只保留默认数据卡可见
                                val res = result ?: return@after
                                val loader = hostClassLoader
                                if (loader == null) {
                                    YLog.error("$TAG: hostClassLoader unavailable, skip hideNonNetwork")
                                    return@after
                                }
                                val originalValue = FlowUtils(loader).getValue<Boolean>(res) ?: false
                                if (!originalValue) return@after
                                val subId = runCatching {
                                    firstFieldOrNull { name = "subscriptionId" }?.of(instance)
                                        ?.get<Int>()
                                }.getOrNull()
                                if (subId == null) {
                                    YLog.error("$TAG: subscriptionId not found, skip hideNonNetwork")
                                    return@after
                                }
                                val localSubId = SubscriptionManager.getDefaultDataSubscriptionId()
                                result = FlowUtils(loader).let {
                                    val mutableStateFlow = it.MutableStateFlow(subId == localSubId)
                                        ?: return@after
                                    it.asStateFlow(mutableStateFlow) ?: return@after
                                }
                            }
                        }
                    }
                }

            //Source OplusStatusBarSignalPolicy
            "com.oplus.systemui.statusbar.phone.signal.OplusStatusBarSignalPolicy".toClass()
                .resolve().apply {
                    (firstMethodOrNull {
                        name = "updateSlotIconVisibility"
                        parameterCount { it in 3..4 }
                    } ?: firstMethod {
                        name { it.contains("updateSlotIconVisibility") }
                        parameterCount { it in 3..4 }
                    }).hook {
                        before {
                            if (!hideNoSS) return@before
                            val keys = args.filterIsInstance<String>()
                            if (keys.contains("nosim_all")) {
                                // 找到 slot 下标所在的 Int 参数并置 0；参数结构不符时跳过，避免 arg(-1) 抛错
                                val index = args.indexOfFirst { it is Int }
                                if (index >= 0) arg(index).set(0)
                                else YLog.error("$TAG: nosim_all Int arg not found, skip")
                            }
                        }
                    }
                }
        }
    }

    /** API 23~33 的移动数据图标实现：直接操作状态栏移动网络视图的可见性字段。 */
    object MobileDataIconV14 : YukiBaseHooker() {
        /** 读取开关与实时偏好，挂移动网络视图状态更新与无 SIM 图标隐藏的 hook。 */
        override fun onHook() {
            //        val removeIcon = preferences(ModulePrefs).getBoolean("remove_mobile_data_icon", false)
            val removeInout = preferences(ModulePrefs).getBoolean("remove_mobile_data_inout", false)
            val removeType = preferences(ModulePrefs).getBoolean("remove_mobile_data_type", false)
            var hideNonNetwork = preferences(ModulePrefs).getBoolean("hide_non_network_card_icon", false)
            dataChannel.wait<Boolean>("hide_non_network_card_icon") { hideNonNetwork = it }
            var hideNoSS = preferences(ModulePrefs).getBoolean("hide_nosim_noservice", false)
            dataChannel.wait<Boolean>("hide_nosim_noservice") { hideNoSS = it }

            //Source OplusStatusBarMobileViewExImpl -> initView
            VariousClass(
                "com.oplusos.systemui.statusbar.OplusStatusBarMobileView", //C12.1
                "com.oplus.systemui.statusbar.phone.signal.OplusStatusBarMobileViewExImpl" //C13
            ).toClass().resolve().apply {
                firstMethod { name = "initViewState" }.hook {
                    after {
                        // 运行期回调里所有查找都用 *OrNull 并包一层 runCatching，缺失时保留宿主状态
                        runCatching {
                            if (hideNonNetwork) {
                                val state = runCatching { firstArg().get() }.getOrNull()
                                val subId = state?.asResolver()
                                    ?.firstFieldOrNull { name = "subId" }?.get<Int>()
                                val subId2 = SubscriptionManager.getDefaultDataSubscriptionId()
                                firstFieldOrNull { name = "mMobileGroup" }?.of(instance)
                                    ?.get<ViewGroup>()?.isVisible = subId == subId2
                            }
//                    if (removeIcon) field { name = "mMobileGroup" }.get(instance)
//                        .cast<ViewGroup>()?.isVisible = false
                            if (removeInout) firstFieldOrNull { name = "mDataActivity" }?.of(instance)
                                ?.get<View>()?.isVisible = false
                            if (removeType) firstFieldOrNull {
                                name = "mMobileType"
                                if (SDK < A13) superclass()
                            }?.of(instance)?.get<View>()?.isVisible = false
                        }.onFailure { YLog.error("$TAG: initViewState after hook failed", it) }
                    }
                }
                firstMethod {
                    name { it.startsWith("update") && it.endsWith("State") }
                }.hook {
                    after {
                        // 每次状态更新后重新应用同样的隐藏规则
                        runCatching {
                            if (hideNonNetwork) {
                                val state = runCatching { firstArg().get() }.getOrNull()
                                val subId = state?.asResolver()
                                    ?.firstFieldOrNull { name = "subId" }?.get<Int>()
                                val subId2 = SubscriptionManager.getDefaultDataSubscriptionId()
                                firstFieldOrNull { name = "mMobileGroup" }?.of(instance)
                                    ?.get<ViewGroup>()?.isVisible = subId == subId2
                            }
//                    if (removeIcon) field { name = "mMobileGroup" }.get(instance)
//                        .cast<ViewGroup>()?.isVisible = false
                            if (removeInout) firstFieldOrNull { name = "mDataActivity" }?.of(instance)
                                ?.get<View>()?.isVisible = false
                            if (removeType) firstFieldOrNull {
                                name = "mMobileType"
                                if (SDK < A13) superclass()
                            }?.of(instance)?.get<View>()?.isVisible = false
                        }.onFailure { YLog.error("$TAG: updateState after hook failed", it) }
                    }
                }
            }

            //Source OplusStatusBarSignalPolicyExImpl
            VariousClass(
                "com.oplusos.systemui.ext.StatusBarSignalPolicyExt", //C12.1
                "com.oplus.systemui.statusbar.phone.signal.OplusStatusBarSignalPolicyExImpl" //C13
            ).toClass().resolve().apply {
                firstMethod { name = "setNoSims"; parameterCount = 3 }.hook {
                    after {
                        // 无 SIM / 无服务时隐藏对应图标；依赖缺失只记日志并保留宿主结果
                        runCatching {
                            if (!hideNoSS) return@runCatching
                            val iconController = runCatching {
                                firstMethodOrNull { name = "getIconController" }?.of(instance)?.invoke()
                            }.getOrNull() ?: firstFieldOrNull { name = "iconController" }
                                ?.of(instance)?.get()
                            if (iconController == null) {
                                YLog.error("$TAG: iconController not found, skip setNoSims")
                                return@runCatching
                            }
                            val slotNoSim = firstFieldOrNull { name = "slotNoSim" }?.of(instance)
                                ?.get<String>()
                            if (slotNoSim == null) {
                                YLog.error("$TAG: slotNoSim not found, skip setNoSims")
                                return@runCatching
                            }
                            iconController.asResolver().apply {
                                firstMethodOrNull {
                                    name = "setIconVisibility"
                                    firstMethodOrNull { name = "setIconVisibility" } ?: superclass()
                                }?.invoke(slotNoSim, false) ?: YLog.error(
                                    "$TAG: setIconVisibility not found, skip setNoSims"
                                )
                            }
                        }.onFailure { YLog.error("$TAG: setNoSims after hook failed", it) }
                    }
                }
            }
        }
    }

    /** API 23 以下的移动数据图标实现：直接读取 `mState` 并操作状态栏移动网络视图字段。 */
    object MobileDataIconV120 : YukiBaseHooker() {
        /** 读取开关与实时偏好，挂 StatusBarMobileView 状态更新与 SignalClusterView 无 SIM 隐藏的 hook。 */
        override fun onHook() {
//        val removeIcon = preferences(ModulePrefs).getBoolean("remove_mobile_data_icon", false)
            val removeInout = preferences(ModulePrefs).getBoolean("remove_mobile_data_inout", false)
            val removeType = preferences(ModulePrefs).getBoolean("remove_mobile_data_type", false)
            var hideNonNetwork = preferences(ModulePrefs).getBoolean("hide_non_network_card_icon", false)
            dataChannel.wait<Boolean>("hide_non_network_card_icon") { hideNonNetwork = it }
            var hideNoSS = preferences(ModulePrefs).getBoolean("hide_nosim_noservice", false)
            dataChannel.wait<Boolean>("hide_nosim_noservice") { hideNoSS = it }

            //Source StatusBarMobileView
            "com.android.systemui.statusbar.StatusBarMobileView".toClass().resolve().apply {
                firstMethod { name = "initViewState" }.hook {
                    after {
                        // 初始化后按当前偏好设置图标可见性，依赖缺失只记日志
                        runCatching {
                            if (hideNonNetwork) {
                                val state = firstFieldOrNull { name = "mState" }?.of(instance)?.get()
                                val subId = state?.asResolver()
                                    ?.firstFieldOrNull { name = "subId" }?.get<Int>()
                                val subId2 = SubscriptionManager.getDefaultDataSubscriptionId()
                                firstFieldOrNull { name = "mMobileGroup" }?.of(instance)
                                    ?.get<ViewGroup>()?.isVisible = subId == subId2
                            }
//                    if (removeIcon) field { name = "mMobileGroup" }.get(instance)
//                        .cast<ViewGroup>()?.isVisible = false
                            if (removeInout) firstFieldOrNull { name = "mInoutContainer" }
                                ?.of(instance)?.get<View>()?.isVisible = false
                            if (removeType) firstFieldOrNull { name = "mMobileType" }
                                ?.of(instance)?.get<View>()?.isVisible = false
                        }.onFailure { YLog.error("$TAG: V120 initViewState after hook failed", it) }
                    }
                }
                firstMethod { name = "updateState" }.hook {
                    after {
                        // 状态更新后按同样规则刷新图标可见性
                        runCatching {
                            if (hideNonNetwork) {
                                val state = firstFieldOrNull { name = "mState" }?.of(instance)?.get()
                                val subId = state?.asResolver()
                                    ?.firstFieldOrNull { name = "subId" }?.get<Int>()
                                val subId2 = SubscriptionManager.getDefaultDataSubscriptionId()
                                firstFieldOrNull { name = "mMobileGroup" }?.of(instance)
                                    ?.get<ViewGroup>()?.isVisible = subId == subId2
                            }
//                    if (removeIcon) field { name = "mMobileGroup" }.get(instance)
//                        .cast<ViewGroup>()?.isVisible = false
                            if (removeInout) firstFieldOrNull { name = "mInoutContainer" }
                                ?.of(instance)?.get<View>()?.isVisible = false
                            if (removeType) firstFieldOrNull { name = "mMobileType" }
                                ?.of(instance)?.get<View>()?.isVisible = false
                        }.onFailure { YLog.error("$TAG: V120 updateState after hook failed", it) }
                    }
                }
            }

            //Source SignalClusterView
            "com.oplusos.systemui.statusbar.widget.SignalClusterView".toClass().resolve().apply {
                firstMethod { name = "updateNoSimView" }.hook {
                    after {
                        // 隐藏无 SIM 视图；找不到视图或动画方法时跳过，不让异常逃逸
                        runCatching {
                            if (!hideNoSS) return@runCatching
                            val mNoSims = firstFieldOrNull { name = "mNoSims" }?.of(instance)
                                ?.get<View>() ?: run {
                                YLog.error("$TAG: mNoSims not found, skip updateNoSimView")
                                return@runCatching
                            }
                            val animateHide = firstMethodOrNull { name = "animateHide" }
                            if (animateHide == null) {
                                YLog.error("$TAG: animateHide not found, skip updateNoSimView")
                                return@runCatching
                            }
                            animateHide.copy().of(instance).invoke(mNoSims, 8)
                        }.onFailure { YLog.error("$TAG: updateNoSimView after hook failed", it) }
                    }
                }
            }
        }
    }
}