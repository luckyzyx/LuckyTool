package com.luckyzyx.luckytool.hook.scopes.systemui

import android.view.View
import androidx.core.view.isVisible
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.hook.utils.FlowUtils
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.getOSVersionCode

/**
 * 移除分离式控制中心底部的设置 / 编辑 / 更多按钮。
 * 运行在 systemui 进程：
 * OS37 及以上加载 SeparateControlCenterButton，OS34~36 加载 SeparateControlCenterButtonV15，
 * 在宿主初始化或资源更新后按开关隐藏对应按钮；
 * 用户开启“移除控制中心设置按钮”开关时，额外加载 RemoveSeparateControlCenterSettingsButton，
 * 把设置入口隐藏判断的返回值替换为恒 true 的 StateFlow。
 */
object RemoveSeparateControlCenterButton : YukiBaseHooker() {
    /** 按系统版本选择按钮隐藏 hooker，并按配置决定是否安装设置入口隐藏 hooker。 */
    override fun onHook() {
        val osCode = getOSVersionCode
        if (osCode >= 37) loadHooker(SeparateControlCenterButton)
        else loadHooker(SeparateControlCenterButtonV15)

        // 设置入口使用独立开关，默认不移除
        if (preferences(ModulePrefs).getBoolean("remove_control_center_settings_button", false)) {
            loadHooker(RemoveSeparateControlCenterSettingsButton)
        }
    }

    /**
     * 隐藏控制中心设置入口。
     * 拦截 OplusSeparateSettingsEntranceInteractor.isHideSettingsEntrance 的返回值，
     * 替换为值为 true 的 StateFlow；运行期取不到宿主类加载器时只记日志并保留原返回值。
     */
    object RemoveSeparateControlCenterSettingsButton : YukiBaseHooker() {
        /** 拦截设置入口隐藏状态判断，返回恒为 true 的 StateFlow。 */
        override fun onHook() {
            //Source OplusSeparateSettingsEntranceInteractor
            "com.oplus.systemui.plugins.qs.quickentrance.domain.interactor.OplusSeparateSettingsEntranceInteractor".toClass()
                .resolve().apply {
                    firstMethod {
                        name = "isHideSettingsEntrance"
                        emptyParameters()
                        returnType = "kotlinx.coroutines.flow.StateFlow"
                    }.hook {
                        before {
                            // 类加载器缺失时不替换结果，让宿主走原判断，避免空指针
                            val classLoader = hostClassLoader
                            if (classLoader == null) {
                                YLog.error("RemoveSeparateControlCenterSettingsButton: hostClassLoader unavailable")
                                return@before
                            }
                            result = FlowUtils(classLoader).let {
                                it.asStateFlow(it.MutableStateFlow(true))
                            }
                        }
                    }
                }
        }
    }

    /**
     * OS37 及以上：隐藏分离式控制中心的编辑与更多按钮。
     * 拦截 OplusQSQuickEntranceComponent 的 onInit 与 updateResource，在回调里按开关隐藏：
     * editBtn / editBtnRedDot 由 remove_control_center_edit_button 控制；
     * moreBtn / moreBtnRedDot 由 remove_control_center_more_button 控制，仅在 OS34~39 处理。
     */
    object SeparateControlCenterButton : YukiBaseHooker() {
        /** 安装初始化与资源更新两处钩子，隐藏编辑/更多按钮及红点。 */
        override fun onHook() {
            val osCode = getOSVersionCode

            val hideEdit =
                preferences(ModulePrefs).getBoolean("remove_control_center_edit_button", false)
            val hideMore =
                preferences(ModulePrefs).getBoolean("remove_control_center_more_button", false)

            //Source OplusQSQuickEntranceComponent
            "com.oplus.systemui.plugins.qs.quickentrance.OplusQSQuickEntranceComponent".toClass()
                .resolve().apply {
                    // 初始化完成后隐藏一次，避免首次显示时闪现按钮
                    firstMethod { name = "onInit" }.hook {
                        after {
                            if (hideEdit) {
                                firstFieldOrNull { name = "editBtn" }?.of(instance)?.get<View>()
                                    ?.apply { isVisible = false }
                                    ?: YLog.error("SeparateControlCenterButton: editBtn not found")
                                firstFieldOrNull { name = "editBtnRedDot" }?.of(instance)?.get<View>()
                                    ?.apply { isVisible = false }
                                    ?: YLog.error("SeparateControlCenterButton: editBtnRedDot not found")
                            }
                            if (osCode in 34..39 && hideMore) {
                                firstFieldOrNull { name = "moreBtn" }?.of(instance)?.get<View>()
                                    ?.apply { isVisible = false }
                                    ?: YLog.error("SeparateControlCenterButton: moreBtn not found")
                                firstFieldOrNull { name = "moreBtnRedDot" }?.of(instance)?.get<View>()
                                    ?.apply { isVisible = false }
                                    ?: YLog.error("SeparateControlCenterButton: moreBtnRedDot not found")
                            }
                        }
                    }
                    // 资源变化后宿主会重新显示按钮，需要再隐藏一次
                    firstMethod { name = "updateResource" }.hook {
                        after {
                            if (hideEdit) {
                                firstFieldOrNull { name = "editBtn" }?.of(instance)?.get<View>()
                                    ?.apply { isVisible = false }
                                    ?: YLog.error("SeparateControlCenterButton: editBtn not found")
                                firstFieldOrNull { name = "editBtnRedDot" }?.of(instance)?.get<View>()
                                    ?.apply { isVisible = false }
                                    ?: YLog.error("SeparateControlCenterButton: editBtnRedDot not found")
                            }
                            if (osCode in 34..39 && hideMore) {
                                firstFieldOrNull { name = "moreBtn" }?.of(instance)?.get<View>()
                                    ?.apply { isVisible = false }
                                    ?: YLog.error("SeparateControlCenterButton: moreBtn not found")
                                firstFieldOrNull { name = "moreBtnRedDot" }?.of(instance)?.get<View>()
                                    ?.apply { isVisible = false }
                                    ?: YLog.error("SeparateControlCenterButton: moreBtnRedDot not found")
                            }
                        }
                    }
                }
        }
    }

    /**
     * OS34~36：隐藏 OplusQSBottomViewController 底部的编辑与更多按钮。
     * 拦截 init，初始化后按开关隐藏 editBtn 与 moreBtn。
     */
    object SeparateControlCenterButtonV15 : YukiBaseHooker() {
        /** 安装初始化钩子，按开关隐藏底部编辑与更多按钮。 */
        override fun onHook() {
            val hideEdit =
                preferences(ModulePrefs).getBoolean("remove_control_center_edit_button", false)
            val hideMore =
                preferences(ModulePrefs).getBoolean("remove_control_center_more_button", false)

            //Source OplusQSBottomViewController
            "com.oplus.systemui.plugins.qs.bottom.OplusQSBottomViewController".toClass().resolve()
                .apply {
                    firstMethod { name = "init" }.hook {
                        after {
                            if (hideEdit) {
                                firstFieldOrNull { name = "editBtn" }?.of(instance)?.get<View>()
                                    ?.apply { isVisible = false }
                                    ?: YLog.error("SeparateControlCenterButtonV15: editBtn not found")
                            }
                            if (hideMore) {
                                firstFieldOrNull { name = "moreBtn" }?.of(instance)?.get<View>()
                                    ?.apply { isVisible = false }
                                    ?: YLog.error("SeparateControlCenterButtonV15: moreBtn not found")
                            }
                        }
                    }
                }
        }
    }
}