package com.luckyzyx.luckytool.hook.scopes.settings

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.intercept
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker

object HookIris5Controller : YukiBaseHooker() {
    override fun onHook() {
        val isVideoFrameInsertion = true
        //preferences(ModulePrefs).getBoolean("video_display_enhancement_support_2K120", false)
        val isVideoDisplayEnhancement = true
        //preferences(ModulePrefs).getBoolean("video_super_resolution_support_2K120", false)
        val isVideoSuperResolution = true

        //Source Iris5MotionFluencySwitchController
        "com.oplus.settings.feature.display.controller.Iris5MotionFluencySwitchController".toClass()
            .resolve().apply {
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