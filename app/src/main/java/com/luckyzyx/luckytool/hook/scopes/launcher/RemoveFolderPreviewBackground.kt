package com.luckyzyx.luckytool.hook.scopes.launcher

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.hookAll
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.A13
import com.luckyzyx.luckytool.utils.SDK
import com.luckyzyx.luckytool.utils.getOSVersionCode

/**
 * 移除桌面文件夹预览图与背景。
 * 在桌面进程加载，按系统版本选择实现：ColorOS 15（系统版本码 34）及以上在 setBackground 前清空背景字段，
 * 更早版本在 setup 后清除背景并在绘制时不返回内容。
 */
object RemoveFolderPreviewBackground : YukiBaseHooker() {
    /** 按系统版本分发到对应的文件夹预览背景实现。 */
    override fun onHook() {
        val osCode = getOSVersionCode
        if (osCode >= 34) loadHooker(FolderPreviewBackground)
        else loadHooker(FolderPreviewBackgroundV14)
    }

    /**
     * ColorOS 15（系统版本码 34）及以上的文件夹预览背景实现。
     * 在 OplusPreviewBackground.setBackground 执行前清空 mBgDrawable，避免重新生成背景。
     */
    object FolderPreviewBackground : YukiBaseHooker() {
        /** 拦截 setBackground，清空背景 Drawable 字段。 */
        override fun onHook() {
            //Source OplusPreviewBackground
            "com.android.launcher3.folder.OplusPreviewBackground".toClass().resolve().apply {
                firstMethod { name = "setBackground" }.hook {
                    before {
                        firstFieldOrNull { name = "mBgDrawable" }?.of(instance)?.set(null)
                            ?: YLog.debug("RemoveFolderPreviewBackground -> 缺少 mBgDrawable 字段，跳过")
                    }
                }
            }
        }
    }

    /**
     * ColorOS 14（系统版本码 34 以下）及更早版本的文件夹预览背景实现。
     * 在 setup 后清空背景字段并拦截 drawBackground 返回 null；Android 13 起同时拦截文件夹背景动画。
     */
    object FolderPreviewBackgroundV14 : YukiBaseHooker() {
        /** 拦截背景初始化、绘制与文件夹背景动画。 */
        override fun onHook() {
            //Source OplusPreviewBackground folder_icon_bg big_folder_bg
            "com.android.launcher3.folder.OplusPreviewBackground".toClass().resolve().apply {
                method { name = "setup" }.hookAll {
                    after {
                        firstFieldOrNull { name = "mBgDrawable" }?.of(instance)?.set(null)
                            ?: YLog.debug("RemoveFolderPreviewBackground -> 缺少 mBgDrawable 字段，跳过")
                    }
                }
                firstMethod { name = "drawBackground" }.intercept { null }
            }
            if (SDK < A13) return
            //Source OplusFolderAnimationManager
            "com.android.launcher3.folder.OplusFolderAnimationManager".toClass().resolve().apply {
                firstMethod { name = "getFolderBackgroundAnimator" }.intercept { null }
            }
        }
    }
}