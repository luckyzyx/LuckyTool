package com.luckyzyx.luckytool.hook.scopes.launcher

import android.util.Pair
import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.ArrayClass
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.getOSVersionCode
import org.luckypray.dexkit.DexKitBridge

/**
 * 桌面行列数自定义入口，按系统版本选择对应版本的实现。
 * 在桌面进程加载时创建，持有本次定位所需的 DexKit 桥；高版本走结构定位，旧版本走固定类名。
 * @property dexKitBridge 只在 [onHook] 阶段用于定位混淆类与方法的 DexKit 桥，回调内不再访问。
 */
class LauncherLayoutRowColume(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {
    /** 根据系统版本分发到对应的行列数实现，C17（osCode >= 40）起改用 DexKit 定位，更早版本走固定类名。 */
    override fun onHook() {
        val osCode = getOSVersionCode
        if (osCode >= 40) loadHooker(LayoutRowColume(dexKitBridge))
        else if (osCode >= 37) loadHooker(LayoutRowColumeV16)
        else loadHooker(LayoutRowColumeV15)
    }

    /**
     * ColorOS 17（系统版本码 40）及以上的行列数实现。
     * 通过 DexKit 定位 UiConfig 与 IconFallenUtils，放开行列组合并改写设备配置回落出的网格选项。
     * @property dexKitBridge 用于定位混淆类与方法的 DexKit 桥。
     */
    class LayoutRowColume(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {
        /** 读取用户配置的行列上限，定位 UiConfig 与 IconFallenUtils 并注册对应 hook。 */
        override fun onHook() {
            val maxRows = preferences(ModulePrefs).getInt("launcher_layout_max_rows", 6)
            val maxColumns = preferences(ModulePrefs).getInt("launcher_layout_max_columns", 4)

            //Source UiConfig (混淆类名逐版本变化): 优先用源文件名定位, 新版本已剥离 .source 信息, 回落到打印布局日志的那个方法
            //isSupportLayout(II)Z 校验行列数组合, getSupportLayout() 返回支持的组合列表
            var uiConfigList = dexKitBridge.findClass {
                matcher { source("UiConfig.java") }
            }.apply { checkDataList("LauncherLayoutRowColume UiConfig source", onlyOne = false) }
            if (uiConfigList.isNullOrEmpty()) {
                uiConfigList = dexKitBridge.findClass {
                    matcher { usingStrings("isUseSmallLayout") }
                }.apply { checkDataList("LauncherLayoutRowColume UiConfig fallback", onlyOne = false) }
            }
            val uiConfig = uiConfigList.singleOrNull() ?: run {
                YLog.debug("LauncherLayoutRowColume -> 未找到 UiConfig，跳过")
                return
            }
            //同类中 static + 无参返回 ArrayList 的方法有多个, 只有被行列校验方法 (II)Z 调用的那个是 getSupportLayout()
            //调用方钉死到本类而不是弹窗适配器: 适配器那类调用方同样依赖 .source, 新版本一样会断
            val supportLayout = uiConfig.findMethod {
                matcher {
                    paramCount(0)
                    returnType(classOf<ArrayList<*>>())
                    addCaller {
                        declaredClass { descriptor(uiConfig.descriptor) }
                        paramTypes(classOf<Int>(), classOf<Int>())
                        returnType(classOf<Boolean>())
                    }
                }
            }.apply { checkDataList("LauncherLayoutRowColume getSupportLayout") }.singleOrNull() ?: return
            //同类中 static + (II)Z 的方法有两个, 只有内部调用 getSupportLayout() 的那个是 isSupportLayout()
            val isSupportLayout = uiConfig.findMethod {
                matcher {
                    paramTypes(classOf<Int>(), classOf<Int>())
                    returnType(classOf<Boolean>())
                    //被调方钉死到已解析的 UiConfig 类与形状: 这里同为 0 参同名的还有 x0.h()Z, 只按名字匹配会被误接受
                    addInvoke {
                        declaredClass { descriptor(uiConfig.descriptor) }
                        name(supportLayout.methodName)
                        paramCount(0)
                        returnType(classOf<ArrayList<*>>())
                    }
                }
            }.apply { checkDataList("LauncherLayoutRowColume isSupportLayout") }.singleOrNull() ?: return

            //返回自定义的行列数组合
            supportLayout.className.toClass().resolve().firstMethod {
                name = supportLayout.methodName
                emptyParameters()
            }.hook {
                before {
                    result = ArrayList<Pair<Int, Pair<Int, Int>>>().apply {
                        for (col in 4..maxColumns) {
                            for (row in 6..maxRows) {
                                add(Pair(col, Pair(row, row + 1)))
                            }
                        }
                    }
                }
            }

            //放行所有行列数组合
            isSupportLayout.className.toClass().resolve().firstMethod {
                name = isSupportLayout.methodName
                parameters(Int::class, Int::class)
                returnType = Boolean::class
            }.intercept { true }

            //Source InvariantDeviceProfile
            //getPredefinedDeviceProfiles 按 idp_grid_name 过滤网格选项, 官方列表里没有的组合会被过滤空
            //然后回落到 canBeDefault 的默认网格, 于是点应用后行列数又变回去; 这里把回落出来的网格改写成用户选择的组合
            "com.android.launcher3.InvariantDeviceProfile".toClass().resolve().firstMethod {
                name = "getPredefinedDeviceProfiles"
                parameterCount = 4
                returnType = ArrayList::class
            }.hook {
                after {
                    val gridName = args[1] as? String ?: return@after
                    val gridShape = gridName.split("_by_")
                    if (gridShape.size != 2) return@after
                    val column = gridShape[0].toIntOrNull() ?: return@after
                    val row = gridShape[1].toIntOrNull() ?: return@after
                    if (column !in 4..maxColumns || row !in 6..maxRows) return@after
                    val options = result<ArrayList<*>>() ?: return@after
                    val option = options.firstOrNull() ?: return@after
                    //选项实际是 OplusDisplayOption, grid 字段声明在父类 DisplayOption 上
                    val gridOption = option.asResolver()
                        .firstFieldOrNull { name = "grid"; superclass() }?.get<Any>()
                        ?: run {
                            YLog.debug("LauncherLayoutRowColume -> 网格选项缺少 grid 字段，跳过")
                            return@after
                        }
                    //官方已存在该组合时不处理, 只改写回落出来的那个选项
                    val currentName = gridOption.asResolver()
                        .firstFieldOrNull { name = "name"; type = String::class }?.get<String>()
                    if (currentName == gridName) return@after
                    gridOption.asResolver().apply {
                        firstFieldOrNull { name = "name"; type = String::class }?.set(gridName)
                        firstFieldOrNull { name = "numColumns"; type = Int::class }?.set(column)
                        firstFieldOrNull { name = "numRows"; type = Int::class }?.set(row)
                        firstFieldOrNull { name = "isEnabled"; type = Boolean::class }?.set(true)
                    }
                    result = arrayListOf(option)
                }
            }

            //Source IconFallenUtils (混淆类名逐版本变化, 新版本已剥离 .source, 改用调用点锚定)
            //getLogicCellX(ItemInfo)I 计算桌面图标所在列数, 只被图标掉落动画管理器调用(同类同参的 g(ItemInfo)Z 靠返回类型排除)
            val getLogicCellX = dexKitBridge.findClass {
                matcher {
                    methods {
                        add {
                            paramTypes("com.android.launcher3.model.data.ItemInfo".toClass())
                            returnType(classOf<Int>())
                            addCaller {
                                declaredClass {
                                    className("com.android.launcher3.util.OplusIconFallenAnimationManager")
                                }
                            }
                        }
                    }
                }
            }.apply {
                checkDataList("LauncherLayoutRowColume getLogicCellX class")
            }.findMethod {
                matcher {
                    paramTypes("com.android.launcher3.model.data.ItemInfo".toClass())
                    returnType(classOf<Int>())
                    addCaller {
                        declaredClass {
                            className("com.android.launcher3.util.OplusIconFallenAnimationManager")
                        }
                    }
                }
            }.apply { checkDataList("LauncherLayoutRowColume getLogicCellX") }.singleOrNull() ?: return

            //列数超过 4 时按 4 处理
            getLogicCellX.className.toClass().resolve().firstMethod {
                name = getLogicCellX.methodName
                parameterCount = 1
                returnType = Int::class
            }.hook {
                after {
                    val res = result<Int>() ?: return@after
                    if (res > 4) result = 4
                }
            }
        }
    }

    /**
     * ColorOS 16（系统版本码 37 至 39）的行列数实现。
     * 宿主类名为 com.android.launcher.UiConfig，使用固定类名拦截行列校验与网格列表生成。
     */
    object LayoutRowColumeV16 : YukiBaseHooker() {
        /** 拦截 UiConfig 的支持校验并返回自定义行列组合，同时限制 IconFallenUtils 的计算列数不超过 4。 */
        override fun onHook() {
            val maxRows = preferences(ModulePrefs).getInt("launcher_layout_max_rows", 6)
            val maxColumns = preferences(ModulePrefs).getInt("launcher_layout_max_columns", 4)

            //Source UiConfig
            "com.android.launcher.UiConfig".toClass().resolve().apply {
                firstMethod { name = "isSupportLayout" }.intercept { true }
                firstMethod { name = "getSupportLayout" }.hook {
                    before {
                        result = ArrayList<Pair<Int, Pair<Int, Int>>>().apply {
                            for (col in 4..maxColumns) {
                                for (row in 6..maxRows) {
                                    add(Pair(col, Pair(row, row + 1)))
                                }
                            }
                        }
                    }
                }
            }

            //Source IconFallenUtils
            "com.android.launcher.iconfallen.IconFallenUtils".toClass().resolve().apply {
                firstMethod {
                    name = "getLogicCellX"
                    returnType = Int::class
                }.hook {
                    after {
                        val res = result<Int>() ?: return@after
                        if (res > 4) result = 4
                    }
                }
            }
        }
    }

    /**
     * ColorOS 15 及更早（系统版本码低于 37）的行列数实现。
     * 放开 UiConfig 的行列校验，并在切换栏布局配置初始化前改写其最小/最大行列数组。
     */
    object LayoutRowColumeV15 : YukiBaseHooker() {
        /** 拦截 UiConfig 校验并改写 ToggleBarLayoutAdapter 的布局上下限，随后生成全部组合。 */
        override fun onHook() {
            //Source UiConfig
            "com.android.launcher.UiConfig".toClass().resolve().apply {
                firstMethod { name = "isSupportLayout" }.intercept { true }
            }
            val maxRows = preferences(ModulePrefs).getInt("launcher_layout_max_rows", 6)
            val maxColumns = preferences(ModulePrefs).getInt("launcher_layout_max_columns", 4)
            //Source ToggleBarLayoutAdapter
            "com.android.launcher.togglebar.adapter.ToggleBarLayoutAdapter".toClass().resolve()
                .apply {
                    firstMethod { name = "initToggleBarLayoutConfigs" }.hook {
                        before {
                            firstFieldOrNull {
                                name = "MIN_MAX_COLUMN"
                                type = ArrayClass(Int::class)
                            }?.get<IntArray>()?.set(1, maxColumns)
                                ?: YLog.debug("LauncherLayoutRowColume -> 缺少 MIN_MAX_COLUMN 字段，跳过列上限改写")
                            firstFieldOrNull {
                                name = "MIN_MAX_ROW"
                                type = ArrayClass(Int::class)
                            }?.get<IntArray>()?.set(1, maxRows)
                                ?: YLog.debug("LauncherLayoutRowColume -> 缺少 MIN_MAX_ROW 字段，跳过行上限改写")
                        }
                    }
                }
        }
    }
}