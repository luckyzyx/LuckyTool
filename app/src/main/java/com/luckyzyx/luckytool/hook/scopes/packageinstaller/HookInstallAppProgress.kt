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

/**
 * 安装进度页增强 hooker，运行在宿主安装器进程。
 *
 * 按模块设置提供两项能力：隐藏安装页的推荐广告位（remove_install_ads），
 * 以及安装成功后自动点击完成按钮（auto_click_install_button）。
 * 页面创建与安装结果回调分别在 onCreate 和混淆 Handler 的 handleMessage 中拦截。
 */
class HookInstallAppProgress(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

    /** 安装结果消息常量 */
    companion object {
        /** 安装结果消息的 what，同一条消息里 arg1 为 0 表示安装成功 */
        private const val MESSAGE_INSTALL_FINISHED = 1
    }

    /** 是否隐藏安装页的推荐广告位，取自模块设置 remove_install_ads，默认关闭 */
    val removeAds = preferences(ModulePrefs).getBoolean("remove_install_ads", false)

    /** 是否在安装成功后自动点击完成按钮，取自模块设置 auto_click_install_button，默认关闭 */
    val autoDone = preferences(ModulePrefs).getBoolean("auto_click_install_button", false)

    /**
     * 挂点入口：两项开关都关闭时直接返回；否则用 DexKit 定位安装页的 onCreate
     * 与混淆后的安装结果 Handler 的 handleMessage，任一查询无结果只记日志并跳过，
     * 避免在信息不足时挂上不完整的 hook。
     */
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

    /**
     * 在已定位的 onCreate 与 handleMessage 上安装链式拦截。
     *
     * onCreate 回调先保存页面实例再继续原实现，随后按开关隐藏广告位；
     * handleMessage 回调先让原实现更新界面，再按开关隐藏广告位，
     * 并在消息表示安装成功且自动完成开启时点击完成按钮。
     * 两个回调结尾都返回 null（原实现已由 proceed() 执行），UI 操作各自包在
     * runCatching 中，异常只记日志、不向宿主消息循环抛出。
     */
    fun hookProgress(onCreate: MethodData, handleMessage: MethodData) {
        var activity: Activity? = null

        onCreate.className.toClass().resolve().apply {
            val onCreateMethod = firstMethodOrNull {
                name = onCreate.methodName
                parameters(Bundle::class)
            }
            if (onCreateMethod == null) {
                YLog.error("HookInstallAppProgress: onCreate method not found after resolve")
                return@apply
            }
            onCreateMethod.intercept {
                activity = instance<Activity>()
                proceed()
                if (removeAds) {
                    runCatching {
                        activity?.removeViews()
                    }.onFailure {
                        YLog.error("HookInstallAppProgress: hide install ads failed", it)
                    }
                }
                null
            }
        }
        handleMessage.className.toClass().resolve().apply {
            val handleMessageMethod = firstMethodOrNull { name = handleMessage.methodName }
            if (handleMessageMethod == null) {
                YLog.error("HookInstallAppProgress: handleMessage method not found after resolve")
                return@apply
            }
            handleMessageMethod.intercept {
                val message = firstArg<Message>()
                proceed()
                //回调所在的 Handler 只持有页面实例，没有页面本身可用的解析入口
                val current = activity ?: return@intercept null
                //结果回调会把广告位再铺一遍，每轮回调结束都收一次
                if (removeAds) {
                    runCatching {
                        current.removeViews()
                    }.onFailure {
                        YLog.error("HookInstallAppProgress: hide install ads failed", it)
                    }
                }
                //what = 1 是安装结束，arg1 = 0 是安装成功
                if (autoDone && message?.what == MESSAGE_INSTALL_FINISHED && message.arg1 == 0) {
                    runCatching {
                        current.clickDone()
                    }.onFailure {
                        YLog.error("HookInstallAppProgress: click done button failed", it)
                    }
                }
                null
            }
        }
    }

    /**
     * 按资源 ID 隐藏安装页的推荐广告位：suggest_A_scroll_layout 与 install_done_suggest_B。
     * 资源不存在（宿主改版或未下发）时对应 View 为空，静默跳过。
     */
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