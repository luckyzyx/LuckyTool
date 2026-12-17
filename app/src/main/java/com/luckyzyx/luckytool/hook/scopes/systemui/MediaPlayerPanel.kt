package com.luckyzyx.luckytool.hook.scopes.systemui

import android.annotation.SuppressLint
import android.content.res.Resources
import android.widget.ImageButton
import android.widget.LinearLayout
import androidx.core.view.isVisible
import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.VariousClass
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.hook.utils.sysui.DependencyUtils
import com.luckyzyx.luckytool.hook.utils.sysui.MediaPlayerDataUtils
import com.luckyzyx.luckytool.utils.A13
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.SDK
import com.luckyzyx.luckytool.utils.safeOfNull

/**
 * 媒体播放器在控制中心 / 锁屏上的显示方式与切换按钮。
 *
 * SystemUI 进程内使用：按宿主是否存在 `setMediaMode` 区分新旧媒体容器，
 * 选择显示模式 hooker；A13 且开启强制开关按钮时再挂媒体输出按钮的 hook。
 */
object MediaPlayerPanel : YukiBaseHooker() {
    /** 日志前缀，统一标记媒体面板 hook 的定位失败与回退信息。 */
    private const val TAG = "MediaPlayerPanel"

    /** 模块入口：按宿主媒体容器结构选择显示模式实现，并按需装载强制媒体切换按钮 hook。 */
    override fun onHook() {
        //自动显示媒体播放器
        // 新版容器带 setMediaMode，可直接按偏好隐藏/显示；旧容器只能常驻后再调整参数
        val isAutoDisplay = VariousClass(
            "com.oplusos.systemui.qs.OplusQSTileMediaContainer", //C13.1
            "com.oplus.systemui.qs.OplusQSTileMediaContainer" //C14
        ).toClassOrNull()?.let {
            it.resolve().firstMethodOrNull { name = "setMediaMode" } != null
        } ?: true

        if (isAutoDisplay) loadHooker(MediaPlayerDisplayMode)
        else loadHooker(MediaPlayerDisplayModePermanent)

        //强制开启媒体切换按钮
        if (preferences(ModulePrefs).getBoolean("force_enable_media_toggle_button", false)) {
            if (SDK == A13) loadHooker(ForceEnableMediaToggleButton)
        }
    }

    /** 新版媒体容器的显示模式：只把期望状态推给媒体模式监听器，必要时改容器的显示参数。 */
    object MediaPlayerDisplayMode : YukiBaseHooker() {
        /** 读取并监听显示模式偏好，按宿主版本走轮播控制器或新控制器两条路径安装 hook。 */
        override fun onHook() {
            var mode = preferences(ModulePrefs).getString("set_media_player_display_mode", "0")
            dataChannel.wait<String>("set_media_player_display_mode") { mode = it }

            //期望状态：null 表示不干预原实现
            fun wishStatus(): Boolean? = when (mode) {
                "1" -> true
                "2" -> false
                "3" -> safeOfNull { getMediaData() != null }
                else -> null
            }

            //把期望状态补推给媒体模式监听器：宿主自己只在 无媒体↔有媒体 翻转时才回调
            fun callbackWish(listener: Any?) {
                val status = wishStatus() ?: return
                listener?.asResolver()?.firstMethodOrNull { name = "onChanged" }?.invoke(status)
            }

            //Source OplusQsMediaCarouselController（C13.0~C16）
            //该类存在时沿用「只把期望状态推给监听器」的老路径：C13~C16 上验证过的就是这条，不要额外去改容器参数
            val carousel =
                "com.oplus.systemui.qs.media.OplusQsMediaCarouselController".toClassOrNull()
            if (carousel != null) {
                carousel.resolve().apply {
                    firstMethodOrNull { name = "setCurrentMediaData" }?.intercept {
                        val original = proceed()
                        // proceed 后再推状态，用宿主更新完的数据触发监听器
                        callbackWish(
                            firstFieldOrNull { name = "mediaModeChangeListener" }?.of(instance)?.get()
                        )
                        original
                    }
                    firstMethodOrNull { name = "setMediaModeChangeListener" }?.intercept {
                        val original = proceed()
                        // 新监听器注册完立刻补推当前期望状态
                        callbackWish(firstArg())
                        original
                    }
                }
                return
            }

            //Source OplusQsMediaControllerExImpl（C17）：取代上面的类，注册监听时会立刻回调一次当前状态
            //走到这里说明宿主已经没有 carousel 了（C17+），容器侧不会再被监听器正确驱动，只能自己兜
            val controller =
                "com.oplus.systemui.qs.media.OplusQsMediaControllerExImpl".toClassOrNull()
            if (controller == null) {
                YLog.error("$TAG: OplusQsMediaControllerExImpl not found, media mode listener unhooked")
            } else controller.resolve().apply {
                firstMethodOrNull { name = "setMediaModeChangeListener" }?.intercept {
                    val original = proceed()
                    // 新控制器同样在注册后补推期望状态
                    callbackWish(firstArg())
                    original
                }
            }

            //容器侧的最终开关，只改参数不接管实现
            /** 在候选类中找第一个存在的并拦截 [methodName]：按期望状态改写第一个布尔参数，取不到期望状态就原样放行。 */
            fun hookMediaPanelShown(classNames: List<String>, methodName: String) {
                val resolver = classNames.firstNotNullOfOrNull { it.toClassOrNull() }?.resolve()
                    ?.firstMethodOrNull { name = methodName }
                if (resolver == null) {
                    YLog.error("$TAG: $methodName not found in $classNames, skip")
                    return
                }
                resolver.intercept {
                    val status = wishStatus()
                    if (status != null) return@intercept proceed(args.toTypedArray().also { it[0] = status })
                    proceed()
                }
            }

            //Source OplusQSContainerImpl（C13~C16 兜底，C17 已忽略参数）
            hookMediaPanelShown(
                listOf(
                    "com.oplusos.systemui.qs.OplusQSContainerImpl", //C13.1
                    "com.oplus.systemui.qs.OplusQSContainerImpl" //C14
                ), "setQsMediaPanelShown"
            )
            //Source OplusQSTileMediaContainerController
            hookMediaPanelShown(
                listOf(
                    "com.oplusos.systemui.qs.OplusQSTileMediaContainerController", //C13.1
                    "com.oplus.systemui.qs.OplusQSTileMediaContainerController" //C14+
                ), "setQsMediaPanelShown"
            )
            //Source OplusQSTileMediaContainer
            hookMediaPanelShown(
                listOf(
                    "com.oplusos.systemui.qs.OplusQSTileMediaContainer", //C13.1
                    "com.oplus.systemui.qs.OplusQSTileMediaContainer" //C14+
                ), "setMediaMode"
            )
        }
    }

    /** 旧版媒体容器没有可改写的显示模式入口：接管容器尺寸计算，让媒体面板常驻或隐藏。 */
    object MediaPlayerDisplayModePermanent : YukiBaseHooker() {
        /** 读取并监听显示模式偏好，拦截媒体容器的资源更新与布局计算两处入口。 */
        @SuppressLint("DiscouragedApi")
        override fun onHook() {
            var mode = preferences(ModulePrefs).getString("set_media_player_display_mode", "0")
            dataChannel.wait<String>("set_media_player_display_mode") {
                mode = it
                // 模式变化后通知控制中心磁贴刷新，宿主可能在回调里抛错，这里兜住
                runCatching { ControlCenterTiles.callback?.invoke("set_media_player_display_mode", it) }
                    .onFailure { YLog.error("$TAG: notify ControlCenterTiles failed", it) }
            }

            //Source updateQsMediaPanelView
            VariousClass(
                "com.oplusos.systemui.qs.OplusQSTileMediaContainer", //C13.1
                "com.oplus.systemui.qs.OplusQSTileMediaContainer" //C14
            ).toClass().resolve().apply {
                firstMethod { name = "setListening" }.hook {
                    after {
                        // 监听状态变化后让容器按当前模式刷新一次资源
                        val updateResources = firstMethodOrNull { name = "updateResources" }
                        if (updateResources == null) {
                            YLog.error("$TAG: updateResources not found, skip")
                            return@after
                        }
                        runCatching { updateResources.of(instance).invoke() }
                            .onFailure { YLog.error("$TAG: updateResources failed", it) }
                    }
                }
                firstMethod { name = "updateQsMediaPanelView" }.hook {
                    before {
                        // 期望的可见状态：1 始终显示，2 始终隐藏，3 跟随是否有媒体数据
                        val status = when (mode) {
                            "1" -> 0
                            "2" -> 8
                            "3" -> if (getMediaData() == null) 8 else 0
                            else -> return@before
                        }
                        val res = runCatching { firstArg().get<Resources>() }.getOrNull()
                            ?: return@before
                        val bool = runCatching { lastArg().get<Boolean>() }.getOrNull()
                            ?: return@before
                        // 容器与约束集任一缺失都回退原实现，避免宿主布局参数不完整时崩
                        val linear = firstFieldOrNull { name = "mQsMediaPanelContainer" }?.of(instance)
                            ?.get<LinearLayout>() ?: run {
                            YLog.error("$TAG: mQsMediaPanelContainer not found, fallback to original")
                            return@before
                        }
                        val mTmpConstraintSet = firstFieldOrNull { name = "mTmpConstraintSet" }
                            ?.of(instance)?.get() ?: run {
                            YLog.error("$TAG: mTmpConstraintSet not found, fallback to original")
                            return@before
                        }
                        val smallHeight = res.getIdentifier(
                            "oplus_qs_media_panel_height_smallspace", "dimen", packageName
                        ).takeIf { it != 0 } ?: return@before
                        val height = res.getIdentifier(
                            "oplus_qs_media_panel_height", "dimen", packageName
                        ).takeIf { it != 0 } ?: return@before
                        val heightSize = safeOfNull {
                            res.getDimensionPixelSize(if (bool) smallHeight else height)
                        } ?: return@before
                        mTmpConstraintSet.setVisibilitySet(linear.id, status)
                        // 只在可见时写高度，隐藏时保留原约束
                        if (status == 0) mTmpConstraintSet.constrainHeightSet(
                            linear.id, heightSize
                        )
                        result = null
                    }
                }
                firstMethod { name = "updateQsSecondTileContainer" }.hook {
                    before {
                        // 第二个磁贴容器的显示判定与主容器一致
                        val isShow = when (mode) {
                            "1" -> true
                            "2" -> false
                            "3" -> getMediaData() != null
                            else -> return@before
                        }
                        val res = runCatching { firstArg().get<Resources>() }.getOrNull()
                            ?: return@before
                        val bool = runCatching { lastArg().get<Boolean>() }.getOrNull()
                            ?: return@before
                        // 容器、约束集或首个磁贴容器缺失时回退原实现
                        val linear = firstFieldOrNull { name = "mSecondTileContainer" }?.of(instance)
                            ?.get<LinearLayout>() ?: run {
                            YLog.error("$TAG: mSecondTileContainer not found, fallback to original")
                            return@before
                        }
                        val mTmpConstraintSet = firstFieldOrNull { name = "mTmpConstraintSet" }
                            ?.of(instance)?.get() ?: run {
                            YLog.error("$TAG: mTmpConstraintSet not found, fallback to original")
                            return@before
                        }
                        val smallSideMargin = res.getIdentifier(
                            "qs_footer_hl_tile_side_margin_smallspace", "dimen", packageName
                        ).takeIf { it != 0 } ?: return@before
                        val sideMargin = res.getIdentifier(
                            "qs_footer_hl_tile_side_margin", "dimen", packageName
                        ).takeIf { it != 0 } ?: return@before
                        val sideSize = safeOfNull {
                            res.getDimensionPixelSize(if (bool) smallSideMargin else sideMargin)
                        } ?: return@before
                        val guideLine = res.getIdentifier(
                            "guide_line", "id", packageName
                        ).takeIf { it != 0 } ?: return@before
                        if (isShow) {
                            val firstTile = firstFieldOrNull { name = "mFirstTileContainer" }
                                ?.of(instance)?.get<LinearLayout>() ?: run {
                                YLog.error("$TAG: mFirstTileContainer not found, fallback to original")
                                return@before
                            }
                            val smallContainerMargin = res.getIdentifier(
                                "qs_footer_hl_tile_two_container_margin_top_smallspace",
                                "dimen",
                                packageName
                            ).takeIf { it != 0 } ?: return@before
                            val containerMargin = res.getIdentifier(
                                "qs_footer_hl_tile_two_container_margin_top", "dimen", packageName
                            ).takeIf { it != 0 } ?: return@before
                            val containerSize = safeOfNull {
                                res.getDimensionPixelSize(if (bool) smallContainerMargin else containerMargin)
                            } ?: return@before
                            // 显示时把第二磁贴贴在首个磁贴下方，并与引导线右侧对齐
                            mTmpConstraintSet.connectSet(linear.id, 6, 0, 6, 0)
                            mTmpConstraintSet.connectSet(linear.id, 7, guideLine, 6, sideSize)
                            mTmpConstraintSet.connectSet(
                                linear.id, 3, firstTile.id, 4, containerSize
                            )
                        } else {
                            // 隐藏时解绑与首个磁贴的约束，仅保留右侧引导线约束
                            mTmpConstraintSet.connectSet(linear.id, 6, guideLine, 7, sideSize)
                            mTmpConstraintSet.connectSet(linear.id, 7, 0, 7, 0)
                            mTmpConstraintSet.connectSet(linear.id, 3, 0, 3, 0)
                        }
                        result = null
                    }
                }
            }
        }
    }

    /** 读取宿主媒体数据状态；宿主 ClassLoader 缺失或读取失败时返回 null。 */
    fun getMediaData(): Any? {
        val loader = hostClassLoader ?: run {
            YLog.error("$TAG: hostClassLoader unavailable, skip loading media data")
            return null
        }
        return runCatching { MediaPlayerDataUtils(loader).getMediaDataStatus() }
            .onFailure { YLog.error("$TAG: getMediaDataStatus failed", it) }.getOrNull()
    }

    /** 调用约束集的 `connect` 五参重载；方法缺失时记日志并跳过，不打断宿主布局。 */
    fun Any.connectSet(startId: Int, startSide: Int, endId: Int, endSide: Int, margin: Int) {
        val method = asResolver().firstMethodOrNull {
            name = "connect"
            parameterCount = 5
        }
        if (method == null) {
            YLog.error("$TAG: constraint connect(int,int,int,int,int) not found, skip")
            return
        }
        runCatching { method.copy().of(this).invoke(startId, startSide, endId, endSide, margin) }
            .onFailure { YLog.error("$TAG: constraint connect failed", it) }
    }

    /** 调用约束集的 `constrainHeight` 两参重载；方法缺失时记日志并跳过。 */
    fun Any.constrainHeightSet(viewId: Int, height: Int) {
        val method = asResolver().firstMethodOrNull {
            name = "constrainHeight"
            parameterCount = 2
        }
        if (method == null) {
            YLog.error("$TAG: constrainHeight(int,int) not found, skip")
            return
        }
        runCatching { method.copy().of(this).invoke(viewId, height) }
            .onFailure { YLog.error("$TAG: constrainHeight failed", it) }
    }

    /** 调用约束集的 `setVisibility` 两参重载；方法缺失时记日志并跳过。 */
    fun Any.setVisibilitySet(viewId: Int, visibility: Int) {
        val method = asResolver().firstMethodOrNull {
            name = "setVisibility"
            parameterCount = 2
        }
        if (method == null) {
            YLog.error("$TAG: setVisibility(int,int) not found, skip")
            return
        }
        runCatching { method.copy().of(this).invoke(viewId, visibility) }
            .onFailure { YLog.error("$TAG: setVisibility failed", it) }
    }

    /** A13 上强制显示媒体输出切换按钮：绑定媒体数据后把按钮显示出来并接管点击。 */
    object ForceEnableMediaToggleButton : YukiBaseHooker() {
        /** 拦截媒体面板视图与媒体输出对话框的绑定方法，在绑定结果里兜底启用输出按钮。 */
        override fun onHook() {
            //Source OplusQsMediaPanelView
            "com.oplus.systemui.qs.media.OplusQsMediaPanelView".toClass().resolve().apply {
                firstMethod { name = "bindMediaData" }.hook {
                    after {
                        // 宿主传入了首个参数时不做任何事，否则取字段上的输出按钮启用
                        if (runCatching { firstArg().get() }.getOrNull() != null) return@after
                        val button = firstFieldOrNull { name = "mMediaOutputBtn" }?.of(instance)
                            ?.get<ImageButton>()
                        if (button == null) {
                            YLog.error("$TAG: mMediaOutputBtn not found, skip")
                            return@after
                        }
                        button.setMediaOutputBtn()
                    }
                }
            }
            //Source OplusQsMediaOutputDialog
            "com.oplus.systemui.qs.media.OplusQsMediaOutputDialog".toClass().resolve().apply {
                firstMethod { name = "bindMediaView" }.hook {
                    after {
                        // 与面板视图一致：首个参数为空时启用字段上的输出按钮
                        if (runCatching { firstArg().get() }.getOrNull() != null) return@after
                        val button = firstFieldOrNull { name = "mMediaOutputBtn" }?.of(instance)
                            ?.get<ImageButton>()
                        if (button == null) {
                            YLog.error("$TAG: mMediaOutputBtn not found, skip")
                            return@after
                        }
                        button.setMediaOutputBtn()
                    }
                }
            }
        }
    }

    /** 显示并启用媒体输出按钮，点击时打开系统媒体输出对话框。 */
    private fun ImageButton.setMediaOutputBtn() {
        isVisible = true
        isEnabled = true
        setOnClickListener {
            // 运行期点击回调：类或依赖缺失只记日志跳过，不能让异常逃逸到宿主
            runCatching {
                val loader = hostClassLoader ?: run {
                    YLog.error("$TAG: hostClassLoader unavailable, skip media output dialog")
                    return@runCatching
                }
                val clazz = "com.android.systemui.media.dialog.MediaOutputDialogFactory"
                    .toClassOrNull()
                if (clazz == null) {
                    YLog.error("$TAG: MediaOutputDialogFactory not found, skip")
                    return@runCatching
                }
                val factory = DependencyUtils(loader).getDependency(clazz)
                val create = factory?.asResolver()
                    ?.firstMethodOrNull { name = "create"; parameterCount = 3 }
                if (create == null) {
                    YLog.error("$TAG: MediaOutputDialogFactory.create not found, skip")
                    return@runCatching
                }
                create.invoke("", true, null)
            }.onFailure { YLog.error("$TAG: open media output dialog failed", it) }
        }
    }
}