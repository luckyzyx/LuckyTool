package com.luckyzyx.luckytool.hook.scopes.packageinstaller

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.widget.Button
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import com.luckyzyx.luckytool.utils.ModulePrefs
import org.luckypray.dexkit.DexKitBridge
import org.luckypray.dexkit.result.MethodData

/**
 * 卸载确认活动（UninstallerActivity）的 hooker：在卸载确认框显示完成后，自动点击宿主自己的确认按钮，
 * 省去每次卸载都要手动点确认的步骤。仅在模块开关开启时生效。
 */
class HookUninstallerActivity(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

    /** 是否自动点击卸载确认按钮，对应设置项 auto_click_uninstall_button */
    val autoUninstall = preferences(ModulePrefs).getBoolean("auto_click_uninstall_button", false)

    /**
     * 用 DexKit 定位卸载确认活动的确认框显示方法，并按开关决定是否挂接自动点击。
     * 定位不到时直接放弃本次 hook，不抛错影响宿主进程。
     */
    override fun onHook() {
        //Source UninstallerActivity
        dexKitBridge.findClass {
            matcher {
                className("com.android.packageinstaller.UninstallerActivity")
            }
        }.apply {
            checkDataList("UninstallerActivity")

            val showUninstallConfirmation = findMethod {
                matcher {
                    paramTypes(classOf<Intent>())
                    returnType(Void.TYPE)
                    addUsingField { type(classOf<Boolean>()) }
                    usingStrings("isUninstalledFont")
                }
            }.checkDataList("showUninstallConfirmation").singleOrNull() ?: return

            if (autoUninstall) hookAutoUninstall(showUninstallConfirmation)
        }
    }

    /**
     * 挂接 [showUninstallConfirmation]：原方法返回时确认按钮已可用，此时在当前活动实例上找到
     * 宿主确认按钮（ok_button）并模拟点击。按钮缺失或调用异常只记日志，不向宿主回调外抛错。
     */
    @SuppressLint("DiscouragedApi")
    fun hookAutoUninstall(showUninstallConfirmation: MethodData) {
        showUninstallConfirmation.className.toClass().resolve().apply {
            firstMethodOrNull {
                name = showUninstallConfirmation.methodName
                parameters(Intent::class)
            }?.hook {
                after {
                    runCatching {
                        val activity = instance<Activity>()
                        activity.findViewById<Button>(
                            activity.resources.getIdentifier(
                                "ok_button", "id",
                                this@HookUninstallerActivity.packageName
                            )
                        )?.performClick()
                    }.onFailure {
                        YLog.error("HookUninstallerActivity: auto click uninstall button failed", it)
                    }
                }
            } ?: YLog.error("HookUninstallerActivity: showUninstallConfirmation method not found")
        }
    }

}