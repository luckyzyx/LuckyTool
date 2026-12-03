package com.luckyzyx.luckytool.hook.scopes.packageinstaller

import android.annotation.SuppressLint
import android.app.Activity
import android.os.Bundle
import android.os.Message
import android.view.View
import androidx.core.view.isVisible
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import com.luckyzyx.luckytool.utils.ModulePrefs
import org.luckypray.dexkit.DexKitBridge
import org.luckypray.dexkit.query.enums.StringMatchType
import org.luckypray.dexkit.result.MethodData

class HookInstallAppProgress(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

    companion object {
        /** 安装结果消息的 what，同一条消息里 arg1 为 0 表示安装成功 */
        private const val MESSAGE_INSTALL_FINISHED = 1
    }

    val removeAds = preferences(ModulePrefs).getBoolean("remove_install_ads", false)
    val autoDone = preferences(ModulePrefs).getBoolean("auto_click_install_button", false)

    override fun onHook() {
        if (!removeAds && !autoDone) return

        //Source InstallAppProgress
        val progressClasses = dexKitBridge.findClass {
            matcher {
                className(
                    "com.android.packageinstaller.oplus.InstallAppProgress",
                    StringMatchType.StartsWith
                )
            }
        }.checkDataList("InstallAppProgress", onlyOne = false)

        //页面内容（含广告位与完成按钮）在 onCreate 里一次建好，不再有独立的初始化方法
        val onCreate = progressClasses.findMethod {
            matcher {
                name("onCreate")
                paramTypes(classOf<Bundle>())
            }
        }.checkDataList("onCreate").singleOrNull()

        //安装结果回调搬进了独立的 Handler 子类，类名被混淆，只能靠它在回调里发出的广播字符串反查
        val handleMessage = dexKitBridge.findClass {
            matcher {
                usingStrings(
                    "oplus.intent.action.VIRUS_APK_INSTALLED",
                    "oplus.permission.OPLUS_COMPONENT_SAFE"
                )
            }
        }.apply {
            checkDataList("InstallResultHandler")
        }.findMethod {
            matcher { name("handleMessage") }
        }.checkDataList("handleMessage").singleOrNull()

        if (onCreate == null || handleMessage == null) {
            YLog.error(
                "HookInstallAppProgress: hook not applied " +
                    "(onCreate=${onCreate != null}, handleMessage=${handleMessage != null})"
            )
            return
        }
        hookProgress(onCreate, handleMessage)
    }

    fun hookProgress(onCreate: MethodData, handleMessage: MethodData) {
        var activity: Activity? = null

        onCreate.className.toClass().resolve().apply {
            firstMethod {
                name = onCreate.methodName
                parameters(Bundle::class)
            }.intercept {
                activity = instance<Activity>()
                proceed()
                if (removeAds) activity?.removeViews()
                null
            }
        }
        handleMessage.className.toClass().resolve().apply {
            firstMethod { name = handleMessage.methodName }.intercept {
                val message = firstArg<Message>()
                proceed()
                //回调所在的 Handler 只持有页面实例，没有页面本身可用的解析入口
                val current = activity ?: return@intercept null
                //结果回调会把广告位再铺一遍，每轮回调结束都收一次
                if (removeAds) current.removeViews()
                //what = 1 是安装结束，arg1 = 0 是安装成功
                if (autoDone && message?.what == MESSAGE_INSTALL_FINISHED && message.arg1 == 0) {
                    current.clickDone()
                }
                null
            }
        }
    }

    @SuppressLint("DiscouragedApi")
    private fun Activity.removeViews() {
        findViewById<View>(
            resources.getIdentifier(
                "suggest_A_scroll_layout", "id",
                this@HookInstallAppProgress.packageName
            )
        )?.isVisible = false
        findViewById<View>(
            resources.getIdentifier(
                "install_done_suggest_B", "id",
                this@HookInstallAppProgress.packageName
            )
        )?.isVisible = false
    }

    /** 安装成功后可见的完成按钮有两套，只有可见的那个可点 */
    @SuppressLint("DiscouragedApi")
    private fun Activity.clickDone() {
        arrayOf("done_button", "done_button_main").forEach { name ->
            val button = findViewById<View>(
                resources.getIdentifier(
                    name, "id",
                    this@HookInstallAppProgress.packageName
                )
            )
            if (button != null && button.isVisible) {
                button.performClick()
                return
            }
        }
    }
}
