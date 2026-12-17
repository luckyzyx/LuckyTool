package com.luckyzyx.luckytool.hook.scopes.packageinstaller

import android.annotation.SuppressLint
import android.app.Activity
import android.widget.Button
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import com.luckyzyx.luckytool.utils.ModulePrefs
import org.luckypray.dexkit.DexKitBridge
import org.luckypray.dexkit.result.MethodData

/**
 * 卸载进度页自动完成 hooker，运行在宿主安装器进程。
 *
 * 开关打开时，在卸载页面初始化视图完成后自动点击“完成”按钮，
 * 省去卸载等待结束后的手动确认。
 */
class HookOPlusUninstallAppProgress(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

    /** 是否在卸载完成后自动点击完成按钮，取自模块设置 auto_click_uninstall_button，默认关闭 */
    val autoDone = preferences(ModulePrefs).getBoolean("auto_click_uninstall_button", false)

    /**
     * 挂点入口：用 DexKit 定位宿主卸载进度页类及其无参 void 的 initView 方法
     * （方法体含 source_info、package_name、package_size 字符串）。
     * 类或方法缺失只记日志并跳过；自动完成开关打开时才安装 hook。
     */
    override fun onHook() {
        //Source OPlusUninstallAppProgress
        val progressClass = dexKitBridge.findClass {
            matcher {
                className("com.android.packageinstaller.oplus.OPlusUninstallAppProgress")
            }
        }.apply {
            checkDataList("OPlusUninstallAppProgress")
        }
        val initView = progressClass.findMethod {
            matcher {
                paramCount(0)
                returnType(Void.TYPE)
                usingStrings("source_info", "package_name", "package_size")
            }
        }.apply {
            checkDataList("initView")
        }.singleOrNull() ?: return

        if (autoDone) hookAutoDone(initView)
    }

    /**
     * 在已定位的 initView 方法上挂 after 回调：原方法返回后找到
     * complete_button 并模拟点击；查找与点击都包在 runCatching 中，
     * 异常只记日志，不影响卸载流程。
     */
    @SuppressLint("DiscouragedApi")
    fun hookAutoDone(initView: MethodData) {
        initView.className.toClass().resolve().apply {
            val initViewMethod = firstMethodOrNull { name = initView.methodName }
            if (initViewMethod == null) {
                YLog.error("HookOPlusUninstallAppProgress: initView method not found after resolve")
                return@apply
            }
            initViewMethod.hook {
                after {
                    runCatching {
                        val activity = instance<Activity>()
                        activity.findViewById<Button>(
                            activity.resources.getIdentifier(
                                "complete_button", "id",
                                this@HookOPlusUninstallAppProgress.packageName
                            )
                        )?.performClick()
                    }.onFailure {
                        YLog.error("HookOPlusUninstallAppProgress: click complete button failed", it)
                    }
                }
            }
        }
    }
}