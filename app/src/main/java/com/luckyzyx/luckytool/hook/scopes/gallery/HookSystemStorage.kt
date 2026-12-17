package com.luckyzyx.luckytool.hook.scopes.gallery

import android.annotation.SuppressLint
import android.content.Context
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.condition.type.VagueType
import com.highcapable.kavaref.extension.classOf
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.hookAll
import com.highcapable.yukihookapi.extension.kavaref.toClass
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import com.luckyzyx.luckytool.utils.DexkitUtils.checkDataList
import com.luckyzyx.luckytool.utils.ModulePrefs
import com.luckyzyx.luckytool.utils.getOSVersionCode
import com.luckyzyx.luckytool.utils.isZh
import com.luckyzyx.luckytool.utils.safeOf
import org.luckypray.dexkit.DexKitBridge

/**
 * 图库系统能力开关的集中拦截，运行在 com.coloros.gallery 进程。
 * 在 onHook 时读取各水印/筛选/抠图等偏好，通过拦截宿主配置读取方法按配置键改写返回值：
 * 1) OtherSystemStorage：水印、高级筛选、拇指线、GIF 合成、抠图等能力；
 * 2) WatermarkDevice：哈苏设备判定字段强制为 true；
 * 3) ConfigAbilityImpl：OnePlus 品牌判定强制为 false。
 * 三组 hook 彼此独立，某一组类或方法缺失时只记日志并跳过，保留宿主原逻辑。
 * @param dexKitBridge 宿主 APK 的 DexKit 桥，仅在 [onHook] 内有效
 */
class HookSystemStorage(val dexKitBridge: DexKitBridge) : YukiBaseHooker() {

    /**
     * 读取模块偏好并依次安装三组 hook：先拦 OtherSystemStorage 的布尔配置查询，
     * 再按需改写哈苏设备标记，最后拦 ConfigAbilityImpl 处理 OnePlus 品牌能力。
     */
    override fun onHook() {
        val osCode = getOSVersionCode

        //替换OnePlus机型水印
        val notOplus = preferences(ModulePrefs).getBoolean("replace_oneplus_model_watermark", false)
        //高级筛选
        val seniorPicked =
            preferences(ModulePrefs).getBoolean("enable_photo_listview_senior_picked", false)
        //拇指线
        val thumbLine =
            preferences(ModulePrefs).getString("set_photo_view_thumb_line_display_mode", "0")
        //GIF合成
        val gifSynthesis =
            preferences(ModulePrefs).getBoolean("enable_photo_editor_gif_synthesis", false)
        //闪速抠图
        val lnsImage = preferences(ModulePrefs).getBoolean("enable_lns_cut_photo", false)
        //画框水印
        val frameWaterMark = preferences(ModulePrefs).getBoolean("enable_frame_watermark", false)
        //哈苏水印
        val hasselWaterMark = preferences(ModulePrefs).getBoolean("enable_hassel_watermark", false)
        //AI大师水印
        val aiWaterMark = preferences(ModulePrefs).getBoolean("enable_ai_master_watermark", false)
        //隐私水印
        val privicyWaterMark =
            preferences(ModulePrefs).getBoolean("enable_privacy_watermark", false)
        //新春水印
        val springFestival =
            preferences(ModulePrefs).getBoolean("enable_spring_festival_watermark", false)
        //国庆水印
        val nationalDay =
            preferences(ModulePrefs).getBoolean("enable_national_day_watermark", false)

        //Source OtherSystemStorage
        //配置键已由 String 改为 vab 对象, 类内字符串随版本变动不可作锚点, 改为纯结构特征定位
        val storageClass = dexKitBridge.findClass {
            matcher {
                fields {
                    addForType(classOf<Context>())
                }
                methods {
                    add { paramCount(2); returnType(classOf<Int>(primitiveType = false)) }
                    add { paramCount(2); returnType(classOf<Long>(primitiveType = false)) }
                    add { paramCount(2); returnType(classOf<Boolean>(primitiveType = false)) }
                    add { paramCount(2); returnType(classOf<String>()) }
                    add { paramCount(2); returnType(Void.TYPE) }
                    add { paramCount(0); returnType(classOf<Boolean>()) }
//                    add { paramCount(4);returnType(Boolean::class.java) }
                }
                usingStrings("OtherSystemStorage")
            }
        }.checkDataList("HookSystemStorage").singleOrNull()

        if (storageClass == null) {
            YLog.debug("HookSystemStorage -> OtherSystemStorage not found, skip")
        } else {
            storageClass.name.toClass().resolve().apply {
                firstMethodOrNull {
                    parameters(VagueType, Boolean::class)
                    returnType = classOf<Boolean>(primitiveType = false)
                }?.hook {
                    after {
                        //Context 保存在宿主字段里，每次回调按当前实例取；取不到时保留宿主原结果
                        val context = firstFieldOrNull { type = Context::class }
                            ?.of(instance)?.get<Context>()
                        if (context == null) {
                            YLog.error("HookSystemStorage -> Context field not found")
                            return@after
                        }
                        val configNode = firstArg().get().toString()
                        when {
                            //com.oplus.camera.support.custom.hasselblad.watermark
                            configNode.contains("feature_is_support_watermark") -> {
                                if (osCode < 30 && hasselWaterMark) result = true
                                if (osCode >= 34 && aiWaterMark) result = true
                            }
                            //com.oplus.camera.support.custom.hasselblad.watermark
                            configNode.contains("feature_is_support_hassel_watermark") -> if (hasselWaterMark) result =
                                true
                            //com.oplus.feature.custom.makeup.watermark.support
//                            configNode.contains("feature_is_support_street_watermark") -> if (waterMark) result = true
                            //debug.enable.ipu
//                            configNode.contains("feature_is_support_ipu_watermark") -> if (waterMark) result = true
                            //com.oplus.camera.support.custom.color.watermark
//                            configNode.contains("feature_is_support_color_watermark") -> if (waterMark) result = true
                            //com.oplus.camera.support.custom.lonely.planet.watermark
//                            configNode.contains("feature_is_support_lonely_planet_watermark") -> if (waterMark) result = true

                            //isRegionIndia / isInTime / is_realme_brand
//                            configNode.contains("feature_is_support_diwali_festival_watermark") -> if (waterMark) result = true

                            //is_realme_brand / debug.gallery.photo.editor.watermark.switcher
//                            configNode.contains("feature_is_support_photo_editor_watermark") -> if (hasselWaterMark) result = true
                            //first_api_level
//                            configNode.contains("feature_is_support_photo_editor_frame_watermark") -> result =
//                                frameWaterMark

                            //is_realme_brand / debug.gallery.photo.editor.watermark.switcher
                            configNode.contains("feature_is_support_privacy_watermark") -> if (privicyWaterMark) result =
                                true
                            //os.graphic.gallery.photolistview.senior_picked
                            configNode.contains("feature_is_support_senior_picked") -> if (seniorPicked) result =
                                true
                            //debug.gallery.photo.photothumbline / os.graphic.gallery.photoview.thumb_line
                            configNode.contains("feature_is_support_photo_thumb_line") -> when (thumbLine) {
                                "1" -> result = true
                                "2" -> result = false
                            }
                            //debug.gallery.gif.support.synthesis / os.graphic.gallery.photoeditor.gif_synthesis
                            configNode.contains("feature_is_support_gif_synthesis") -> if (gifSynthesis) result =
                                true
                            //debug.gallery.lns / os.graphic.gallery.photoview.lns
                            configNode.contains("feature_is_support_lns") -> if (lnsImage) result =
                                true

                            //isOsSupport 29 -> 27 (Downgrade)
                            //debug.gallery.photo.editor.watermark.switcher / is_region_cn (property_domestic)
                            configNode.contains("feature_is_support_spring_festival_watermark") -> {
                                if (springFestival && osCode in 27..33 && isRegionCN(context)) result =
                                    true
                            }
                            //debug.gallery.photo.editor.watermark.switcher / is_region_cn (property_domestic)
                            configNode.contains("feature_is_support_national_day_watermark") -> {
                                if (nationalDay && osCode in 27..33 && isRegionCN(context)) result =
                                    true
                            }
                        }
                    }
                } ?: YLog.debug("HookSystemStorage -> checkConfig method not found, skip")
            }
        }

        if (hasselWaterMark) {
            //Source WatermarkInfo / WatermarkDevice
            dexKitBridge.findClass {
                matcher {
                    addFieldForType(classOf<Int>())
                    addFieldForType(classOf<Boolean>())
                    addFieldForType(classOf<String>())
                    usingStrings("WatermarkDevice", "isHasselDevice")
                }
            }.apply {
                checkDataList("WatermarkDevice HasselDevice", onlyOne = false)
                forEachIndexed { _, classData ->
                    classData.name.toClass().resolve().apply {
                        firstFieldOrNull { type = Boolean::class }?.let {
                            constructor { }.hookAll {
                                after {
                                    //字段 resolver 复用于多个实例，每次按当前实例 copy 后写入
                                    runCatching { it.copy().of(instance).set(true) }
                                        .onFailure { error ->
                                            YLog.error("HookSystemStorage -> set hassel device failed", error)
                                        }
                                }
                            }
                        } ?: run {
                            YLog.debug("WatermarkDevice HasselDevice hook error! -> ${classData.name}")
                        }
                    }
                }
            }
        }

        //Source ConfigAbilityImpl
        val configClasses = dexKitBridge.findClass {
            matcher {
//                fields {
//                    addForType(Context::class.java)
//                }
                methods {
                    add { name = "close"; paramCount(0) }
                    add { name = "contains"; paramTypes(classOf<String>()) }
                    add { returnType(classOf<AutoCloseable>()) }
                    add {
//                        paramTypes(String::class.java, Int::class.java)
                        paramCount(2)
                        returnType(classOf<Int>(primitiveType = false))
                    }
                    add {
//                        paramTypes(String::class.java, Long::class.java)
                        paramCount(2)
                        returnType(classOf<Long>(primitiveType = false))
                    }
                    add {
                        paramTypes(classOf<String>(), classOf<String>())
                        returnType(classOf<String>())
                    }
//                    add {
//                        paramTypes(String::class.java, Boolean::class.java)
//                        paramCount(2)
//                        returnType(Boolean::class.javaObjectType)
//                    }
                }
                usingStrings("ConfigAbilityImpl")
            }
        }.checkDataList("HookConfigAbility")

        configClasses.singleOrNull()?.let { classData ->
            classData.name.toClass().resolve().apply {
                firstMethodOrNull {
                    parameters(String::class, Boolean::class)
                    returnType = classOf<Boolean>(primitiveType = false)
                }?.hook {
                    after {
                        when (firstArg().get<String>() ?: "") {
                            //OnePlus 品牌能力：开启替换机型水印时让宿主按非 OnePlus 设备处理
                            "is_oneplus_brand" -> if (notOplus) result = false
//                            "feature_is_support_watermark" -> if (waterMark) result = true
//                            "feature_is_support_hassel_watermark" -> if (hasselWaterMark) result = true
//                            "feature_is_support_photo_editor_watermark" -> if (waterMark) result = true
//                            "feature_is_support_privacy_watermark" -> if (privicyWaterMark) result = true
//                            "feature_is_support_senior_picked" -> if (seniorPicked) result = true
//                            "feature_is_support_photo_thumb_line" -> when (thumbLine) {
//                                "1" -> result = true
//                                "2" -> result = false
//                            }
//
//                            "feature_is_support_gif_synthesis" -> if (gifSynthesis) result = true
//                            "feature_is_support_lns" -> if (lnsImage) result = true

//                            photopage_detail_ic_dolby_vision
//                            "brighten_version_dolby" -> if (gifSynthesis) result = true
//                            "feature_is_support_dolby_brighten" -> if (gifSynthesis) result = true
//                            "is_support_dolby_decode" -> if (gifSynthesis) result = true
//                            "is_support_dolby_encode" -> if (gifSynthesis) result = true
//                            "is_support_dolby_encode_accelerate" -> if (gifSynthesis) result = true
                        }
                    }
                } ?: YLog.debug("HookSystemStorage -> checkConfig boolean method not found, skip")
            }
        } ?: YLog.debug("HookSystemStorage -> ConfigAbilityImpl not found, skip")
    }

    /**
     * 判断当前地区是否为中国大陆：中文环境直接为真，否则读取宿主 property_domestic 布尔资源。
     * 资源名或读取过程异常时由 safeOf 兜底返回 false，不向宿主回调抛异常。
     * @param context 宿主传入的上下文，用于读取本地资源
     */
    @SuppressLint("DiscouragedApi")
    fun isRegionCN(context: Context): Boolean {
        return safeOf(isZh(context)) {
            context.resources.getBoolean(
                context.resources.getIdentifier(
                    "property_domestic", "bool", this@HookSystemStorage.packageName
                )
            )
        }
    }
}