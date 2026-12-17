package com.luckyzyx.luckytool.hook.scopes.android

import android.content.Context
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.ModulePrefs

/**
 * 全景工作台（平板三分屏）：开关打开时把 system_server 侧的分支判定伪装成平板，
 * 并把布局策略固定为 TabletCanvasLayoutPolicy、窗口数上限取用户配置。
 */
object PanoramaWorkStation : YukiBaseHooker() {

    /** 开关开启时依次装载分支判定、灵活窗口、小窗、缩放窗口与画布布局五组 hooker */
    override fun onHook() {
        if (!preferences(ModulePrefs).getBoolean("panorama_work_station", false)) return
        loadHooker(HookPanoramaWorkBranch())
        loadHooker(HookFlexibleWindow())
        loadHooker(HookMiniWindowFeature())
        loadHooker(HookZoomWindow())
        loadHooker(HookCanvasLayout())
    }

    /** 全景工作台分支判定：平板/全景为真，折叠/小屏为假 */
    class HookPanoramaWorkBranch : YukiBaseHooker() {
        /** 改写分支判定方法的返回值，并屏蔽折叠屏/小屏设备上的全景开关 */
        override fun onHook() {
            //Source OplusPanoramaWorkBranchUtil
            "com.android.server.wm.OplusPanoramaWorkBranchUtil".toClassOrNull()?.resolve()?.apply {
                firstMethodOrNull {
                    name = "hasTabletPanoramaWorkFeature"
                    emptyParameters()
                }?.hook { before { result = true } }
                firstMethodOrNull {
                    name = "hasPanoramaWorkFeature"
                    emptyParameters()
                }?.hook { before { result = true } }
                firstMethodOrNull {
                    name = "isPanoramaWorkBranchEnable"
                    emptyParameters()
                }?.hook { before { result = true } }
                firstMethodOrNull {
                    name = "isPanoramaWorkBranchExcludeSmallDevice"
                    emptyParameters()
                }?.hook { before { result = true } }
                firstMethodOrNull {
                    name = "hasFoldPanoramaWorkFeature"
                    emptyParameters()
                }?.hook { before { result = false } }
                firstMethodOrNull {
                    name = "isFoldPanoramaWorkEnable"
                    emptyParameters()
                }?.hook { before { result = false } }
                firstMethodOrNull {
                    name = "isPanoramaWorkBranchForSmallDevice"
                    emptyParameters()
                }?.hook { before { result = false } }
                firstMethodOrNull {
                    name = "isPanoramaForcedDisable"
                    emptyParameters()
                }?.hook { after { result = false } }
            }
            //Source FlexibleWindowUtils
            "com.android.server.wm.FlexibleWindowUtils".toClassOrNull()?.resolve()?.apply {
                firstMethodOrNull {
                    name = "isSmallDeviceMultiFlexibleEnabled"
                    emptyParameters()
                }?.hook { before { result = false } }
            }
        }
    }

    /** 布局策略固定为平板 + 收起 12 号 zoom 窗口 */
    class HookFlexibleWindow : YukiBaseHooker() {
        /** 拦截任务布局策略取值与 zoom 窗口关闭逻辑 */
        override fun onHook() {
            //Source FlexibleWindowManagerService
            "com.android.server.wm.FlexibleWindowManagerService".toClassOrNull()?.resolve()?.apply {
                firstMethodOrNull {
                    name = "getTaskLayoutPolicy"
                    emptyParameters()
                }?.hook {
                    after {
                        // 运行期只做 *OrNull 查找；策略字段缺失时保留宿主原返回值
                        val policy = firstFieldOrNull {
                            name = "mTabletCanvasLayoutPolicy"
                            superclass()
                        }?.of(instance)?.get<Any>()
                        if (policy == null) {
                            YLog.error("PanoramaWorkStation mTabletCanvasLayoutPolicy missing")
                        } else {
                            result = policy
                        }
                    }
                }
            }
            //Source FlexibleTaskController
            "com.android.server.wm.FlexibleTaskController".toClassOrNull()?.resolve()?.apply {
                firstMethodOrNull {
                    name = "hideZoomWindow"
                    parameters(Int::class)
                }?.hook {
                    before {
                        // 只吞掉 12 号 zoom 窗口的隐藏调用，其他窗口保持原行为
                        if (firstArg().get<Int>() == 12) result = null
                    }
                }
            }
        }
    }

    /** 关闭「小窗切换到全屏」feature，并清掉启动期缓存的静态开关 */
    class HookMiniWindowFeature : YukiBaseHooker() {
        /** 拦截 feature 字符串查询并关闭小窗切全屏开关，同时改写静态缓存字段 */
        override fun onHook() {
            //Source OplusFeatureConfigManager
            "com.oplus.content.OplusFeatureConfigManager".toClassOrNull()?.resolve()?.apply {
                firstMethodOrNull {
                    name = "hasFeature"
                    parameters(String::class)
                    returnType = Boolean::class
                }?.hook {
                    after {
                        val key = firstArg().get<String>() ?: return@after
                        if (key.contains("mini_window_switch_to_fullscreen")) result = false
                    }
                }
            }
            //Source OplusFeatureConfigManagerInternal
            "com.oplus.content.OplusFeatureConfigManagerInternal".toClassOrNull()?.resolve()?.apply {
                firstMethodOrNull {
                    name = "hasFeature"
                    parameters(String::class)
                    returnType = Boolean::class
                }?.hook {
                    after {
                        val key = firstArg().get<String>() ?: return@after
                        if (key.contains("mini_window_switch_to_fullscreen")) result = false
                    }
                }
            }
            //Source FlexibleTaskController
            "com.android.server.wm.FlexibleTaskController".toClassOrNull()?.resolve()?.apply {
                val field = firstFieldOrNull {
                    name = "sIsMiniSwitchToFullscreen"
                    superclass()
                }
                if (field == null) {
                    YLog.error("PanoramaWorkStation sIsMiniSwitchToFullscreen missing")
                } else {
                    field.set(false)
                }
            }
        }
    }

    /** zoom 能力开关强制打开 */
    class HookZoomWindow : YukiBaseHooker() {
        /** 拦截缩放窗口开关与多窗口支持判定，固定返回可用 */
        override fun onHook() {
            //Source OplusZoomWindowConfig
            "com.android.server.wm.OplusZoomWindowConfig".toClassOrNull()?.resolve()?.apply {
                firstMethodOrNull {
                    name = "isZoomWindowEnabled"
                    emptyParameters()
                }?.hook { before { result = true } }
            }
            //Source OplusZoomWindowManagerService
            "com.android.server.wm.OplusZoomWindowManagerService".toClassOrNull()?.resolve()?.apply {
                firstMethodOrNull {
                    name = "isZoomSupportMultiWindow"
                    emptyParameters()
                }?.hook { after { result = true } }
            }
        }
    }

    /** 布局策略判定 + 竖屏三屏方向 */
    class HookCanvasLayout : YukiBaseHooker() {
        /** 把设备判定伪装成平板，并在三屏竖屏时把布局方向改为 4 */
        override fun onHook() {
            //Source CanvasCalculateLayoutRect
            "com.oplus.flexiblewindow.CanvasCalculateLayoutRect".toClassOrNull()?.resolve()?.apply {
                firstMethodOrNull {
                    name = "isTabletDevice"
                    emptyParameters()
                }?.hook { before { result = true } }
                firstMethodOrNull {
                    name = "isPhoneDisplay"
                    parameters(Context::class)
                }?.hook { before { result = false } }
            }
            //Source TabletCanvasCalculateLayoutRectPolicy
            "com.oplus.flexiblewindow.TabletCanvasCalculateLayoutRectPolicy".toClassOrNull()?.resolve()?.apply {
                firstMethodOrNull {
                    name = "computeLayoutOrientation"
                    parameters(List::class, Int::class, Int::class, Context::class)
                    returnType = Int::class
                }?.hook {
                    after {
                        val context = args.getOrNull(3) as? Context ?: return@after
                        val panes = args.getOrNull(0) as? List<*> ?: return@after
                        // 仅三屏且竖屏时改写方向，其他形态保留宿主计算结果
                        if (panes.size == 3) {
                            val config = context.resources.configuration
                            if (config.screenHeightDp > config.screenWidthDp) result = 4
                        }
                    }
                }
            }
            //Source DefaultCanvasCalculateLayoutRectPolicy
            "com.oplus.flexiblewindow.DefaultCanvasCalculateLayoutRectPolicy".toClassOrNull()?.resolve()?.apply {
                firstMethodOrNull {
                    name = "computeLayoutOrientation"
                    parameters(List::class, Int::class, Int::class, Context::class)
                    returnType = Int::class
                }?.hook {
                    after {
                        val context = args.getOrNull(3) as? Context ?: return@after
                        val panes = args.getOrNull(0) as? List<*> ?: return@after
                        // 仅三屏且竖屏时改写方向，其他形态保留宿主计算结果
                        if (panes.size == 3) {
                            val config = context.resources.configuration
                            if (config.screenHeightDp > config.screenWidthDp) result = 4
                        }
                    }
                }
            }
        }
    }
}