package com.luckyzyx.luckytool.hook.scopes.settings

import com.highcapable.kavaref.KavaRef.Companion.asResolver
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.getOSVersionCode

/**
 * 强制显示「密码管理」设置项，运行在设置进程。
 * 不同版本隐藏入口的方式不同：API 30 起宿主通过 isPreferenceNotAvailable 判断不可用，
 * 旧版本则在 displayPreference/updateState 中把该 preference 置为不可见。这里按版本加载对应 hooker，
 * 让入口始终可用且可见。
 */
object ForceDisplayPasswordManagementSettings : YukiBaseHooker() {

    /** 按系统版本挑选实现：API 30 及以上拦截不可用判断，旧版本在展示后强制置为可见 */
    override fun onHook() {
        if (getOSVersionCode >= 30) loadHooker(PasswordManagementSettings)
        else loadHooker(PasswordManagementSettingsV13)
    }

    /** 新版本实现：拦截密码管理控制器的不可用判断并恒返回 false（可用） */
    object PasswordManagementSettings : YukiBaseHooker() {
        /** 安装 hook：让 isPreferenceNotAvailable 返回 false */
        override fun onHook() {
            //Source PasswordManagerPreferenceController
            "com.oplus.settings.feature.password.controller.PasswordManagerPreferenceController".toClass()
                .resolve().apply {
                    firstMethod { name = "isPreferenceNotAvailable" }.intercept { false }
                }
        }
    }

    /** 旧版本实现：在宿主绑定或刷新后把 key_password_manager 对应的 preference 强制设为可见 */
    object PasswordManagementSettingsV13 : YukiBaseHooker() {
        /** 安装 hook：拦截 displayPreference 与 updateState，在原实现之后把密码管理项置为可见 */
        override fun onHook() {
            //Source PasswordManagerPreferenceController
            "com.oplus.settings.feature.password.controller.PasswordManagerPreferenceController".toClass()
                .resolve().apply {
                    firstMethod { name = "displayPreference" }.hook {
                        after {
                            val preferenceScreen = firstArg().get() ?: return@after
                            // 运行期按实例查找 preference，缺失时记录日志并保留宿主结果
                            val preference = preferenceScreen.asResolver().firstMethodOrNull {
                                name = "findPreference"
                                parameters(CharSequence::class)
                                superclass()
                            }?.invoke("key_password_manager") ?: run {
                                YLog.error("ForceDisplayPasswordManagementSettings 未找到 key_password_manager")
                                return@after
                            }
                            val setVisible = preference.asResolver().firstMethodOrNull {
                                name = "setVisible"
                                parameters(Boolean::class)
                                superclass()
                            } ?: run {
                                YLog.error("ForceDisplayPasswordManagementSettings 未找到 setVisible")
                                return@after
                            }
                            setVisible.invoke(true)
                        }
                    }
                    firstMethod { name = "updateState" }.hook {
                        after {
                            val preference = firstArg().get() ?: return@after
                            // 刷新状态时同样强制可见；找不到方法就保持宿主原可见性
                            val setVisible = preference.asResolver().firstMethodOrNull {
                                name = "setVisible"
                                parameters(Boolean::class)
                                superclass()
                            } ?: run {
                                YLog.error("ForceDisplayPasswordManagementSettings 未找到 setVisible")
                                return@after
                            }
                            setVisible.invoke(true)
                        }
                    }
                }
        }
    }
}