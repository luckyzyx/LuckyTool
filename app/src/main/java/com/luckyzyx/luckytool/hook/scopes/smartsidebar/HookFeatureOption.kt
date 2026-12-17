package com.luckyzyx.luckytool.hook.scopes.smartsidebar

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.ModulePrefs

/**
 * 解锁侧边栏的高级功能开关，运行在侧边栏进程。
 * 在 EdgePanelFeatureOption.loadFeatureOption 原实现之后，按用户设置把文件拖拽、最近文件、
 * 流体云等屏蔽标记改写为 false，让对应功能入口可用。
 */
object HookFeatureOption : YukiBaseHooker() {
    /** 安装 hook：读取解锁开关，并在 loadFeatureOption 完成后改写对应屏蔽标记 */
    override fun onHook() {
        // 以下开关在 onHook 时读取，分别控制文件拖拽停靠、最近文件与流体云功能
        val transferDock = preferences(ModulePrefs).getBoolean("unlock_transfer_dock", false)
        // 是否解锁最近文件功能
        val recentFiles = preferences(ModulePrefs).getBoolean("unlock_recent_files", false)
        // 是否解锁流体云功能
        val fluidCloud = preferences(ModulePrefs).getBoolean("unlock_fluid_cloud", false)

        //Source EdgePanelFeatureOption
        "com.coloros.edgepanel.utils.EdgePanelFeatureOption".toClass().resolve().apply {
            firstMethod { name = "loadFeatureOption" }.hook {
                after {
                    // 运行期按实例查找静态屏蔽标记字段，取不到时记录日志并跳过该项，不向宿主抛异常
                    if (recentFiles) {
                        firstFieldOrNull { name = "IS_SHIELD_FILE_BAG" }?.set(false)
                            ?: YLog.error("HookFeatureOption 未找到 IS_SHIELD_FILE_BAG 字段")
                    }
                    if (fluidCloud) {
                        firstFieldOrNull { name = "IS_SHIELD_FLUID_CLOUD" }?.set(false)
                            ?: YLog.error("HookFeatureOption 未找到 IS_SHIELD_FLUID_CLOUD 字段")
                    }
                    if (transferDock) {
                        firstFieldOrNull { name = "IS_SHIELD_TRANSFER_DOCK" }?.set(false)
                            ?: YLog.error("HookFeatureOption 未找到 IS_SHIELD_TRANSFER_DOCK 字段")
                    }
                }
            }
        }
    }
}