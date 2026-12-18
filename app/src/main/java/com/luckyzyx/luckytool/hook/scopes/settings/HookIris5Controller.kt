package com.luckyzyx.luckytool.hook.scopes.settings

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker

/**
 * 解除 Iris5 显示增强功能在 2K 分辨率与 120Hz 刷新率之间的互斥限制，运行在设置进程。
 * 按视频插帧、视频显示增强、视频超分辨率三个功能分别定位对应控制器，
 * 拦截 is2kReject（改为不拒绝）与 isSupport120With2K（改为支持）。
 */
object HookIris5Controller : YukiBaseHooker() {
    /** 安装 hook：依次拦截四个 Iris5 控制器的 2K 互斥判断 */
    override fun onHook() {
        /** 视频插帧是否解除互斥；当前固定启用，prefs 读取方式保留在注释中 */
        val isVideoFrameInsertion = true
        //preferences(ModulePrefs).getBoolean("video_display_enhancement_support_2K120", false)
        /** 视频显示增强是否解除互斥；当前固定启用 */
        val isVideoDisplayEnhancement = true
        //preferences(ModulePrefs).getBoolean("video_super_resolution_support_2K120", false)
        /** 视频超分辨率是否解除互斥；当前固定启用 */
        val isVideoSuperResolution = true

        //Source Iris5MotionFluencySwitchController
        "com.oplus.settings.feature.display.controller.Iris5MotionFluencySwitchController".toClass()
            .resolve().apply {
                // is2kReject 返回 false 表示不拒绝 2K，isSupport120With2K 返回 true 表示支持 2K+120Hz
                firstMethod { name = "is2kReject" }.intercept { if (isVideoFrameInsertion) false else proceed() }
                firstMethod { name = "isSupport120With2K" }.intercept { if (isVideoFrameInsertion) true else proceed() }
            }
        //Source Iris5MotionFluencyController
        "com.oplus.settings.feature.display.controller.Iris5MotionFluencyController".toClass()
            .resolve().apply {
                firstMethod { name = "is2kReject" }.intercept { if (isVideoFrameInsertion) false else proceed() }
                firstMethod { name = "isSupport120With2K" }.intercept { if (isVideoFrameInsertion) true else proceed() }
            }
        //Source Iris5VideoDisplayEnhancementController
        "com.oplus.settings.feature.display.controller.Iris5VideoDisplayEnhancementController".toClass()
            .resolve().apply {
                firstMethod { name = "is2kReject" }.intercept { if (isVideoDisplayEnhancement) false else proceed() }
                firstMethod { name = "isSupport120With2K" }.intercept { if (isVideoDisplayEnhancement) true else proceed() }
            }
        //Source Iris5VideoSuperResolutionController
        "com.oplus.settings.feature.display.controller.Iris5VideoSuperResolutionController".toClass()
            .resolve().apply {
                firstMethod { name = "is2kReject" }.intercept { if (isVideoSuperResolution) false else proceed() }
                firstMethod { name = "isSupport120With2K" }.intercept { if (isVideoSuperResolution) true else proceed() }
            }
    }
}