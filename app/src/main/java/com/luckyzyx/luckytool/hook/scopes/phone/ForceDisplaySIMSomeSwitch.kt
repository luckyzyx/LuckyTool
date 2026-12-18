package com.luckyzyx.luckytool.hook.scopes.phone

import android.content.Context
import android.view.View
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import com.luckyzyx.luckytool.utils.ModulePrefs
import org.luckypray.dexkit.DexKitBridge
import org.luckypray.dexkit.query.enums.StringMatchType

/**
 * 双卡与移动网络（OplusSimInfoActivity）中强制显示部分被宿主隐藏的开关项。
 *
 * 宿主按运营商/设备条件决定是否显示「VoLTE 通话」与「首选网络类型」两个开关：
 * 在对应更新方法执行前，把表示「显示」的 Boolean 参数改成 true，即可让开关固定显示。
 * 两个开关各自受模块设置控制，互不影响。
 */
class ForceDisplaySIMSomeSwitch(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

    /**
     * 定位宿主活动类及两个开关的更新方法并挂 hook。
     *
     * 活动类按包名前缀与字段类型定位；两个更新方法分别按字符串特征和所引用的偏好控件类型定位。
     * 每个方法单独判空，某个方法缺失时只跳过对应开关，另一个开关仍会生效。
     */
    override fun onHook() {
        //是否强制显示 VoLTE 通话开关
        val volteCall = preferences(ModulePrefs).getBoolean("force_display_volte_calls", false)
        //是否强制显示首选网络类型开关
        val preferredNetwork =
            preferences(ModulePrefs).getBoolean("force_display_preferred_network_type", false)

        //Source OplusSimInfoActivity
        dexKitBridge.findClass {
            matcher {
                className(
                    "com.android.simsettings.activity.OplusSimInfoActivity",
                    StringMatchType.StartsWith
                )
                addFieldForType(classOf<Context>())
                addFieldForType(classOf<String>())
                addFieldForType(classOf<Boolean>())
                addFieldForType(classOf<View>())
            }
        }.apply {
            checkDataList("ForceDisplaySIMSomeSwitch Clazz")

            //Source OplusSimInfoActivity changeVolteSwitchConfig
            findMethod {
                matcher {
                    paramTypes(classOf<Int>(), null, null)
                    returnType(Void.TYPE)
                    usingNumbers(1, 2, 3, 4, 7)
                    usingStrings("changeVolteSwitchConfig", "SIMS_OplusSimInfoActivity")
                    addUsingField {
                        type("com.coui.appcompat.preference.COUISwitchPreference")
                    }
                }
            }.apply {
                checkDataList("ForceDisplaySomeSwitch changeVolteSwitchConfig")
            }.singleOrNull()?.let { method ->
                method.className.toClass().resolve().apply {
                    firstMethodOrNull {
                        name = method.methodName
                        parameters {
                            it[0] == classOf<Int>()
                                    && it.contains(classOf<Boolean>())
                                    && it.contains(classOf<String>())
                        }
                        parameterCount = 3
                    }?.hook {
                        before {
                            //开关关闭或参数形态变化（找不到 Boolean 参数）时一律不动原参数
                            if (!volteCall) return@before
                            runCatching {
                                val type = firstArg().get<Int>() ?: 0
                                val bool = args.find { it is Boolean } ?: return@runCatching
                                val index = args.indexOf(bool)
                                if (index == -1) return@runCatching
                                //仅 VoLTE 项（type == 1）强制置为显示
                                if (type == 1) arg(index).set(true)
                            }.onFailure {
                                YLog.error("ForceDisplaySIMSomeSwitch: changeVoLTE switch failed", it)
                            }
                        }
                    } ?: YLog.error("ForceDisplaySIMSomeSwitch: changeVolteSwitchConfig method not found")
                }
            } ?: YLog.error("ForceDisplaySIMSomeSwitch: changeVolteSwitchConfig not found")

            //Source OplusSimInfoActivity changeNetworkModeConfig
            findMethod {
                matcher {
                    paramTypes(classOf<Int>(), null, null)
                    returnType(Void.TYPE)
                    usingNumbers(1, 2, 5)
                    usingStrings("changeNetworkModeConfig", "SIMS_OplusSimInfoActivity")
                    addUsingField {
                        type("com.coui.appcompat.preference.COUIJumpPreference")
                    }
                }
            }.apply {
                checkDataList("ForceDisplaySomeSwitch changeNetworkModeConfig")
            }.singleOrNull()?.let { method ->
                method.className.toClass().resolve().apply {
                    firstMethodOrNull {
                        name = method.methodName
                        parameters {
                            it[0] == classOf<Int>()
                                    && it.contains(classOf<Boolean>())
                                    && it.contains(classOf<String>())
                        }
                        parameterCount = 3
                    }?.hook {
                        before {
                            //开关关闭或参数形态变化（找不到 Boolean 参数）时一律不动原参数
                            if (!preferredNetwork) return@before
                            runCatching {
                                val type = firstArg().get<Int>() ?: 0
                                val bool = args.find { it is Boolean } ?: return@runCatching
                                val index = args.indexOf(bool)
                                if (index == -1) return@runCatching
                                //仅首选网络项（type == 1）强制置为显示
                                if (type == 1) arg(index).set(true)
                            }.onFailure {
                                YLog.error("ForceDisplaySIMSomeSwitch: changeNetworkMode switch failed", it)
                            }
                        }
                    } ?: YLog.error("ForceDisplaySIMSomeSwitch: changeNetworkModeConfig method not found")
                }
            } ?: YLog.error("ForceDisplaySIMSomeSwitch: changeNetworkModeConfig not found")
        }
    }
}