package com.luckyzyx.luckytool.hook.scopes.launcher

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.getOSVersionCode
import org.luckypray.dexkit.DexKitBridge

/**
 * 桌面功能开关定制入口：按宿主系统版本装载功能开关（FeatureOption）、应用更新红点
 * （LauncherSettingsUtils）、应用特性（AppFeature）三个子 hooker，各子 hooker 读取自己的模块设置。
 */
class HookLauncherFeature(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {
    /** 按系统版本装载子 hooker：17 起不再挂 LauncherSettingsUtils，SDK>=34 才挂 AppFeature */
    override fun onHook() {
        val osCode = getOSVersionCode
        loadHooker(HookFeatureOption(dexKitBridge))
        // 17 起应用更新红点不需要再挂钩，宿主自身开关已经生效；且 LauncherSettingsUtils 整类混淆、
        // 成员名全是单字母，查下去只会白跑一次 DexKit 查询并报「匹配到多个类」
        if (osCode < 40) loadHooker(HookLauncherSettings(dexKitBridge))
        if (osCode >= 34) loadHooker(HookAppFeature(dexKitBridge))
    }

    /**
     * 应用特性定制：关闭“自动切到上一个任务”开关时，拦截宿主各版本对应判定入口返回 false，
     * 并在新版 Launcher 里把焦点回退目标相关方法改为返回 -1（回退到宿主 getNextPage() 逻辑）。
     */
    class HookAppFeature(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {
        /**
         * 按宿主版本选择 AppFeatureUtils 的定位方式：类名还在时按名字挂所有重载；
         * 17.0.1 起类名与方法名混淆，改用 DexKit 按方法结构（boolean 参数 + 调用 hasNavigationBar）定位。
         * 新版另外两个工具类可缺，缺失时跳过对应拦截。
         */
        override fun onHook() {
            val disableAutoSwitch =
                preferences(ModulePrefs).getBoolean("disable_auto_switch_last_task", false)
            if (!disableAutoSwitch) return
            val loader = hostClassLoader ?: run {
                YLog.error("HookAppFeature -> 取不到宿主类加载器，跳过")
                return
            }

            //Source AppFeatureUtils (all versions)
            //Legacy gate, new Launcher still consults it in StackPagedViewEx,
            //getToRecentsFocusPage, AppToOverviewAnimationProvider and
            //StandardInterruptHelper.canFocusToNextPage
            val appFeatureUtils =
                "com.android.common.util.AppFeatureUtils".toClassOrNull()?.resolve()
            if (appFeatureUtils != null) {
                appFeatureUtils.apply {
                    //Source OplusGridRecentsConfig isEnable
                    firstMethodOrNull {
                        name = "isSupportAutoFocusToNextPageInOverviewState"
                        parameterCount = 1
                    }?.intercept { false }
                    firstMethod {
                        name = "isSupportAutoFocusToNextPageInOverviewState"
                        emptyParameters()
                    }.intercept { false }
                }
            } else {
                // 17.0.1 起该类被混淆进默认包、判定方法也改名成单字母（探针：反编译后是 wy.d1），
                // 认不出名字了就按形状取：它是全工程唯一「boolean 入参 + 返回 boolean + 调
                // DisplayController.hasNavigationBar()」的方法，调用方覆盖 StackPagedViewEx、
                // getToRecentsFocusPage、AppToOverviewAnimationProvider（判定失败时打
                // "getFocusToNextPageTarget fail, no support"）与卡片优先策略
                dexKitBridge.findClass {
                    matcher {
                        methods {
                            add {
                                paramCount(1)
                                paramTypes(classOf<Boolean>())
                                returnType(classOf<Boolean>())
                                addInvoke {
                                    name("hasNavigationBar")
                                    declaredClass("com.android.launcher3.util.DisplayController")
                                }
                            }
                        }
                    }
                }.apply {
                    checkDataList(
                        "find method AppFeatureUtils.isSupportAutoFocusToNextPageInOverviewState class"
                    )
                }.findMethod {
                    matcher {
                        paramCount(1)
                        paramTypes(classOf<Boolean>())
                        returnType(classOf<Boolean>())
                        addInvoke {
                            name("hasNavigationBar")
                            declaredClass("com.android.launcher3.util.DisplayController")
                        }
                    }
                }.apply {
                    checkDataList(
                        "find method AppFeatureUtils.isSupportAutoFocusToNextPageInOverviewState"
                    )
                }.singleOrNull()?.getMethodInstance(loader)?.intercept { false }
            }

            //Source RecentInterruptAnimUtilKt (new Launcher only)
            //computeNonInterruptFocusToNextPageTarget dropped the gate and returns
            //runningTaskIndex + 1, which StackRecentsViewDelegate.updateStackLayoutNextPage
            //uses to overwrite the hooked value; -1 falls back to getNextPage()
            "com.oplus.quickstep.utils.RecentInterruptAnimUtilKt".toClassOrNull()?.resolve()
                ?.apply {
                    firstMethodOrNull {
                        name = "computeNonInterruptFocusToNextPageTarget"
                        parameterCount = 1
                    }?.intercept { -1 }
                }

            //Source TileCardFirstInterruptFocusPolicy (new Launcher only, card-first path)
            //resolveFocusPageFallback decides the card-first settle page without the gate;
            //-1 falls back to getNextPage()
            "com.oplus.quickstep.utils.tilecardfirst.policy.TileCardFirstInterruptFocusPolicy"
                .toClassOrNull()?.resolve()?.apply {
                    firstMethodOrNull {
                        name = "resolveFocusPageFallback"
                        parameterCount = 2
                    }?.intercept { -1 }
                }
        }
    }

    /**
     * 桌面 FeatureOption 开关定制：更新红点开关、解除热座最大数量限制、放开小组件添加请求白名单限制。
     * FeatureOption 类还在时按名字挂钩；17.0.1 起类名与成员名混淆，只保留能用 DexKit 定位的热座数量闸门。
     */
    class HookFeatureOption(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {
        /** 读取三个功能开关并按 FeatureOption 是否可解析选择按名挂钩或 DexKit 结构定位 */
        override fun onHook() {
            val appUpdateDot =
                preferences(ModulePrefs).getBoolean("enable_display_app_update_dot", false)
            val disableDockerMax =
                preferences(ModulePrefs).getBoolean("remove_docker_max_number_limit", false)
            val allowWidget =
                preferences(ModulePrefs).getBoolean("remove_widgets_add_request_whitelist", false)

            //Source FeatureOption
            // 17.0.1 起这个功能总闸连类名带成员名一起混淆进默认包（探针：反编译后是 rp3），
            // 类还在的版本直接用原名挂钩，类不在了再按调用点特征定位
            val featureOption = "com.android.common.config.FeatureOption".toClassOrNull()?.resolve()
            if (featureOption != null) {
                featureOption.apply {
                    firstMethod { name = "initFeature" }.hook {
                        after {
                            // 开关打开时在初始化完成后把更新红点字段置 true；字段缺失只记日志
                            runCatching {
                                if (appUpdateDot) {
                                    firstFieldOrNull { name = "isSupportAppUpdateDotSwitch" }?.set(true)
                                        ?: YLog.debug("HookFeatureOption -> 未找到 isSupportAppUpdateDotSwitch，跳过")
                                }
                            }.onFailure { YLog.debug("HookFeatureOption -> 覆盖应用更新红点开关失败", it) }
                        }
                    }
                    if (disableDockerMax) {
                        firstMethodOrNull { name = "isDockerMax5" }?.intercept { false }
                    }
                    // 组件添加请求的白名单总闸：宿主把它判定为「不支持白名单控制」时
                    // 才放行所有 App 的添加请求（isAllowedAddWidget 里 !这个值 就直接 return true），
                    // 所以这里要给 false，而不是 true
                    if (allowWidget) {
                        firstMethodOrNull { name = "isSupportWhiteListControl" }?.intercept { false }
                    }
                }
                return
            }

            // 混淆版只有 Dock 最大数量还能救：它是「无参 + 返回 boolean」且用 !isTablet() 判定的那个方法。
            // 平板判定本身也被混淆，改用调用点定位——热座测量的 OplusHotseat.onMeasure 只调这一个总闸；
            // 换个锚点（例如会被混淆的热座参数计算类）就会一次命中多个：那类地方还读同一个类的字段型开关，
            // 所以再叠一条「方法体内调用了无参布尔方法」，把只读字段的纯 getter 排掉。
            // 应用更新红点没有可挂钩的入口：isSupportAppUpdateDotSwitch 字段与 isSupportAppUpdateDot
            // 方法在 17.0.0、17.0.1 都不存在，红点由宿主自身开关控制。
            // 小组件白名单的判定在新版已搬进 SecurityPermission，见 RemoveWidgetsAddRequestWhitelist
            if (!disableDockerMax) return
            val loader = hostClassLoader ?: run {
                YLog.error("HookFeatureOption -> 取不到宿主类加载器，跳过")
                return
            }
            // 总闸类靠它自己的调试输出（FeatureOption 全量开关表）定位，字符串只出现在该类上
            val featureOptionClass = dexKitBridge.findClass {
                matcher {
                    usingStrings("isLayout4x4")
                }
            }.checkDataList("find class FeatureOption").singleOrNull()?.name ?: return
            dexKitBridge.findClass {
                matcher {
                    className(featureOptionClass)
                }
            }.apply {
                checkDataList("find method FeatureOption isDockerMax5 class")
                findMethod {
                    matcher {
                        paramCount(0)
                        returnType(classOf<Boolean>())
                        callerMethods {
                            add {
                                declaredClass("com.android.launcher3.OplusHotseat")
                                name = "onMeasure"
                            }
                        }
                        invokeMethods {
                            add {
                                paramCount(0)
                                returnType(classOf<Boolean>())
                            }
                        }
                    }
                }.apply {
                    checkDataList("find method FeatureOption isDockerMax5")
                }.singleOrNull()?.getMethodInstance(loader)?.intercept { false }
            }
        }
    }

    /**
     * 旧版桌面的应用更新红点开关：SDK<40 时拦截 `LauncherSettingsUtils.isSupportAppUpdateDot` 返回 true，
     * 使关闭了宿主自身红点开关的桌面仍显示更新红点。
     */
    class HookLauncherSettings(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {
        /** DexKit 按字符串定位 LauncherSettingsUtils 类，命中后按需挂 isSupportAppUpdateDot 拦截 */
        override fun onHook() {
            val appUpdateDot = preferences(ModulePrefs).getBoolean("enable_display_app_update_dot", false)

            //Source LauncherSettingsUtils
            dexKitBridge.findClass {
                matcher {
                    usingStrings("content://com.android.launcher.settings", "LauncherSettingsUtils")
                }
            }.apply {
                checkDataList("find clazz LauncherSettingsUtils")

                singleOrNull()?.name?.toClass()?.resolve()?.apply {
                    if (appUpdateDot) {
                        firstMethodOrNull { name = "isSupportAppUpdateDot" }?.intercept { true }
                    }
                }
            }
        }
    }
}