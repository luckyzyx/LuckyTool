package com.luckyzyx.luckytool.hook.scopes.smartsidebar

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog

/**
 * 让系统 UI 的侧边栏手势元数据被识别为支持，运行在侧边栏进程。
 * 拦截 EdgePanelUtils 的元数据查询：对 com.android.systemui 的 sidebar_gesture_support 返回 true，
 * 使气泡/侧边栏手势能够自动隐藏。
 */
object ForceEnableBuoyAutomaticallyHides : YukiBaseHooker() {
    /** 安装 hook：拦截 isMetaDataSupportByPackage 并在命中系统 UI 手势键时改写结果 */
    override fun onHook() {
        //Source EdgePanelUtils
        "com.coloros.edgepanel.utils.EdgePanelUtils".toClass().resolve().apply {
            val method = firstMethodOrNull {
                name = "isMetaDataSupportByPackage"
                parameterCount = 2
            }
            if (method == null) {
                YLog.debug("ForceEnableBuoyAutomaticallyHides 未找到 isMetaDataSupportByPackage，跳过")
                return@apply
            }
            method.hook {
                after {
                    val packName = firstArg().get<String>() ?: ""
                    val key = lastArg().get<String>() ?: ""
                    // 只放行系统 UI 的手势支持查询，其余包的元数据保持宿主原结果
                    if (packName == "com.android.systemui" && key == "sidebar_gesture_support") result = true
                }
            }
        }
    }
}