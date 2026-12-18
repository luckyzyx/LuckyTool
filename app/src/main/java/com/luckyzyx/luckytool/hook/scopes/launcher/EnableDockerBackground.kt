package com.luckyzyx.luckytool.hook.scopes.launcher

import android.graphics.drawable.Drawable
import android.view.ViewGroup
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.ModulePrefs

/**
 * 启用 Docker 栏背景：关闭模块开关时不干预；旧版本放开 `ScreenUtils.isSupportDockerExpandScreen` 的判定，
 * 新版本在宿主刷新/绘制热座时发现缺少背景就调用官方 `setDockerBackground` 补建，无图标时清空背景。
 * 运行在桌面宿主进程。
 */
object EnableDockerBackground : YukiBaseHooker() {

    /** 旧版桌面里判定是否支持 dock 背景的工具类，缺失说明是新版结构 */
    private const val SCREEN_UTILS = "com.android.common.util.ScreenUtils"
    /** 新版承载 dock 背景与图标容器的热座类 */
    private const val HOTSEAT = "com.android.launcher3.OplusHotseat"

    /**
     * 读取 `enable_docker_background` 开关后按宿主版本选择实现：存在 `ScreenUtils` 时只放开旧版判定并返回，
     * 否则解析热座字段/方法，接管 `updateDockerBgIfNecessary` 并在 `onDraw` 前补建或清理背景。
     * 回调内实例字段访问都包在 runCatching 中，失败只记日志。
     */
    override fun onHook() {
        val background =
            preferences(ModulePrefs).getBoolean("enable_docker_background", false)

        // 旧版本由 ScreenUtils 的判定决定能否显示 dock 背景，打开背景开关就强制放开
        val screenUtils = SCREEN_UTILS.toClassOrNull()?.resolve()
        if (screenUtils != null) {
            if (background) {
                screenUtils.firstMethod { name = "isSupportDockerExpandScreen" }.intercept { true }
            }
            return
        }

        // 新版把判定移出桌面，官方生成入口对直板机不可达；这里不再手动拼 drawable，
        // 只在宿主绘制前发现缺背景时调用官方 setDockerBackground 补建
        val hotseat = HOTSEAT.toClass().resolve()
        val drawableField = hotseat.firstField { name = "mDockerBackgroundDrawable" }
        // 装 dock 图标的容器声明在父类 CellLayout 上
        val containerField = hotseat.firstField { name = "mShortcutsAndWidgets"; superclass() }
        val setBackground = hotseat.firstMethod { name = "setDockerBackground"; emptyParameters() }

        // KavaRef 的成员引用同一时间只能绑定一个实例，热路径上每次都要取副本
        val drawableOf = { any: Any -> drawableField.copy().of(any).get<Drawable>() }
        val containerOf = { any: Any -> containerField.copy().of(any).get<ViewGroup>() }
        // 清空背景：先解除 Drawable 回调，再清字段并移除容器背景，避免旧 Drawable 仍持有引用
        val clear = { any: Any ->
            drawableOf(any)?.callback = null
            drawableField.copy().of(any).set(null)
            containerOf(any)?.background = null
        }

        // 宿主切换折叠状态时会跑这个入口，判定关掉时把背景清空；这里接管它，
        // 让它按 dock 上有没有图标补建或清空，补建同样走官方方法
        runCatching {
            hotseat.firstMethod { name = "updateDockerBgIfNecessary"; emptyParameters() }.intercept {
                runCatching {
                    val container = containerOf(instance)
                    if (container != null) {
                        if (container.childCount == 0) {
                            clear(instance)
                        } else if (drawableOf(instance) == null) {
                            setBackground.copy().of(instance).invoke()
                        }
                    }
                }.onFailure { YLog.debug("EnableDockerBackground -> 刷新 dock 背景失败", it) }
                // 链式拦截默认跳过原实现，这里不需要宿主再执行一遍
                null
            }
        }.onFailure { YLog.warn("dock 背景：接管刷新入口失败 $it") }

        // 官方入口对直板机不可达，onDraw 检测到还没有背景时调官方方法补建
        hotseat.firstMethod { name = "onDraw"; parameterCount = 1 }.hook {
            before {
                runCatching {
                    val container = containerOf(instance) ?: return@before
                    if (container.childCount == 0) {
                        if (drawableOf(instance) != null) clear(instance)
                        return@before
                    }
                    if (drawableOf(instance) == null) {
                        runCatching { setBackground.copy().of(instance).invoke() }
                            .onFailure { YLog.error("生成 dock 背景失败", it) }
                    }
                }.onFailure { YLog.debug("EnableDockerBackground -> onDraw 检查背景失败", it) }
            }
        }
    }
}