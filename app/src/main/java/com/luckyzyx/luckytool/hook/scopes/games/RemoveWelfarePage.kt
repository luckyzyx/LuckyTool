package com.luckyzyx.luckytool.hook.scopes.games

import android.view.View
import androidx.core.view.isVisible
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.condition.type.VagueType
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import org.luckypray.dexkit.DexKitBridge

/**
 * 移除游戏助手福利页入口：存在 `MainPanelView` 时拦截其面板列表设置方法，只保留第一项（主面板）；
 * 新版类缺失时退回 `MainPanelFragment`，移除“福利”按钮并隐藏导航栏里的福利项。
 * 运行在游戏助手宿主进程；定位不到目标时记日志跳过，不向宿主抛异常。
 */
class RemoveWelfarePage(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

    /**
     * 按宿主版本选择福利页移除路径：有 `MainPanelView` 走新版列表裁剪，否则走旧版 Fragment 与导航按钮隐藏。
     * `dexKitBridge` 仅在本次回调内有效，所有 DexKit 查询都在这里一次做完。
     */
    override fun onHook() {
        val mainPanelView = "business.mainpanel.MainPanelView".toClassOrNull()
        if (mainPanelView == null) {
            // 没有 MainPanelView 说明是旧版结构：按钮表在 MainPanelFragment，导航项类型存在 NavigationRadioButton 的字段里
            "business.mainpanel.main.MainPanelFragment".toClassOrNull()?.resolve()?.apply {
                firstMethodOrNull { name = "addRadioButton" }?.hook {
                    before {
                        // “福利”按钮直接从导航里移除
                        runCatching {
                            if ((firstArg().get<String>() ?: "") == "welfare") result = null
                        }.onFailure { YLog.debug("RemoveWelfarePage -> addRadioButton 处理失败", it) }
                    }
                }
                firstMethodOrNull { name = "initView" }?.hook {
                    after {
                        // initView 构建完 navButtonMap 后，删掉其中的 “welfare” 键
                        runCatching {
                            firstFieldOrNull { name = "navButtonMap" }?.of(instance)
                                ?.get<HashMap<String, Any>>()
                                ?.remove("welfare")
                        }.onFailure { YLog.debug("RemoveWelfarePage -> 移除 navButtonMap 福利项失败", it) }
                    }
                }
            } ?: YLog.debug("RemoveWelfarePage -> 未找到 MainPanelFragment，跳过旧版入口处理")

            // 先定位导航按钮类，再在类上找“写入按钮类型”对应的字段与设置方法
            val navigationClass = dexKitBridge.findClass {
                matcher {
                    className("business.mainpanel.view.NavigationRadioButton")
                }
            }.apply {
                checkDataList("RemoveWelfarePage NavigationRadioButton class")
            }.singleOrNull()
            if (navigationClass == null) {
                YLog.error("RemoveWelfarePage -> 未找到 NavigationRadioButton 类")
                return
            }
            val typeField = navigationClass.findField {
                matcher {
                    type(classOf<String>())
                    addReadMethod {
                        paramTypes(null, classOf<Boolean>(), classOf<Boolean>())
                        returnType(Void.TYPE)
                        usingStrings("perf", "tool")
                    }
                    declaredClass {
                        usingStrings("NavigationRadioButton")
                    }
                }
            }.apply {
                checkDataList("RemoveWelfarePage NavigationRadioButton")
            }.singleOrNull()
            if (typeField == null) {
                YLog.error("RemoveWelfarePage -> 未找到 NavigationRadioButton 类型字段")
                return
            }
            typeField.className.toClass().resolve().apply {
                firstMethodOrNull {
                    parameters(VagueType, Boolean::class, Boolean::class)
                    returnType = Void.TYPE
                }?.hook {
                    before {
                        // 运行时按实例读取字段值；字段读不到时保持原可见性，不猜按钮类型
                        runCatching {
                            val type = firstFieldOrNull { name = typeField.fieldName }?.of(instance)?.get<String>()
                            if (type == "welfare") instance<View>().isVisible = false
                        }.onFailure { YLog.debug("RemoveWelfarePage -> 隐藏福利导航按钮失败", it) }
                    }
                } ?: YLog.debug("RemoveWelfarePage -> 未找到 NavigationRadioButton 类型设置方法，跳过")
            }
            return
        }

        //Source MainPanelView
        mainPanelView.resolve().apply {
            firstMethodOrNull {
                parameters { it[0] == classOf<List<*>>() && it[1] == classOf<Boolean>() }
                parameterCount { it in 2..3 }
                returnType = Void.TYPE
            }?.hook {
                before {
                    // 列表只保留第一项（主面板），福利等其余面板项被裁掉；列表为空时保持原样
                    runCatching {
                        val list = firstArg().get<List<Any>>() ?: emptyList()
                        val first = list.getOrNull(0) ?: return@runCatching
                        firstArg().set(ArrayList(arrayListOf(first)))
                    }.onFailure { YLog.debug("RemoveWelfarePage -> 裁剪面板列表失败", it) }
                }
            } ?: YLog.debug("RemoveWelfarePage -> 未找到 MainPanelView 列表设置方法，跳过")
        }
    }
}