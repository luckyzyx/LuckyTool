package com.luckyzyx.luckytool.hook.scopes.settings

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.createInstance
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog

/**
 * 从应用详情等页面跳到无障碍设置时，自动定位到发起跳转的应用所对应的无障碍服务开关页。
 * 在宿主设置进程内拦截 SettingsActivity.onCreate：当 Intent action 为无障碍设置且 referrer 带包名时，
 * 借助宿主的 AccessibilityDataHelper 取该包名的配置 Bundle，再直接启动预置了该 Bundle 的子设置页。
 */
object AutoJumpAccessibilitySettings : YukiBaseHooker() {

    /**
     * 预解析可选辅助类 AccessibilityDataHelper 及其加载方法，再拦截 SettingsActivity.onCreate 完成跳转。
     */
    override fun onHook() {
        // 辅助类与加载方法随版本可能存在差异，只在 onHook 预解析一次，运行期不再做抛错式查找
        val helperClass =
            "com.oplus.settings.feature.accessibility.controller.AccessibilityDataHelper"
                .toClassOrNull()
        val loadInfosMethod = helperClass?.resolve()?.firstMethodOrNull { name = "loadAccessibilityInfos" }

        //Source SettingsActivity
        "com.android.settings.SettingsActivity".toClass().resolve().apply {
            firstMethod { name = "onCreate" }.hook {
                before {
                    // 实例类型不符、无来源包名或并非进入无障碍设置时均不拦截
                    val activity = instance as? Activity ?: return@before
                    val uri = activity.referrer
                    val packName = uri?.host ?: return@before

                    val intent = firstMethodOrNull { name = "getIntent" }?.of(instance)
                        ?.invoke<Intent>() ?: return@before
                    if (intent.action != Settings.ACTION_ACCESSIBILITY_SETTINGS) return@before

                    // 辅助类或方法缺失时跳过自动跳转，保留宿主默认行为
                    if (helperClass == null || loadInfosMethod == null) {
                        YLog.debug("AutoJumpAccessibilitySettings -> AccessibilityDataHelper 不可用，跳过跳转")
                        return@before
                    }
                    // 构造辅助类实例失败时同样放弃本次跳转
                    val helperInstance = runCatching {
                        helperClass.createInstance(activity, null)
                    }.onFailure {
                        YLog.error("AutoJumpAccessibilitySettings -> 创建 AccessibilityDataHelper 失败", it)
                    }.getOrNull() ?: return@before
                    // resolver 单实例绑定，每次运行期调用先 copy() 再绑定新实例
                    val allInfos = runCatching {
                        loadInfosMethod.copy().of(helperInstance)
                            .invoke<java.util.HashMap<String, Bundle>>()
                    }.onFailure {
                        YLog.error("AutoJumpAccessibilitySettings -> 读取无障碍信息失败", it)
                    }.getOrNull() ?: return@before

                    // 取第一个属于来源包名的无障碍信息 Bundle；没有匹配项时保持默认页面
                    val key = allInfos.keys.firstOrNull { it.startsWith(packName) } ?: return@before
                    val bundle = allInfos[key] ?: return@before

                    // 启动子设置页并指定 Oplus 无障碍开关 Fragment，同时传入该应用的配置参数
                    runCatching {
                        activity.startActivity(Intent(Intent.ACTION_MAIN).apply {
                            component = ComponentName(
                                "com.android.settings", "com.android.settings.SubSettings"
                            )
                            putExtra(
                                ":settings:show_fragment",
                                "com.oplus.settings.feature.accessibility.OplusToggleAccessibilityServicePreferenceFragment"
                            )
                            putExtra(":settings:show_fragment_args", bundle)
                        })
                    }.onFailure {
                        YLog.error("AutoJumpAccessibilitySettings -> 跳转无障碍设置页失败", it)
                    }
                }
            }
        }
    }
}