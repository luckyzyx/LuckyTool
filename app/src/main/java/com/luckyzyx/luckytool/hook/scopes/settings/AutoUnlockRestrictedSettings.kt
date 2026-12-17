package com.luckyzyx.luckytool.hook.scopes.settings

import android.content.Context
import android.content.Intent
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import com.luckyzyx.luckytool.utils.EcmUtils
import com.luckyzyx.luckytool.utils.getOSVersionCode
import org.luckypray.dexkit.DexKitBridge

/**
 * 自动解锁受限设置（settings 进程）。
 * 拦截受限偏好点击前的检查：当设置被设备管理器或 AppOps 标记为禁用时，先解除限制再放行点击，
 * 避免进入系统弹出的"受限设置"说明页。按系统版本选择定位方案：
 * - Android 14 及以上：按类结构用 DexKit 定位 RestrictedPreferenceHelper 及其禁用判定方法；
 * - 低版本：直接从固定类名解析。
 *
 * @property dexKitBridge onCreate 阶段传入的 DexKit 桥，仅在 [onHook] 内使用，调用返回后即失效
 */
class AutoUnlockRestrictedSettings(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

    /**
     * 按系统版本装载对应实现：Android 14 及以上用结构定位，旧版本用固定类名。
     */
    override fun onHook() {
        val osCode = getOSVersionCode

        if (osCode >= 34) loadHooker(RestrictedSettings)
        else loadHooker(RestrictedSettingsV14(dexKitBridge))
    }

    /**
     * Android 14 以下的实现：通过固定类名定位受限偏好点击入口。
     */
    object RestrictedSettings : YukiBaseHooker() {

        /**
         * 拦截 RestrictedPreferenceHelper.performClick：点击时若带有目标包名，
         * 先自动解锁该应用的受限设置并刷新禁用标记，再吞掉这次点击。
         */
        override fun onHook() {
            //Source RestrictedPreferenceHelper
            "com.oplus.settings.widget.preference.RestrictedPreferenceHelper".toClass().resolve()
                .apply {
                    firstMethod {
                        name = "performClick"
                        emptyParameters()
                        returnType = Boolean::class
                    }.hook {
                        // 经典 before 回调：依赖缺失或解锁失败时直接不修改 result，保留原生点击流程
                        before {
                            val context = firstFieldOrNull { type = Context::class }?.of(instance)
                                ?.get<Context>()
                            if (context == null) {
                                YLog.debug("AutoUnlockRestrictedSettings -> 未找到 Context 字段，跳过")
                                return@before
                            }
                            val intent = firstFieldOrNull { type = Intent::class }?.of(instance)
                                ?.get<Intent>()
                            if (intent == null) {
                                YLog.debug("AutoUnlockRestrictedSettings -> 未找到 Intent 字段，跳过")
                                return@before
                            }
                            val packName =
                                intent.getStringExtra("android.intent.extra.PACKAGE_NAME")
                            if (packName == null) {
                                YLog.debug("AutoUnlockRestrictedSettings -> 点击意图缺少包名，跳过")
                                return@before
                            }
//                        val permissionName = intent.getStringExtra("android.intent.extra.SUBJECT")
//                            ?: return@before
//                            val uid = intent.getIntExtra("android.intent.extra.UID", -1)
                            // 解锁动作内部使用抛错式查找，必须兜住异常；失败就放行原生流程
                            val unlocked = runCatching {
                                EcmUtils(context).autoUnlockRestrictedSettings(packName)
                            }.onFailure {
                                YLog.error("AutoUnlockRestrictedSettings -> 自动解锁受限设置失败", it)
                            }.isSuccess
                            if (!unlocked) return@before
                            val setDisabledByEcm = firstMethodOrNull {
                                name = "setDisabledByEcm"
                                parameters(Intent::class)
                                returnType = Boolean::class
                            }
                            if (setDisabledByEcm == null) {
                                YLog.debug("AutoUnlockRestrictedSettings -> 未找到 setDisabledByEcm，跳过")
                                return@before
                            }
                            val refreshed = runCatching {
                                setDisabledByEcm.of(instance).invoke(null)
                            }.onFailure {
                                YLog.error("AutoUnlockRestrictedSettings -> 刷新禁用标记失败", it)
                            }.isSuccess
                            if (!refreshed) return@before
                            result = false
                        }
                    }
                }
        }
    }

    /**
     * Android 14 及以上的实现：类名被混淆，用 DexKit 按字段/方法结构与调用关系定位。
     *
     * @property dexKitBridge onCreate 阶段传入的 DexKit 桥，仅在 [onHook] 内使用
     */
    class RestrictedSettingsV14(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

        /**
         * 先用 DexKit 找出受限偏好助手类及其禁用判定方法、相关字段，
         * 再对判定方法挂经典 before：禁用时自动解锁并把禁用标记清零。
         */
        override fun onHook() {
            // 写回判定方法的返回值：false 表示设备管理器和 AppOps 均未禁用受限设置
            val limit = false
            //Source RestrictedPreferenceHelper
            dexKitBridge.findClass {
                matcher {
                    fields {
                    addForType(classOf<Context>())
                        addForType(classOf<String>())
                        addForType(classOf<Boolean>())
                        addForType(classOf<Int>())
                    }
                    methods {
                        add {
                            paramCount(0)
                            returnType(classOf<Boolean>())
                        }
                        add {
                            paramCount(0)
                            returnType(Void.TYPE)
                        }
                        add {
                        paramTypes(classOf<Boolean>())
                            returnType(classOf<Boolean>())
                        }
                    }
                    usingStrings("RestrictedPreferenceHelper")
                }
            }.apply {
                checkDataList("AutoUnlockRestrictedSettings findClass")
                // 被 performClick 调用、且读取上下文/uid/包名/布尔字段的无参布尔方法即禁用判定
                val findMethod = findMethod {
                    matcher {
                        paramCount(0)
                        returnType(classOf<Boolean>())
                        addCaller {
                            name("performClick")
                            returnType(Void.TYPE)
                        }
                        addUsingField {
                        field { type(classOf<Context>()) }
                            field { type(classOf<Int>()) }
                            field { type(classOf<String>()) }
                            field { type(classOf<Boolean>()) }
                        }
                    }
                }.checkDataList("AutoUnlockRestrictedSettings findMethod").singleOrNull()
                if (findMethod == null) {
                    YLog.debug("AutoUnlockRestrictedSettings -> 未定位到禁用判定方法，跳过")
                    return@apply
                }

                // 判定方法读取的所有字段，用于区分设备管理员禁用标记与 AppOps 禁用标记
                val fields = findField {
                    matcher {
                        addReadMethod {
                            name(findMethod.methodName)
                            paramCount(0)
                            returnType(classOf<Boolean>())
                        }
                    }
                }.checkDataList("AutoUnlockRestrictedSettings findFields", onlyOne = false)

                // AppOps 禁用标记：被判定方法读取、且被布尔参数的写方法写入的布尔字段
                val appops = findField {
                    matcher {
                        type(classOf<Boolean>())
                        addReadMethod {
                            name(findMethod.methodName)
                            paramCount(0)
                            returnType(classOf<Boolean>())
                        }
                        addWriteMethod {
                        paramTypes(classOf<Boolean>().name)
                            returnType(classOf<Boolean>())
                        }
                    }
                }.checkDataList("AutoUnlockRestrictedSettings findField AppOps").singleOrNull()
                if (appops == null) {
                    YLog.debug("AutoUnlockRestrictedSettings -> 未定位到 AppOps 禁用字段，跳过")
                    return@apply
                }

                // 排除 AppOps 字段后剩下的布尔字段即设备管理员禁用标记
                val admin =
                    fields.filter { it.typeName == classOf<Boolean>().name }.toMutableList()
                        .apply {
                            removeIf { it.fieldName == appops.fieldName }
                        }.firstOrNull()
                if (admin == null) {
                    YLog.debug("AutoUnlockRestrictedSettings -> 未定位到设备管理员禁用字段，跳过")
                    return@apply
                }

//                val uidname =
//                    fields.find { it.typeName == Int::class.java.name }?.fieldName ?: "uid"
                // 包名字段找不到时退回常见命名，后续取不到就保持原值不处理
                val packname = fields.find { it.typeName == classOf<String>().name }?.fieldName
                    ?: "packageName"

                findMethod.className.toClass().resolve().apply {
                    firstMethod {
                        name = findMethod.methodName
                        emptyParameters()
                        returnType = Boolean::class
                    }.hook {
                        // 经典 before 回调：任一字段缺失或处理失败都直接放行原生判定
                        before {
                            val context =
                                firstFieldOrNull { type = Context::class }?.of(instance)
                                    ?.get<Context>()
                            if (context == null) {
                                YLog.debug("AutoUnlockRestrictedSettings -> 未找到 Context 字段，跳过")
                                return@before
                            }
                            val disabledAdmin =
                                firstFieldOrNull { name = admin.fieldName }?.of(instance)
                                    ?.get<Boolean>() ?: false
                            val disabledAppOps =
                                firstFieldOrNull { name = appops.fieldName }?.of(instance)
                                    ?.get<Boolean>() ?: false
                            // 设备管理员已禁用时无法解锁，保持原生结果
                            if (disabledAdmin) return@before
                            // 仅 AppOps 禁用时执行自动解锁
                            if (disabledAppOps) {
//                                val uid =
//                                    firstField { name = uidname }.of(instance).get<Int>() ?: -1
                                val packName =
                                    firstFieldOrNull { name = packname }?.of(instance)
                                        ?.get<String>() ?: ""
                                // 解锁动作内部使用抛错式查找，必须兜住异常；失败就放行原生流程
                                val unlocked = runCatching {
                                    EcmUtils(context).autoUnlockRestrictedSettings(packName)
                                }.onFailure {
                                    YLog.error("AutoUnlockRestrictedSettings -> 自动解锁受限设置失败", it)
                                }.isSuccess
                                if (!unlocked) return@before
                                // 按 DexKit 结构定位到的布尔参数写方法，用于清除 AppOps 禁用标记
                                val setDisabledByAppOps = firstMethodOrNull {
                                    parameters(Boolean::class)
                                    returnType = Boolean::class
                                }
                                if (setDisabledByAppOps == null) {
                                    YLog.debug("AutoUnlockRestrictedSettings -> 未找到禁用标记写方法，跳过")
                                    return@before
                                }
                                val refreshed = runCatching {
                                    setDisabledByAppOps.of(instance).invoke(limit)
                                }.onFailure {
                                    YLog.error("AutoUnlockRestrictedSettings -> 刷新禁用标记失败", it)
                                }.isSuccess
                                if (!refreshed) return@before
                                result = limit
                            }
                        }
                    }
                }
            }
        }
    }
}