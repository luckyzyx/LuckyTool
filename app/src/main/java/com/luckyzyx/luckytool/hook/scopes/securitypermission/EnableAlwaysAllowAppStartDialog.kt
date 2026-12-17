package com.luckyzyx.luckytool.hook.scopes.securitypermission

import android.app.Activity
import android.content.DialogInterface
import android.content.res.Configuration
import android.os.Bundle
import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import org.luckypray.dexkit.DexKitBridge

/**
 * 应用启动确认弹窗始终允许“始终允许”与不限时长。
 * 组合两个子 hooker：一个把“允许 30 天”按钮换成“始终允许”，一个移除白名单有效期参数。
 * @property dexKitBridge DexKit 检索桥，仅在 onHook 执行期间可用（由宿主在桥的 use 块内驱动本 hooker）。
 */
class EnableAlwaysAllowAppStartDialog(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

    /**
     * 依次加载按钮替换与有效期清理两个子 hooker，二者都依赖同一个 DexKit 桥。
     */
    override fun onHook() {
        loadHooker(HookAlwaysAllowButton(dexKitBridge))
        loadHooker(HookValidTime(dexKitBridge))
    }

    /**
     * 把启动确认弹窗上的“允许 30 天”按钮改指向“始终允许”文案。
     * @property dexKitBridge 与父 hooker 共享的 DexKit 检索桥，仅在 onHook 执行期间有效。
     */
    class HookAlwaysAllowButton(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

        /**
         * 定位 COUIAlertDialogBuilder 的 setButton 方法，在点击监听器持用弹窗时替换按钮文案资源 id。
         */
        override fun onHook() {
            //Source COUIAlertDialogBuilder
            dexKitBridge.findClass {
                matcher {
                    //17.0.2 起 COUIAlertDialogBuilder 不再持有 ComponentCallbacks 字段，锚点只保留这两个字段
                    fields {
                        addForType(classOf<Configuration>())
                        addForType(classOf<DialogInterface.OnClickListener>())
                    }
                    usingStrings("COUIAlertDialogBuilder")
                }
            }.apply {
                checkDataList("COUIAlertDialogBuilder")

                findMethod {
                    matcher {
                        paramTypes(
                            classOf<Int>(),
                            classOf<DialogInterface.OnClickListener>(),
                            classOf<Boolean>()
                        )
                        addUsingField {
                            type(classOf<Int>())
                        }
                        usingNumbers(android.R.id.button3)
                    }
                }.apply {
                    checkDataList("setButton")

                    // 方法搜索结果为空时放弃该 hook
                    val method = singleOrNull() ?: return@apply
                    method.className.toClass().resolve().apply {
                        firstMethod {
                            name = method.methodName
                            parameters(
                                Int::class,
                                DialogInterface.OnClickListener::class,
                                Boolean::class
                            )
                        }.hook {
                            before {
                                val resId = firstArg().get<Int>() ?: 0
                                val listener = arg(1).get() ?: return@before
                                // 从监听器持有字段取 Activity 以解析宿主字符串资源；取不到则保留原按钮
                                val activity =
                                    listener.asResolver().firstFieldOrNull { type = Activity::class }
                                        ?.get<Activity>()
                                if (activity == null) {
                                    YLog.debug("HookAlwaysAllowButton -> 未找到 Activity 字段，保留原按钮")
                                    return@before
                                }
                                // 任一字符串资源缺失时放弃替换，不写非法资源 id
                                val allow30Id = activity.resources.getIdentifier(
                                    "app_start_dialog_allow_30", "string",
                                    this@HookAlwaysAllowButton.packageName
                                ).takeIf { it > 0 } ?: return@before
                                val alwaysAllowId = activity.resources.getIdentifier(
                                    "app_start_dialog_always_allow", "string",
                                    this@HookAlwaysAllowButton.packageName
                                ).takeIf { it > 0 } ?: return@before
                                // 仅当按钮是“允许 30 天”时替换为“始终允许”
                                if (resId == allow30Id) firstArg().set(alwaysAllowId)
                            }
                        }
                    }
                }
            }
        }
    }

    /**
     * 清除写入白名单 Bundle 的有效期字段，使“始终允许”不再受时间限制。
     * @property dexKitBridge 与父 hooker 共享的 DexKit 检索桥，仅在 onHook 执行期间有效。
     */
    class HookValidTime(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

        /**
         * 定位 OplusPermissionManager 的 putActivityStartWhiteList(Bundle)，执行前移除 valid_time 键。
         */
        override fun onHook() {
            //Source OplusPermissionManager
            dexKitBridge.findClass {
                matcher {
                    fields {
                        addForType("android.os.ISecurityPermissionService")
                    }
                    usingStrings("OplusPermissionManager")
                }
            }.apply {
                checkDataList("OplusPermissionManager")

                findMethod {
                    matcher {
                        paramTypes(classOf<Bundle>())
                        usingStrings("OplusPermissionManager", "putActivityStartWhiteList")
                    }
                }.apply {
                    checkDataList("putActivityStartWhiteList")

                    // 方法搜索结果为空时放弃该 hook
                    val method = singleOrNull() ?: return@apply
                    method.className.toClass().resolve().apply {
                        firstMethod {
                            name = method.methodName
                            parameters(Bundle::class)
                        }.hook {
                            before {
                                val bundle = firstArg().get<Bundle>() ?: return@before
                                // 去掉有效时间后宿主按长期白名单处理
                                bundle.remove("valid_time")
                            }
                        }
                    }
                }
            }
        }
    }
}