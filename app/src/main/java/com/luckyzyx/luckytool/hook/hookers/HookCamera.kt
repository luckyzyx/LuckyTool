package com.luckyzyx.luckytool.hook.hookers

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.hook.scopes.camera.CustomCameraOpenGalleryByDefault
import com.luckyzyx.luckytool.hook.scopes.camera.CustomModelWaterMark
import com.luckyzyx.luckytool.hook.scopes.camera.EnableCameraDebugUIOption
import com.luckyzyx.luckytool.hook.scopes.camera.HookCameraConfig
import com.luckyzyx.luckytool.hook.scopes.camera.RemoveCameraFlashLimit
import com.luckyzyx.luckytool.hook.scopes.camera.RemoveFilterModelLimit
import com.luckyzyx.luckytool.hook.scopes.camera.RemoveWatermarkWordLimit
import com.luckyzyx.luckytool.hook.utils.getAppVerInfo
import com.luckyzyx.luckytool.utils.A13
import com.luckyzyx.luckytool.utils.DexkitUtils
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.SDK
import com.luckyzyx.luckytool.utils.getOSVersionCode

/**
 * 相机进程的装载入口。
 * 先校验模块记录的宿主版本并读取 BuildConfig 品牌标记，再按 Android SDK、oplus OS 版本
 * 与偏好开关加载配置、水印、相册跳转、DebugUI、闪光灯与滤镜限制等子 hooker。
 */
object HookCamera : YukiBaseHooker() {
    /**
     * 读取宿主版本与品牌后装配相机相关 hooker。
     * 宿主版本提交号缺失时直接返回，避免在版本未知的宿主上安装依赖版本差异的 hook。
     */
    override fun onHook() {
        val osCode = getOSVersionCode

        val appVer = preferences(ModulePrefs).getAppVerInfo(packageName)
        //模块未记录宿主版本或提交号为空时无法判断功能兼容性，整体放弃加载
        if (appVer?.versionCommit.isNullOrBlank()) return

        //Source BuildConfig
        //品牌标记只用于排除 realme 机型；类或字段缺失时按空品牌处理，不影响其余 hook 加载
        val brand = "com.oplus.camera.filter.BuildConfig".toClassOrNull()?.resolve()
            ?.firstFieldOrNull { name = "FLAVOR_b" }?.get<String>() ?: run {
            YLog.debug("HookCamera FLAVOR_b unavailable, treat as non-realme")
            ""
        }

        //HookCameraConfig
        //版本门槛：Android 13 及以上才加载相机配置 hook
        if (SDK >= A13) loadHooker(HookCameraConfig)

        DexkitUtils.create(appInfo.sourceDir) { dexKitBridge ->
            //自定义机型水印
            val isRealme = brand.contains("realme", true)
            //realme 机型使用独立水印实现，跳过自定义机型水印避免冲突
            if (SDK >= A13 && isRealme.not()) loadHooker(CustomModelWaterMark(dexKitBridge))

            //移除自定义水印字数限制
            if (preferences(ModulePrefs).getBoolean("remove_watermark_word_limit", false)) {
                loadHooker(RemoveWatermarkWordLimit(dexKitBridge))
            }

            //自定义默认打开相册
            //版本门槛：仅 osCode 26 及以上加载
            if (osCode >= 26) loadHooker(CustomCameraOpenGalleryByDefault(dexKitBridge))

            //启用DebugUI选项
            if (preferences(ModulePrefs).getBoolean("enable_camera_debug_ui_option", false)) {
                if (osCode >= 30) loadHooker(EnableCameraDebugUIOption(dexKitBridge))
            }

            //移除闪光灯使用限制
            if (preferences(ModulePrefs).getBoolean("remove_camera_flash_limit", false)) {
                if (osCode >= 26) loadHooker(RemoveCameraFlashLimit(dexKitBridge))
            }
        }

        //移除滤镜机型限制
        if (preferences(ModulePrefs).getBoolean("remove_filter_model_limit", false)) {
            if (osCode >= 34) loadHooker(RemoveFilterModelLimit)
        }

    }
}