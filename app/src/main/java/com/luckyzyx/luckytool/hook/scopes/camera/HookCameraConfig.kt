package com.luckyzyx.luckytool.hook.scopes.camera

import android.util.ArrayMap
import android.util.ArraySet
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.core.YukiHookCreator
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.ModulePrefs

/**
 * 相机扩展配置开关的总入口。
 *
 * 按模块设置汇总需要覆盖的相机 Vendor Tag 配置，再交给 [HookCameraVendorTag]，
 * 在宿主查询配置时返回开启/关闭值，从而解锁对应相机功能。
 */
object HookCameraConfig : YukiBaseHooker() {

    /** 读取模块设置并拼装需要覆盖的配置表，然后装载 vendor tag 拦截器 */
    override fun onHook() {
        //key 为宿主配置项名，value 为要覆盖成的布尔/整数/字符串值
        val list = ArrayMap<String, Any>().apply {
            //10亿色影像
            if (preferences(ModulePrefs).getBoolean("enable_10_bit_image_support", false)) {
                put("com.oplus.10bits.heic.encode.support", true)
                put("com.oplus.feature.video.10bit.support", true)
            }
            //画框水印
            if (preferences(ModulePrefs).getBoolean("enable_frame_watermark_style", false)) {
                put("com.oplus.camera.support.frame.watermark", true)
            }

            //AI大师水印
            if (preferences(ModulePrefs).getBoolean("enable_ai_master_watermark", false)) {
                put("com.oplus.camera.support.ai.master.watermark", true)
            }

            //画框颜色 色卡贴纸
//            put("com.oplus.camera.support.custom.color.watermark", true)
//            put("com.oplus.camera.support.color.extraction", true)

            //哈苏水印
            if (preferences(ModulePrefs).getBoolean("enable_hasselblad_watermark_style", false)) {
                //禁用画框水印
                put("com.oplus.camera.support.frame.watermark", false)

                //Source SloganUtil -> Shot on OnePlus / Hasselblad
                put("com.oplus.hasselblad.watermark.support.default", true)
                //通用哈苏水印
                put("com.oplus.camera.support.custom.hasselblad.watermark", true)
                //哈苏水印指南
                put("com.oplus.hasselblad.watermark.guide.support", true)
                //<string name="camera_hasselblad_watermark_setting_title_str">哈苏定制水印</string>
                //OptionKey PRE_KEY_WATERMARK_HASSELBLAD / pref_hasselblad_watermark_function_key
                put("com.oplus.use.hasselblad.style.support", true)

//                put("com.oplus.professional.use.hasselblad.style.support", true)
            }

            //Filter FilterGroupManager 通用滤镜
            val universalFilters =
                preferences(ModulePrefs).getStringSet("camera_universal_filter_settings", ArraySet())
            //大师滤镜
            if (universalFilters.contains("master_filter")) {
                put(
                    "com.oplus.photo.master.filter.type.list",
                    "Radiance.cube.rgb.bin,Serenity.cube.rgb.bin,Emerald.cube.rgb.bin"
                )
                put(
                    "com.oplus.portrait.master.filter.type.list",
                    "Radiance.cube.rgb.bin,Serenity.cube.rgb.bin,Emerald.cube.rgb.bin"
                )
            }
            //姜文滤镜
            if (universalFilters.contains("jiangwen_filter")) {
                put("com.oplus.director.filter.support", true)
                put("com.oplus.director.filter.rus", true)
                put("com.oplus.director.filter.upgrade.support", true)
            }
            //盛大旅行滤镜
            if (universalFilters.contains("grand_tour_filter")) {
                put("com.oplus.support.grand.tour.filter", true)
                //StreetModeGrandTour
//                put("com.oplus.street.grand.tour.filter.type.support", true)
            }

            //质感 OS15
            if (universalFilters.contains("os15_zhi_gan_filter")) {
                put("com.oplus.feature.os15.new.filter.support", true)
            }

            //贾樟柯滤镜
            if (universalFilters.contains("jzk_filter")) {
                put("com.oplus.support.jzk.movie.filter", true)
            }

            //电影滤镜 倒带人生,少年奇旅,壮志凌云
            if (universalFilters.contains("vignette_grain_filter")) {
                put("com.oplus.vignette.grain.filter.type.support", true)
            }

            //大漠传奇
            if (universalFilters.contains("desert_filter")) {
                put("com.oplus.desert.filter.type.support", true)
            }

            //光影有声
            if (universalFilters.contains("tol_filter")) {
                put("com.oplus.tol.style.filter.support", true)
            }

            //流光人像
//            put("com.oplus.feature.portrait.streamer.support", true)

            //Filter Portrait
            val portraitFilters =
                preferences(ModulePrefs).getStringSet("camera_portrait_filter_settings", ArraySet())

            //人像留色
            if (portraitFilters.contains("retention")) {
                put("com.oplus.feature.portrait.retention.support", true)
                put("com.oplus.feature.portrait.front.retention.support", true)
                put("com.oplus.feature.portrait.back.retention.support", true)
            }
            //光斑人像
            if (portraitFilters.contains("bokeh_flare_portrait")) {
                put("com.oplus.feature.portrait.neon.support", true)
                put("com.oplus.feature.portrait.neon.front.support", true)
            }

            //Filter Video
            val videoFilters =
                preferences(ModulePrefs).getStringSet("camera_video_filter_settings", ArraySet())

            //赤红/森绿/天蓝
            if (videoFilters.contains("color_extraction")) {
                put("com.oplus.video.color_extraction.support", true)
            }
            //人像留色
            if (videoFilters.contains("retention")) {
                put("com.oplus.video.retention.support", true)
            }
            //光斑人像
            if (videoFilters.contains("bokeh_flare_portrait")) {
                put("com.oplus.video.neon.support", true)
                put("com.oplus.video.only.blur.support", true)
            }

            //夜景30倍变焦
            if (preferences(ModulePrefs).getBoolean("enable_camera_night_zoom_30x", false)) {
                put("com.oplus.night.mode.max.zoom.support", true)
                put("com.oplus.night.zoom.max.value.default", 30)
            }
            //视频录制轮盘变焦
            if (preferences(ModulePrefs).getBoolean("enable_video_capture_roulette_zoom", false)) {
                put("com.oplus.video.inertial.zoom.support", false)
            }
            //移除闪光灯使用限制
            if (preferences(ModulePrefs).getBoolean("remove_camera_flash_limit", false)) {
                put("com.oplus.feature.temperature.protection.support", false)
            }
        }
        //配置表只在 onHook 构建一次，交给子 Hooker 在宿主查询配置时使用
        loadHooker(HookCameraVendorTag(list))
    }

    /**
     * 拦截宿主读取 Vendor Tag 配置的入口，按配置表覆盖返回值。
     *
     * @property tags 由外部传入的覆盖表：key 为配置项名，value 为覆盖值（Boolean/Int/String）
     */
    private class HookCameraVendorTag(val tags: Map<String, Any>) : YukiBaseHooker() {

        /** 提供给各宿主入口复用的 vendor tag 拦截逻辑 */
        companion object {

            /**
             * 在 getVendorTagConfig 返回后按参数中的 key 覆盖结果。
             *
             * 配置表命中时把 Boolean 转为宿主约定的 "1"/"0"、整数转为字符串，其余原样返回；
             * 未命中、参数为空或处理异常时保持原返回值，不让异常逃逸到宿主。
             *
             * @param tags 配置覆盖表
             */
            private fun YukiHookCreator.ClassicMemberHooker.hookVendorTag(tags: Map<String, Any>) {
                after {
                    runCatching {
                        val key = firstArg().get<String>() ?: ""
                        if (key.isBlank()) return@runCatching
                        val value = tags[key] ?: return@runCatching
//                    YLog.debug("$key -> $value")
                        result = when (value) {
                            is Boolean -> if (value) "1" else "0"
                            is Int -> value.toString()
                            else -> value
                        }

                        when (key) {
                            //孤独星球
                            "com.oplus.camera.support.custom.lonely.planet.watermark" -> {}
                            //美妆定制水印
                            //res/layout/camera_watermark_makeup_visual_layout.xml
                            //imageView_watermark_makeup_visual
                            //key PRE_KEY_WATERMARK_MAKEUP / pref_watermark_makeup_function_key
                            //is_slogan
                            "com.oplus.feature.custom.makeup.watermark.support" -> {}

                            //大师模式
                            "com.oplus.feature.master.mode.support" -> {}
                            "com.oplus.feature.master.ui.mode.support" -> {}
                            "com.oplus.feature.master.mode.professional.name" -> {}

                            //街拍模式
                            "com.oplus.feature.street.mode.support" -> {}

                            //陆川滤镜 / 光影有声
//                            "com.oplus.tol.style.filter.support" -> result(true)

                            //录像轮盘变焦
//                        "com.oplus.video.inertial.zoom.support" -> result = "1"

                        }
                    }.onFailure {
                        YLog.error("HookCameraConfig -> getVendorTagConfig 处理失败", it)
                    }
                }
            }
        }

        /** 拦截各版本宿主与外部 SDK 的配置读取入口，按配置表覆盖返回值 */
        override fun onHook() {
            //Source CameraAdapterUtils / CameraUnitUtils / ApsUtils / VendorConfigure / BaseProcessUnitSDK
            //CameraUnitUtils 与 CameraAdapterUtils 为同一条读取链，VendorConfigure 与 BaseProcessUnitSDK 为新版读取链；
            //ApsUtils 仅旧版本存在，逐个解析并在缺失时记录 debug 日志，避免单个入口缺失中断其余挂载
            val classNames = listOf(
                "com.oplus.ocs.camera.appinterface.adapter.CameraAdapterUtils",
                "com.oplus.ocs.camera.appinterface.adapter.CameraUnitUtils",
                "com.oplus.ocs.camera.consumer.apsAdapter.adapter.ApsUtils",
                "com.oplus.ocs.camera.ipuapi.process.watermark.config.VendorConfigure",
                "com.oplus.ocs.camera.ipusdk.processunit.BaseProcessUnitSDK",
            )
            classNames.forEach { className ->
                className.toClassOrNull()?.resolve()?.apply {
                    firstMethodOrNull { name = "getVendorTagConfig"; parameterCount = 1 }?.hook {
                        hookVendorTag(tags)
                    } ?: YLog.debug("HookCameraConfig -> $className.getVendorTagConfig 未找到")
                }
            }
        }
    }
}